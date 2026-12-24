package dev.anilbeesetti.nextplayer.feature.player.mod69

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class Spark(
    val start: Offset,
    val direction: Float,
    val speed: Float,
    val color: Color,
    val born: Long,
    val star: Boolean,
)

private val COLORS = listOf(0xFFFFD54F, 0xFF4FC3F7, 0xFFFF8A65, 0xFF81C784, 0xFFBA68C8, 0xFFF06292).map { Color(it) }
private const val LIFE_MS = 900f

/** 69 mod: while the screen is locked for kids, touches make stars and dots. The video is not affected. */
@Composable
internal fun Mod69TouchEffects(modifier: Modifier = Modifier) {
    val sparks = remember { mutableStateListOf<Spark>() }
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sparks.isNotEmpty()) {
        while (sparks.isNotEmpty()) {
            withFrameMillis { now = it }
            sparks.removeAll { now - it.born > LIFE_MS && it.born > 0 }
        }
    }
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var last = Offset.Unspecified
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        for (change in event.changes) {
                            if (!change.pressed) {
                                last = Offset.Unspecified
                                continue
                            }
                            val far = last == Offset.Unspecified || (change.position - last).getDistance() > 28.dp.toPx()
                            if (!far || sparks.size > 160) continue
                            last = change.position
                            val time = android.os.SystemClock.uptimeMillis()
                            repeat(times = 7) {
                                sparks += Spark(
                                    start = change.position,
                                    direction = Random.nextFloat() * 2f * PI.toFloat(),
                                    speed = 60f + Random.nextFloat() * 130f,
                                    color = COLORS.random(),
                                    born = time,
                                    star = it % 2 == 0,
                                )
                            }
                        }
                    }
                }
            },
    ) {
        for (spark in sparks) {
            val age = ((now - spark.born) / LIFE_MS).coerceIn(0f, 1f)
            val distance = spark.speed.dp.toPx() * (1f - (1f - age) * (1f - age))
            val center = spark.start + Offset(cos(spark.direction) * distance, sin(spark.direction) * distance)
            val radius = 9.dp.toPx() * (1f - age * 0.6f)
            val color = spark.color.copy(alpha = 1f - age)
            if (spark.star) star(center = center, radius = radius * 1.4f, color = color, turn = age * 3f) else drawCircle(color, radius, center)
        }
    }
}

private fun DrawScope.star(center: Offset, radius: Float, color: Color, turn: Float) {
    val path = Path()
    repeat(times = 10) { i ->
        val r = if (i % 2 == 0) radius else radius * 0.45f
        val a = turn + i * PI.toFloat() / 5f
        val x = center.x + cos(a) * r
        val y = center.y + sin(a) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}
