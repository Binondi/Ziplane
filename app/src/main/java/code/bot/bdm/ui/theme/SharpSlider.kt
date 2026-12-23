package code.bot.bdm.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
@Composable
fun SharpSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    modifier: Modifier = Modifier,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant
    val tickInactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val tickActiveColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    val thumbBorderColor = MaterialTheme.colorScheme.background

    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    var widthPx by remember { mutableFloatStateOf(1f) }
    val stepsCount = (range.last - range.first).coerceAtLeast(1)
    val fraction = ((value - range.first).toFloat() / stepsCount.toFloat()).coerceIn(0f, 1f)

    fun updateFromX(x: Float) {
        val pad = 10f
        val usable = (widthPx - pad * 2f).coerceAtLeast(1f)
        val norm = ((x - pad) / usable).coerceIn(0f, 1f)
        val next = (range.first + norm * stepsCount).roundToInt().coerceIn(range.first, range.last)
        if (next != latestValue) {
            latestOnValueChange(next)
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(range) {
                detectTapGestures { offset -> updateFromX(offset.x) }
            }
            .pointerInput(range) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    updateFromX(change.position.x)
                }
            },
    ) {
        val pad = 6.dp.toPx()
        val usableWidth = (size.width - pad * 2f).coerceAtLeast(1f)
        val midY = size.height / 2f
        val trackHeight = 4.dp.toPx()
        val thumbW = 10.dp.toPx()
        val thumbH = 18.dp.toPx()
        val thumbX = pad + usableWidth * fraction

        drawRect(
            color = inactiveColor,
            topLeft = Offset(pad, midY - trackHeight / 2f),
            size = Size(usableWidth, trackHeight),
        )
        drawRect(
            color = activeColor,
            topLeft = Offset(pad, midY - trackHeight / 2f),
            size = Size((thumbX - pad).coerceAtLeast(0f), trackHeight),
        )
        if (stepsCount <= 16) {
            for (i in 0..stepsCount) {
                val tx = pad + usableWidth * (i.toFloat() / stepsCount.toFloat())
                val isPassed = i <= (value - range.first)
                drawLine(
                    color = if (isPassed) tickActiveColor else tickInactiveColor,
                    start = Offset(tx, midY - trackHeight / 2f - 2.dp.toPx()),
                    end = Offset(tx, midY + trackHeight / 2f + 2.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
            }
        }
        drawRect(
            color = activeColor,
            topLeft = Offset(thumbX - thumbW / 2f, midY - thumbH / 2f),
            size = Size(thumbW, thumbH),
        )
        drawRect(
            color = thumbBorderColor,
            topLeft = Offset(thumbX - thumbW / 2f, midY - thumbH / 2f),
            size = Size(thumbW, thumbH),
            style = Stroke(width = 1.5.dp.toPx()),
        )
    }
}
