package com.zachgrosser.barkeep

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlin.math.roundToInt

const val BEST = 10

// 1 to 10 on a slider or with the dial. Goes back with the rating, or 0 to clear it.
class RatingScreen(sealedActivity: SealedLightActivity, private val current: Int) :
    SimpleLightScreen<Int>(sealedActivity) {

    private var rating by mutableIntStateOf(current)

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val turn = dialTurn(keyCode)
        if (turn == 0) return super.onKeyDown(keyCode, event)
        rating = if (rating == 0) MIDDLE else (rating + turn).coerceIn(1, BEST)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent) = dialTurn(keyCode) != 0 || super.onKeyUp(keyCode, event)

    @Composable
    override fun Content() {
        BarTheme {
            RatingContent(
                rating = rating,
                onRating = { rating = it },
                onClear = if (current > 0) ({ goBack(0) }) else null,
                onSave = { if (rating > 0) goBack(rating) else goBack() },
                onBack = { goBack() },
            )
        }
    }

    private companion object {
        const val MIDDLE = 5
    }
}

@Composable
internal fun RatingContent(rating: Int, onRating: (Int) -> Unit, onClear: (() -> Unit)?, onSave: () -> Unit, onBack: () -> Unit) {
    val unit = 1f.gridUnitsAsDp()
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(leftButton = backButton(onBack), center = LightTopBarCenter.Text("Rating"))
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = unit * 2f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            LightText(text = if (rating == 0) "–" else rating.toString(), variant = LightTextVariant.Title, lighten = rating == 0)
            Slider(rating, onRating)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LightText(text = "1", variant = LightTextVariant.Detail, lighten = true)
                LightText(text = BEST.toString(), variant = LightTextVariant.Detail, lighten = true)
            }
        }
        BottomActions(listOfNotNull(onClear?.let { "Clear" to it }, "Save" to onSave))
    }
}

@Composable
private fun Slider(rating: Int, onRating: (Int) -> Unit) {
    val colors = LightThemeTokens.colors
    val changed by rememberUpdatedState(onRating)
    val unit = 1f.gridUnitsAsDp()
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(unit * 4f)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(rating.toFloat(), 1f..BEST.toFloat(), BEST - 2)
                setProgress { changed(it.roundToInt().coerceIn(1, BEST)); true }
            }
            .pointerInput(Unit) {
                val radius = unit.toPx() * KNOB
                fun at(x: Float) = (1 + (x - radius) / (size.width - 2 * radius) * (BEST - 1)).roundToInt().coerceIn(1, BEST)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    changed(at(down.position.x))
                    horizontalDrag(down.id) {
                        changed(at(it.position.x))
                        it.consume()
                    }
                }
            },
    ) {
        val radius = unit.toPx() * KNOB
        val line = unit.toPx() * 0.09f
        fun x(value: Int) = radius + (size.width - 2 * radius) * (value - 1) / (BEST - 1)
        val middle = center.y
        drawLine(colors.contentSecondary, Offset(x(1), middle), Offset(x(BEST), middle), line, StrokeCap.Round)
        for (value in 1..BEST) drawCircle(colors.contentSecondary, line * 1.6f, Offset(x(value), middle))
        if (rating > 0) {
            drawLine(colors.content, Offset(x(1), middle), Offset(x(rating), middle), line * 1.6f, StrokeCap.Round)
            drawCircle(colors.content, radius, Offset(x(rating), middle))
        }
    }
}

// The size of the round part, in grid units.
private const val KNOB = 0.65f
