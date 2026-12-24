package dev.anilbeesetti.nextplayer.core.media.network.datasource

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.FileDescriptor
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 69 mod: quick reading of videos from other apps' folders (RSAF / rclone, and other cloud apps).
 *
 * The player opens a file again for every jump, and a video needs three or four of them before the
 * first picture: start, index (often at the end of the file), first pictures. Over rclone every open
 * costs a round trip to the cloud. Here a file is opened once and kept open for a while, and
 * [warmUp] fetches the start and the index while the player screen is still opening.
 */
object Mod69CloudFiles {
    private const val HEAD = 1 shl 20
    private const val MAX_INDEX = 6L shl 20
    private const val KEEP_OPEN_MS = 30_000L
    private const val PIECE = 128 shl 10

    private val files = HashMap<String, CloudFile>()
    private val opening = HashMap<String, Any>()
    private val workers = Executors.newCachedThreadPool { r -> Thread(r, "mod69-cloud").apply { isDaemon = true } }
    private val cleaner = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "mod69-cloud-close").apply { isDaemon = true }
    }

    /** Files of other apps; the phone's own video list and this app's private files are quick already. */
    fun handles(context: Context, uri: Uri): Boolean = uri.scheme == "content" &&
        uri.authority != "media" &&
        uri.authority?.startsWith(prefix = context.packageName) != true

    /** Opens [uri] and fetches what the player reads first. Returns at once. */
    fun warmUp(context: Context, uri: Uri) {
        if (!handles(context = context, uri = uri)) return
        val app = context.applicationContext
        workers.execute {
            runCatching {
                val file = acquire(context = app, uri = uri) ?: return@execute
                try {
                    file.fetchStart(app)
                } finally {
                    release(file = file)
                }
            }
        }
    }

    /** null: the app that owns the file only streams it (no jumping); read it the normal way. */
    @Throws(IOException::class)
    internal fun acquire(context: Context, uri: Uri): CloudFile? {
        val key = uri.toString()
        val lock = synchronized(files) {
            files[key]?.let {
                it.users++
                return it
            }
            opening.getOrPut(key) { Any() }
        }
        synchronized(lock) {
            synchronized(files) {
                files[key]?.let {
                    it.users++
                    return it
                }
            }
            val afd = context.contentResolver.openAssetFileDescriptor(uri, "r")
                ?: throw IOException("The file can't be opened")
            val seekable = afd.startOffset == 0L && try {
                Os.lseek(afd.fileDescriptor, 0, OsConstants.SEEK_CUR)
                true
            } catch (_: ErrnoException) {
                false
            }
            if (!seekable) {
                afd.close()
                return null
            }
            val file = CloudFile(uri = uri, afd = afd)
            synchronized(files) {
                file.users = 1
                files[key] = file
                opening.remove(key)
            }
            return file
        }
    }

    internal fun release(file: CloudFile) {
        synchronized(files) {
            file.users--
            file.idleSince = SystemClock.elapsedRealtime()
        }
        cleaner.schedule({ closeIdle(olderThanMs = KEEP_OPEN_MS) }, KEEP_OPEN_MS + 500, TimeUnit.MILLISECONDS)
    }

    /** The player is gone: nothing needs to stay open. */
    fun closeIdle() = cleaner.execute { closeIdle(olderThanMs = 0) }

    /** Forget a file that gave errors, so the next try opens it fresh. */
    internal fun drop(file: CloudFile) {
        synchronized(files) { if (files[file.uri.toString()] === file) files.remove(file.uri.toString()) }
    }

    private fun closeIdle(olderThanMs: Long) {
        val now = SystemClock.elapsedRealtime()
        val old = synchronized(files) {
            files.values.filter { it.users <= 0 && now - it.idleSince >= olderThanMs }
                .onEach { files.remove(it.uri.toString()) }
        }
        old.forEach { runCatching { it.afd.close() } }
    }

    internal class CloudFile(val uri: Uri, val afd: AssetFileDescriptor) {
        var users = 0
        var idleSince = 0L

        val size: Long = afd.length.takeIf { it > 0 }
            ?: runCatching { Os.fstat(afd.fileDescriptor).st_size }.getOrDefault(0L)

        @Volatile
        private var parts: List<Part> = emptyList()
        private var started = false

        /** Bytes of the file held in memory, maybe still being fetched. */
        private class Part(val start: Long, val length: Int) {
            val bytes = ByteArray(length)
            var filled = 0
            var done = false
        }

        fun fetchStart(context: Context) {
            synchronized(this) {
                if (started) return
                started = true
            }
            val head = Part(start = 0, length = if (size > 0) minOf(size, HEAD.toLong()).toInt() else HEAD)
            parts = parts + head
            fill(part = head, fd = afd.fileDescriptor)
            val index = indexPlace(head = head) ?: return
            val length = minOf(size - index, MAX_INDEX).toInt()
            if (index < head.length || length <= 0) return
            val tail = Part(start = index, length = length)
            parts = parts + tail
            // its own opening, so the player can go on reading the start meanwhile
            val second = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
            if (second == null) {
                synchronized(tail) {
                    tail.done = true
                    (tail as Object).notifyAll()
                }
                return
            }
            second.use { fill(part = tail, fd = it.fileDescriptor) }
        }

        private fun fill(part: Part, fd: FileDescriptor) {
            try {
                while (part.filled < part.length) {
                    val n = Os.pread(fd, part.bytes, part.filled, minOf(PIECE, part.length - part.filled), part.start + part.filled)
                    if (n <= 0) break
                    synchronized(part) {
                        part.filled += n
                        (part as Object).notifyAll()
                    }
                }
            } catch (_: Exception) {
                // the player reads this place itself and reports the real error
            } finally {
                synchronized(part) {
                    part.done = true
                    (part as Object).notifyAll()
                }
            }
        }

        /** Where the index of the video is, when it is not in the first part of the file. */
        private fun indexPlace(head: Part): Long? {
            if (size <= head.length) return null
            val b = ByteBuffer.wrap(head.bytes, 0, head.filled)
            if (head.filled < 64) return null
            return if (b.getInt(0) == 0x1A45DFA3) matroskaCues(b = b) else mp4Moov(b = b)
        }

        private fun mp4Moov(b: ByteBuffer): Long? {
            var pos = 0L
            while (pos + 16 <= b.limit()) {
                val at = pos.toInt()
                var length = b.getInt(at).toLong() and 0xFFFFFFFFL
                val type = String(b.array(), at + 4, 4, Charsets.US_ASCII)
                if (type == "moov") return null
                if (!type.all { it.isLetterOrDigit() || it == ' ' }) return null
                if (length == 1L) length = b.getLong(at + 8)
                if (length < 8) return null
                pos += length
                // the part with the pictures comes first: the index follows it
                if (type == "mdat") return pos.takeIf { it < size }
            }
            return null
        }

        /** Matroska / WebM: the "SeekHead" near the start says where the "Cues" (index) are. */
        private fun matroskaCues(b: ByteBuffer): Long? = runCatching {
            val r = Ebml(b = b)
            r.id()
            val header = r.size().toInt()
            r.pos += header
            if (r.id() != 0x18538067L) return null
            r.size()
            val segment = r.pos
            var guard = 0
            while (guard++ < 12) {
                val id = r.id()
                val end = r.size() + r.pos
                if (id == 0x114D9B74L) {
                    while (r.pos < end) {
                        r.id()
                        val entryEnd = r.size() + r.pos
                        var target = 0L
                        var place = -1L
                        while (r.pos < entryEnd) {
                            val field = r.id()
                            val value = r.number(length = r.size().toInt())
                            if (field == 0x53ABL) target = value else if (field == 0x53ACL) place = value
                        }
                        if (target == 0x1C53BB6BL && place > 0) return segment + place
                    }
                    return null
                }
                if (id == 0x1F43B675L) return null
                r.pos = end.toInt()
            }
            null
        }.getOrNull()

        private class Ebml(val b: ByteBuffer) {
            var pos = 0
            fun id(): Long = variable(keepMark = true)
            fun size(): Long = variable(keepMark = false)
            fun number(length: Int): Long {
                var v = 0L
                repeat(length) { v = (v shl 8) or (b.get(pos++).toLong() and 0xFF) }
                return v
            }

            private fun variable(keepMark: Boolean): Long {
                val first = b.get(pos++).toInt() and 0xFF
                val length = Integer.numberOfLeadingZeros(first) - 23
                check(value = length in 1..8)
                var v = (if (keepMark) first else first and ((1 shl (8 - length)) - 1)).toLong()
                repeat(length - 1) { v = (v shl 8) or (b.get(pos++).toLong() and 0xFF) }
                return v
            }
        }

        /** Reads at [position]; -1 at the end of the file. */
        @Throws(IOException::class)
        fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
            for (part in parts) {
                val from = position - part.start
                if (from < 0 || from >= part.length) continue
                synchronized(part) {
                    val until = SystemClock.elapsedRealtime() + 20_000
                    while (part.filled <= from && !part.done) {
                        val left = until - SystemClock.elapsedRealtime()
                        if (left <= 0) break
                        try {
                            (part as Object).wait(left)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            throw java.io.InterruptedIOException()
                        }
                    }
                    if (part.filled > from) {
                        val n = minOf(length.toLong(), part.filled - from).toInt()
                        System.arraycopy(part.bytes, from.toInt(), buffer, offset, n)
                        return n
                    }
                }
            }
            return try {
                val n = Os.pread(afd.fileDescriptor, buffer, offset, length, position)
                if (n <= 0) -1 else n
            } catch (e: ErrnoException) {
                throw IOException(e)
            }
        }
    }
}
