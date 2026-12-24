package dev.anilbeesetti.nextplayer.feature.player.service

import android.content.Context
import android.net.Uri
import java.io.File

/** 69 mod: subtitle files of cloud videos, copied to the phone once so later starts need no network. */
internal object Mod69CloudSubtitle {
    private const val KEEP_MS = 30L * 24 * 60 * 60 * 1000

    fun copy(context: Context, uri: Uri, name: String): Uri {
        val dir = File(context.cacheDir, "mod69_cloud_subs").apply { mkdirs() }
        val extension = name.substringAfterLast(delimiter = '.', missingDelimiterValue = "srt")
        val file = File(dir, "${uri.toString().hashCode().toUInt()}_${name.hashCode().toUInt()}.$extension")
        if (file.length() > 0) return Uri.fromFile(file)
        val temp = File.createTempFile("sub", null, dir)
        try {
            checkNotNull(value = context.contentResolver.openInputStream(uri)).use { input ->
                temp.outputStream().use { input.copyTo(out = it) }
            }
            temp.renameTo(file)
        } finally {
            temp.delete()
        }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > KEEP_MS }
            ?.forEach { it.delete() }
        return Uri.fromFile(file)
    }
}
