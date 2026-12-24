package dev.anilbeesetti.nextplayer.core.media.network.datasource

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/** 69 mod: reads through [Mod69CloudFiles]; falls back to [normal] for files that can't jump. */
@UnstableApi
internal class Mod69CloudDataSource(
    private val context: Context,
    private val normal: DataSource,
) : DataSource {
    private var file: Mod69CloudFiles.CloudFile? = null
    private var useNormal = false
    private var position = 0L
    private var left = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        close()
        val opened = try {
            Mod69CloudFiles.acquire(context = context, uri = dataSpec.uri)
        } catch (e: IOException) {
            throw e
        } catch (e: RuntimeException) {
            throw IOException(e)
        }
        if (opened == null) {
            useNormal = true
            return normal.open(dataSpec)
        }
        file = opened
        position = dataSpec.position
        val rest = if (opened.size > 0) (opened.size - position).coerceAtLeast(minimumValue = 0) else C.LENGTH_UNSET.toLong()
        left = when {
            dataSpec.length == C.LENGTH_UNSET.toLong() -> rest
            rest == C.LENGTH_UNSET.toLong() -> dataSpec.length
            else -> minOf(dataSpec.length, rest)
        }
        return left
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (useNormal) return normal.read(buffer, offset, length)
        if (length == 0) return 0
        if (left == 0L) return C.RESULT_END_OF_INPUT
        val source = file ?: throw IOException("read before open")
        val wanted = if (left == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), left).toInt()
        val n = try {
            source.read(position = position, buffer = buffer, offset = offset, length = wanted)
        } catch (e: java.io.InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            // the cloud connection broke: the player's own retry then opens the file again
            Mod69CloudFiles.drop(file = source)
            throw e
        }
        if (n <= 0) return C.RESULT_END_OF_INPUT
        position += n
        if (left != C.LENGTH_UNSET.toLong()) left -= n
        return n
    }

    override fun getUri(): Uri? = file?.uri ?: if (useNormal) normal.uri else null

    override fun addTransferListener(transferListener: TransferListener) =
        normal.addTransferListener(transferListener)

    override fun close() {
        file?.let(block = Mod69CloudFiles::release)
        file = null
        if (useNormal) {
            useNormal = false
            normal.close()
        }
    }
}
