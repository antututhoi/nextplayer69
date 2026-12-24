package dev.anilbeesetti.nextplayer.feature.player.mod69

import android.util.TypedValue
import androidx.annotation.OptIn
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import kotlin.math.abs

/**
 * 69 mod: touch the subtitle itself: drag it up / down to move it, pinch it to change its size, swipe it
 * sideways to hear the line again (left to right) or go one more line back. Touches anywhere else, and
 * plain taps, are not affected.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun Modifier.mod69SubtitleGestures(player: Player, enabled: Boolean, textSizeSp: Int): Modifier {
    if (!enabled) return this
    val context = LocalContext.current
    val textSize = rememberUpdatedState(newValue = textSizeSp)
    val lines = remember(player) { SubtitleLines() }
    LaunchedEffect(Unit) { Mod69SubStore.init(context) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                if (cueGroup.cues.isNotEmpty()) lines.started(at = player.currentPosition)
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) = lines.clear()
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return pointerInput(player) {
        detectSubtitleGestures(
            isOnSubtitle = { position ->
                val style = Mod69SubStore.state.value
                val cues = player.currentCues.cues.filter { !it.text.isNullOrBlank() }
                if (cues.isEmpty()) return@detectSubtitleGestures false
                val row = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    textSize.value * style.scalePercent / 100f,
                    context.resources.displayMetrics,
                ) * 1.35f
                val rows = cues.sumOf { cue -> cue.text.toString().count { it == '\n' } + 1 }
                val bottom = size.height * (1f - style.bottomPercent / 100f)
                val margin = 14.dp.toPx()
                position.y in (bottom - rows * row - margin)..(bottom + margin) &&
                    position.x in size.width * 0.12f..size.width * 0.88f
            },
            onMove = { fraction ->
                Mod69SubStore.update {
                    it.copy(bottomPercent = (fraction.first - fraction.second * 100f).toInt().coerceIn(0, 85))
                }
            },
            onScale = { from, zoom ->
                Mod69SubStore.update { it.copy(scalePercent = (from * zoom).toInt().coerceIn(50, 300)) }
            },
            onSideways = { toRight ->
                lines.lineToRepeat(position = player.currentPosition, oneMoreBack = !toRight)
                    ?.let(block = player::seekTo)
            },
        )
    }
}

/** Start times of the lines shown so far. */
private class SubtitleLines {
    private val starts = ArrayList<Long>()

    fun started(at: Long) {
        if (starts.none { abs(it - at) < 300 }) starts.add(at)
        if (starts.size > 400) starts.removeAt(0)
    }

    fun clear() = starts.clear()

    fun lineToRepeat(position: Long, oneMoreBack: Boolean): Long? {
        val before = starts.filter { it <= position + 100 }.sortedDescending()
        return (if (oneMoreBack) before.getOrNull(1) ?: before.firstOrNull() else before.firstOrNull())
            ?.let { (it - 150).coerceAtLeast(0) }
    }
}

private suspend fun PointerInputScope.detectSubtitleGestures(
    isOnSubtitle: PointerInputScope.(Offset) -> Boolean,
    onMove: (Pair<Int, Float>) -> Unit,
    onScale: (Int, Float) -> Unit,
    onSideways: (Boolean) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!this@detectSubtitleGestures.isOnSubtitle(down.position)) return@awaitEachGesture
        val startPercent = Mod69SubStore.state.value.bottomPercent
        val startScale = Mod69SubStore.state.value.scalePercent
        var moved = Offset.Zero
        var zoom = 1f
        // 0 = not known yet, 1 = up / down, 2 = sideways, 3 = pinch
        var mode = 0
        while (true) {
            // before the video's own gestures, so a used touch never also changes the volume or seeks
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            if (pressed.size >= 2 && mode != 2) {
                zoom *= event.calculateZoom()
                mode = 3
            } else if (pressed.size == 1 && mode != 3) {
                moved += pressed.first().positionChange()
                if (mode == 0 && moved.getDistance() > viewConfiguration.touchSlop) {
                    mode = if (abs(moved.y) >= abs(moved.x)) 1 else 2
                }
            }
            when (mode) {
                1 -> onMove(startPercent to moved.y / size.height)
                3 -> onScale(startScale, zoom)
            }
            if (mode != 0) event.changes.forEach { it.consume() }
        }
        if (mode == 2 && abs(moved.x) > 40.dp.toPx()) onSideways(moved.x > 0)
    }
}
