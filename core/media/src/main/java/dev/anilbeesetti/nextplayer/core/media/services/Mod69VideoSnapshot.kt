package dev.anilbeesetti.nextplayer.core.media.services

import android.content.Context
import android.net.Uri
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * 69 mod: the last known video list, kept in a small file. The home screen shows it at once when the
 * app starts, and the real list (MediaStore, cloud folders) replaces it when it is ready.
 */
internal class Mod69VideoSnapshot(context: Context) {
    private val file = File(context.filesDir, "mod69_video_list.bin")

    @Synchronized
    fun read(): List<MediaVideo>? = runCatching {
        if (!file.exists()) return null
        DataInputStream(file.inputStream().buffered(BUFFER)).use { input ->
            if (input.readInt() != VERSION) return null
            List(input.readInt()) {
                MediaVideo(
                    id = input.readLong(),
                    uri = Uri.parse(input.readUTF()),
                    path = input.readUTF(),
                    title = input.readUTF(),
                    parentPath = input.readUTF(),
                    displayName = input.readUTF(),
                    duration = input.readLong(),
                    size = input.readLong(),
                    width = input.readInt(),
                    height = input.readInt(),
                    dateModified = input.readLong(),
                    dateAdded = input.readLong(),
                )
            }
        }
    }.getOrNull()

    @Synchronized
    fun write(videos: List<MediaVideo>) {
        val temp = File(file.path + ".tmp")
        runCatching {
            DataOutputStream(temp.outputStream().buffered(BUFFER)).use { out ->
                out.writeInt(VERSION)
                out.writeInt(videos.size)
                videos.forEach { video ->
                    out.writeLong(video.id)
                    out.writeUTF(video.uri.toString())
                    out.writeUTF(video.path)
                    out.writeUTF(video.title)
                    out.writeUTF(video.parentPath)
                    out.writeUTF(video.displayName)
                    out.writeLong(video.duration)
                    out.writeLong(video.size)
                    out.writeInt(video.width)
                    out.writeInt(video.height)
                    out.writeLong(video.dateModified)
                    out.writeLong(video.dateAdded)
                }
            }
            temp.renameTo(file)
        }.onFailure { temp.delete() }
    }

    private companion object {
        const val VERSION = 0x69000001
        const val BUFFER = 1 shl 16
    }
}
