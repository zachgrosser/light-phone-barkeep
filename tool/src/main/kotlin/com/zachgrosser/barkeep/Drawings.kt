package com.zachgrosser.barkeep

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.gridUnitsAsDp

// Our own drawings, for what Light's icons don't have. The bookmark is in Bookmark.kt.

// A bottle, filled as far as the real one, with its cork in until it's opened. Dragging up and down on it does the same as the dial.
@Composable
internal fun BottleDrawing(level: Int, corked: Boolean, onTurn: ((Int) -> Unit)?, modifier: Modifier = Modifier) {
    val color = LightThemeTokens.colors.content
    val turn by rememberUpdatedState(onTurn)
    var dragged by remember { mutableFloatStateOf(0f) }
    val drag = if (onTurn == null) {
        Modifier
    } else {
        Modifier.pointerInput(Unit) {
            val step = size.height * (FULL_LINE_FROM - FULL_LINE_TO) * LEVEL_STEP / 100
            detectVerticalDragGestures(onDragStart = { dragged = 0f }) { change, amount ->
                change.consume()
                dragged -= amount
                val steps = (dragged / step).toInt()
                if (steps != 0) {
                    dragged -= steps * step
                    turn?.invoke(steps)
                }
            }
        }
    }
    Canvas(
        modifier
            .size(3.2f.gridUnitsAsDp(), 8.5f.gridUnitsAsDp())
            .then(drag)
            .semantics { contentDescription = if (corked) "Unopened" else "$level% full" },
    ) {
        val line = 0.09f.gridUnitsAsDpIn(this.size)
        val glass = bottle(size, line / 2)
        val inside = bottle(size, line * 2.2f)
        val top = size.height * (FULL_LINE_FROM - (FULL_LINE_FROM - FULL_LINE_TO) * level / 100)
        if (level > 0) {
            clipPath(inside) { drawRect(color, Offset(0f, top), Size(size.width, size.height - top)) }
        }
        if (corked) {
            val width = size.width * 0.2f
            val left = (size.width - width) / 2
            drawRoundRect(color, Offset(left, 0f), Size(width, size.height * LIP - line), CornerRadius(line))
        }
        drawPath(glass, color, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// Where the glass starts, below the cork.
private const val LIP = 0.07f

// How far down the drawing a full bottle comes, right to the top, and an empty one.
private const val FULL_LINE_TO = LIP
private const val FULL_LINE_FROM = 0.985f

private fun Float.gridUnitsAsDpIn(size: Size) = this * size.height / 8.5f

// Straight sides, round shoulders and a neck with a lip.
private fun bottle(size: Size, inset: Float): Path {
    val left = inset
    val right = size.width - inset
    val bottom = size.height - inset
    val neckLeft = size.width * 0.35f + inset
    val neckRight = size.width - neckLeft
    val shoulder = size.height * 0.46f
    val neck = size.height * 0.3f
    val corner = size.width * 0.12f
    return Path().apply {
        moveTo(neckLeft, size.height * LIP + inset)
        lineTo(neckRight, size.height * LIP + inset)
        lineTo(neckRight, neck)
        cubicTo(neckRight, neck + (shoulder - neck) * 0.6f, right, neck + (shoulder - neck) * 0.45f, right, shoulder)
        lineTo(right, bottom - corner)
        quadraticTo(right, bottom, right - corner, bottom)
        lineTo(left + corner, bottom)
        quadraticTo(left, bottom, left, bottom - corner)
        lineTo(left, shoulder)
        cubicTo(left, neck + (shoulder - neck) * 0.45f, neckLeft, neck + (shoulder - neck) * 0.6f, neckLeft, neck)
        close()
    }
}

// The backspace on the number keys.
@Composable
internal fun DeleteIcon(modifier: Modifier = Modifier) {
    val color = LightThemeTokens.colors.content
    Canvas(modifier.size(2f.gridUnitsAsDp(), 1.4f.gridUnitsAsDp())) {
        val line = size.height * 0.07f
        val stroke = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val outline = Path().apply {
            moveTo(line, size.height / 2)
            lineTo(size.width * 0.3f, line)
            lineTo(size.width - line, line)
            lineTo(size.width - line, size.height - line)
            lineTo(size.width * 0.3f, size.height - line)
            close()
        }
        drawPath(outline, color, style = stroke)
        val middle = Offset(size.width * 0.62f, size.height / 2)
        val arm = size.height * 0.18f
        drawLine(color, middle + Offset(-arm, -arm), middle + Offset(arm, arm), line, StrokeCap.Round)
        drawLine(color, middle + Offset(-arm, arm), middle + Offset(arm, -arm), line, StrokeCap.Round)
    }
}
