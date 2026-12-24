package dev.anilbeesetti.nextplayer.core.media.services

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.common.extensions.VIDEO_COLLECTION_URI
import dev.anilbeesetti.nextplayer.core.common.extensions.prettyName
import dev.anilbeesetti.nextplayer.core.common.mod69.Mod69HiddenScan
import dev.anilbeesetti.nextplayer.core.common.mod69.SafLibrary
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

/**
 * [MediaService] implementation that queries the Android MediaStore for video files.
 *
 * This implementation provides a simple, flat view of media:
 * - Videos are fetched recursively from the specified folder path
 * - Folders are derived from video parent directories
 */
@Single
class MediaStoreMediaService(
    private val context: Context,
    @Named(DiQualifiers.APPLICATION_SCOPE) private val applicationScope: CoroutineScope,
) : MediaService {

    companion object {
        private const val OBSERVER_DEBOUNCE_MS = 250L

        private val VIDEO_PROJECTION = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DATE_ADDED,
        )
    }

    /**
     * A single, shared signal of MediaStore changes.
     *
     * One [ContentObserver] is registered for all observers (regardless of folder path),
     * and bursts of change notifications (common during media scans) are coalesced via
     * [debounce] so downstream collectors re-query at most once per quiet window.
     */
    @OptIn(FlowPreview::class)
    private val mediaChanges: Flow<Long> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(element = Unit)
            }
        }
        context.contentResolver.registerContentObserver(
            VIDEO_COLLECTION_URI,
            true,
            observer,
        )
        trySend(element = Unit)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }
        .combine(SafLibrary.version) { _, _ -> Unit }
        .combine(Mod69HiddenScan.version) { _, _ -> changeCount.incrementAndGet() }
        // 69 mod: at most one re-query per second, but never wait for a quiet moment: while a cloud
        // folder is read the list changes all the time, and "debounce" kept the home screen empty
        .mod69Throttle(1_000L)
        .shareIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            replay = 1,
        )

    // 69 mod: several screens ask for the same list at the same time. It is read once per change and
    // shared; before, every one of them queried MediaStore and checked every file again.
    private val changeCount = AtomicLong()
    private val listLock = Mutex()
    private val savedList = Mod69VideoSnapshot(context = context)

    @Volatile
    private var loaded: Pair<Long, List<MediaVideo>>? = null

    private suspend fun videosOf(change: Long): List<MediaVideo> = listLock.withLock {
        loaded?.takeIf { it.first >= change }?.let { return it.second }
        val before = loaded?.second
        val videos = fetchVideos(folderPath = null)
        loaded = change to videos
        if (videos != before) applicationScope.launch(Dispatchers.IO) { savedList.write(videos) }
        videos
    }

    override fun loadedVideos(): List<MediaVideo> = loaded?.second.orEmpty()

    private fun List<MediaVideo>.under(folderPath: String?): List<MediaVideo> {
        if (folderPath == null) return this
        val prefix = "$folderPath/"
        return filter { it.path.startsWith(prefix = prefix) }
    }

    override fun observeFolders(folderPath: String?): Flow<List<MediaFolder>> = observeMedia {
        foldersOf(videos = videosOf(change = it).under(folderPath = folderPath))
    }

    override fun observeVideos(folderPath: String?): Flow<List<MediaVideo>> = observeMedia {
        videosOf(change = it).under(folderPath = folderPath)
    }

    override fun observeVideosQuick(folderPath: String?): Flow<List<MediaVideo>> = flow {
        val first = loaded?.second ?: savedList.read()
        if (!first.isNullOrEmpty()) emit(value = first.under(folderPath = folderPath))
        emitAll(flow = observeVideos(folderPath = folderPath))
    }.flowOn(context = Dispatchers.IO).distinctUntilChanged()

    override fun observeTrashVideos(): Flow<List<MediaVideo>> = observeMedia {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) queryTrashVideos() else emptyList()
    }

    private fun <T> observeMedia(query: suspend (Long) -> List<T>): Flow<List<T>> = mediaChanges
        .map { change ->
            try {
                query(change)
            } catch (e: IllegalArgumentException) {
                // A volume can disappear before MediaProvider opens it. Handle each
                // notification separately so observers can recover when storage returns.
                if (e.message?.startsWith(prefix = "Volume ") == true &&
                    e.message?.endsWith(suffix = " not found") == true
                ) {
                    emptyList()
                } else {
                    throw e
                }
            }
        }
        .flowOn(Dispatchers.IO)
        .distinctUntilChanged()

    override suspend fun fetchFolders(folderPath: String?): List<MediaFolder> =
        withContext(Dispatchers.IO) {
            foldersOf(videos = fetchVideos(folderPath = folderPath))
        }

    private fun foldersOf(videos: List<MediaVideo>): List<MediaFolder> =
        videos.groupBy { File(it.path).parentFile }.mapNotNull { (folder, folderVideos) ->
            folder?.let {
                MediaFolder(
                    path = it.path,
                    name = it.prettyName,
                    dateModified = folderVideos.maxOfOrNull { video -> video.dateModified } ?: 0L,
                    totalSize = folderVideos.sumOf { video -> video.size },
                    totalDuration = folderVideos.sumOf { video -> video.duration },
                    videosCount = folderVideos.size,
                    foldersCount = 0,
                )
            }
        }

    override suspend fun fetchVideos(folderPath: String?): List<MediaVideo> =
        withContext(Dispatchers.IO) {
            val local = if (SafLibrary.isVirtualPath(folderPath)) emptyList() else queryVideos(folderPath = folderPath)
            // 69 mod: hidden / .nomedia folders (MX "Show hidden files and folders")
            val hidden = if (SafLibrary.isVirtualPath(folderPath)) {
                emptyList()
            } else {
                val known = local.mapTo(HashSet()) { it.path }
                Mod69HiddenScan.entriesUnder(context, folderPath)
                    .filter { it.path !in known }.map { it.toMediaVideo() }
            }
            local + hidden + SafLibrary.entriesUnder(context, folderPath).map { it.toMediaVideo() }
        }

    private fun SafLibrary.Entry.toMediaVideo() = MediaVideo(
        id = id,
        uri = Uri.parse(uri),
        path = path,
        title = name,
        parentPath = parentPath,
        displayName = name,
        duration = duration.coerceAtLeast(0L),
        size = size,
        width = width,
        height = height,
        dateModified = modified / 1000,
        dateAdded = modified / 1000,
    )

    override suspend fun findVideo(uri: Uri): MediaVideo? = withContext(Dispatchers.IO) {
        SafLibrary.findByUri(context, uri)?.let { return@withContext it.toMediaVideo() }
        return@withContext try {
            context.contentResolver.query(
                uri,
                VIDEO_PROJECTION,
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@withContext null
                cursor.toMediaVideo()
            }
        } catch (e: Exception) {
            // uri isn't a MediaStore video uri (e.g. a vault FileProvider uri) and the
            // provider rejected the MediaStore-specific projection outright. Not finding a
            // MediaStore row for it is the correct outcome, not a crash.
            null
        }
    }

    override suspend fun findFolder(path: String): MediaFolder? = withContext(Dispatchers.IO) {
        val folderFile = File(path)
        if (!SafLibrary.isVirtualPath(path) && !folderFile.exists()) return@withContext null

        val allVideos = fetchVideos(folderPath = path)
        if (allVideos.isEmpty()) return@withContext null

        val directVideos = allVideos.filter { File(it.path).parent == path }
        val directSubfolders = allVideos
            .mapNotNull { video ->
                File(video.path).parentFile?.walkUp()?.firstOrNull { it.parent == path }
            }
            .distinctBy { it.path }

        return@withContext MediaFolder(
            path = folderFile.path,
            name = folderFile.prettyName,
            dateModified = allVideos.maxOfOrNull { it.dateModified } ?: folderFile.lastModified(),
            totalSize = allVideos.sumOf { it.size },
            totalDuration = allVideos.sumOf { it.duration },
            videosCount = directVideos.size,
            foldersCount = directSubfolders.size,
        )
    }

    /**
     * Walks up the directory tree from this file's parent to the root.
     */
    private fun File.walkUp() = generateSequence(seed = parentFile) { it.parentFile }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun queryTrashVideos(): List<MediaVideo> {
        val queryArgs = Bundle().apply {
            putInt(
                MediaStore.QUERY_ARG_MATCH_TRASHED,
                MediaStore.MATCH_ONLY,
            )
            putStringArray(
                android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS,
                arrayOf(MediaStore.Video.Media.DATE_MODIFIED),
            )
            putInt(
                android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION,
                android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING,
            )
        }
        return queryVideoCursor {
            context.contentResolver.query(
                VIDEO_COLLECTION_URI,
                VIDEO_PROJECTION,
                queryArgs,
                null,
            )
        }
    }

    private fun queryVideos(folderPath: String?): List<MediaVideo> {
        // A null folderPath scans every storage volume (e.g. SD cards / USB OTG). For a specific
        // folder, match it and its descendants, escaping LIKE metacharacters ('%', '_') in the path.
        val selection = if (folderPath == null) {
            null
        } else {
            "${MediaStore.Video.Media.DATA} LIKE ? ESCAPE '\\'"
        }
        val selectionArgs = if (folderPath == null) {
            null
        } else {
            arrayOf("${folderPath.escapeLike()}/%")
        }
        val sortOrder = "${MediaStore.Video.Media.DISPLAY_NAME} ASC"
        return queryVideoCursor {
            context.contentResolver.query(
                VIDEO_COLLECTION_URI,
                VIDEO_PROJECTION,
                selection,
                selectionArgs,
                sortOrder,
            )
        }
    }

    private fun queryVideoCursor(query: () -> Cursor?): List<MediaVideo> {
        val mediaVideos = mutableListOf<MediaVideo>()
        val cursor = checkNotNull(value = query()) {
            "MediaStore returned no cursor for the video query"
        }
        val existing = Mod69ExistingFiles()
        cursor.use {
            while (cursor.moveToNext()) {
                val video = cursor.toMediaVideo(exists = existing::contains) ?: continue
                mediaVideos.add(element = video)
            }
        }
        return mediaVideos
    }

    /**
     * Escapes SQL LIKE metacharacters so a path is matched literally (used with `ESCAPE '\'`).
     */
    private fun String.escapeLike(): String = replace(
        oldValue = "\\",
        newValue = "\\\\",
    ).replace(
        oldValue = "%",
        newValue = "\\%",
    ).replace(
        oldValue = "_",
        newValue = "\\_",
    )

    /**
     * Converts the current row to a [MediaVideo], or null if this cursor doesn't actually
     * expose MediaStore's video columns.
     *
     * [findVideo] runs this against whatever content uri it's given, which isn't always a
     * MediaStore uri - vault playback, for example, passes a [androidx.core.content.FileProvider]
     * uri whose cursor only ever has DISPLAY_NAME/SIZE columns. Querying MediaStore-specific
     * columns (DATA, DURATION, etc) against that cursor has no matching column, and
     * [Cursor.getColumnIndexOrThrow] throws IllegalArgumentException in that case. That
     * exception was previously unhandled here, which crashed the coroutine awaiting this result
     * and made vault playback close immediately. Resolving column indices safely up front avoids
     * that crash and simply reports "not found" for any uri that isn't a MediaStore video uri.
     */
    private fun Cursor.toMediaVideo(exists: (File) -> Boolean = File::exists): MediaVideo? {
        val dataIndex =
            getColumnIndex(MediaStore.Video.Media.DATA).takeIf { it >= 0 } ?: return null
        val idIndex = getColumnIndex(MediaStore.Video.Media._ID).takeIf { it >= 0 } ?: return null
        val displayNameIndex =
            getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME).takeIf { it >= 0 } ?: return null
        val durationIndex =
            getColumnIndex(MediaStore.Video.Media.DURATION).takeIf { it >= 0 } ?: return null
        val widthIndex =
            getColumnIndex(MediaStore.Video.Media.WIDTH).takeIf { it >= 0 } ?: return null
        val heightIndex =
            getColumnIndex(MediaStore.Video.Media.HEIGHT).takeIf { it >= 0 } ?: return null
        val sizeIndex =
            getColumnIndex(MediaStore.Video.Media.SIZE).takeIf { it >= 0 } ?: return null
        val dateModifiedIndex =
            getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED).takeIf { it >= 0 } ?: return null
        val dateAddedIndex =
            getColumnIndex(MediaStore.Video.Media.DATE_ADDED).takeIf { it >= 0 } ?: return null

        val path = getString(dataIndex) ?: return null
        val file = File(path)
        if (!exists(file)) return null
        val id = getLong(idIndex)
        return MediaVideo(
            id = id,
            path = path,
            title = file.name,
            parentPath = file.parent ?: "/",
            uri = ContentUris.withAppendedId(
                VIDEO_COLLECTION_URI,
                id,
            ),
            displayName = getString(displayNameIndex) ?: file.name,
            duration = getLong(durationIndex),
            width = getInt(widthIndex),
            height = getInt(heightIndex),
            size = getLong(sizeIndex),
            dateModified = getLong(dateModifiedIndex),
            dateAdded = getLong(dateAddedIndex),
        )
    }
}

/**
 * 69 mod: "is this file still there" for a long list: reads each folder once instead of asking the
 * phone's (slow) storage layer about every single file.
 */
private class Mod69ExistingFiles {
    private val names = HashMap<String, Set<String>>()
    private val asked = HashMap<String, Int>()

    fun contains(file: File): Boolean {
        val dir = file.parent ?: return file.exists()
        val listed = names[dir] ?: run {
            // a folder with only a few videos is quicker to ask file by file
            val count = (asked[dir] ?: 0) + 1
            asked[dir] = count
            if (count < 4) return file.exists()
            (File(dir).list()?.toHashSet() ?: emptySet()).also { names[dir] = it }
        }
        return file.name in listed || file.exists()
    }
}

// 69 mod: first value at once, then the newest value at most every [ms]
private fun <T> Flow<T>.mod69Throttle(ms: Long): Flow<T> = kotlinx.coroutines.flow.channelFlow {
    var last = 0L
    this@mod69Throttle.conflate().collect { v ->
        val wait = last + ms - android.os.SystemClock.elapsedRealtime()
        if (wait > 0) kotlinx.coroutines.delay(wait)
        send(v)
        last = android.os.SystemClock.elapsedRealtime()
    }
}
