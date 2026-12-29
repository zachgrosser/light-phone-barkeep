package com.zachgrosser.barkeep

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import java.math.BigDecimal

// A number and what goes around it, like the % after an ABV.
data class NumberEntry(
    val title: String,
    val before: String = "",
    val after: String = "",
    val digits: Int = 4,
    val decimals: Int = 0,
    val most: Int? = null,
    // Where the dial starts when there's nothing yet, and how far a notch goes.
    val start: Int = 0,
    val step: Int = 1,
    val submit: String = "Save",
) {
    // What's there after pressing [key]: a digit, a point, or DELETE.
    fun press(text: String, key: String): String {
        val next = when (key) {
            DELETE -> text.dropLast(1)
            "." -> if (decimals == 0 || '.' in text) text else text.ifEmpty { "0" } + "."
            else -> if (text == "0") key else text + key
        }
        val fits = next.substringBefore('.').length <= digits && next.substringAfter('.', "").length <= decimals &&
            (most == null || (next.toDoubleOrNull() ?: 0.0) <= most)
        return if (fits) next else text
    }

    fun turn(text: String, turn: Int): String {
        val now = text.toBigDecimalOrNull() ?: return start.toString()
        val next = (now + BigDecimal(turn * step)).max(BigDecimal.ZERO).toPlainString()
        val fits = next.substringBefore('.').length <= digits && (most == null || next.toDouble() <= most)
        return if (fits) next else text
    }

    companion object {
        const val DELETE = "⌫"

        fun abv() = NumberEntry("ABV", after = "%", digits = 3, decimals = 2, most = 100, start = 40)
        fun volume() = NumberEntry("Volume", after = " ml", digits = 5, start = 750, step = 50)
        fun price(currency: String) = NumberEntry("Price", before = currencySign(currency), digits = 7, decimals = 2, start = 50)
        fun year(title: String) = NumberEntry(title, start = yearAt(System.currentTimeMillis()).toInt())
        fun barcode() = NumberEntry("Barcode", digits = 14, submit = "Look up")

        // The details that are numbers. The rest are typed.
        fun detail(label: String): NumberEntry? = when (label) {
            AGE -> NumberEntry(AGE, after = " years", digits = 2, start = 10)
            DISTILLED, BOTTLED, VINTAGE -> year(label)
            else -> null
        }
    }
}

// Numbers on big keys, instead of the keyboard. Goes back with the number, or "" when it's empty.
class NumberScreen(sealedActivity: SealedLightActivity, private val entry: NumberEntry, current: String) :
    SimpleLightScreen<String>(sealedActivity) {

    private var text by mutableStateOf(current.takeIf { it.toBigDecimalOrNull() != null }.orEmpty())

    // The first digit replaces what was there. A point or the delete key carries on with it.
    private var fresh = true

    private fun press(key: String) {
        val from = if (fresh && key.first().isDigit()) "" else text
        text = entry.press(from, key)
        fresh = false
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val turn = dialTurn(keyCode)
        if (turn == 0) return super.onKeyDown(keyCode, event)
        text = entry.turn(text, turn)
        fresh = true
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent) = dialTurn(keyCode) != 0 || super.onKeyUp(keyCode, event)

    @Composable
    override fun Content() {
        BarTheme {
            NumberContent(entry, text, onKey = ::press, onSave = { goBack(text.trimEnd('.')) }, onBack = { goBack() })
        }
    }
}

@Composable
internal fun NumberContent(entry: NumberEntry, text: String, onKey: (String) -> Unit, onSave: () -> Unit, onBack: () -> Unit) {
    val unit = 1f.gridUnitsAsDp()
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(leftButton = backButton(onBack), center = LightTopBarCenter.Text(entry.title))
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = unit * 0.5f, bottom = unit),
            horizontalArrangement = Arrangement.Center,
        ) {
            LightText(text = entry.before, variant = LightTextVariant.Heading, lighten = text.isEmpty())
            LightText(text = text.ifEmpty { "–" }, variant = LightTextVariant.Heading, lighten = text.isEmpty())
            LightText(text = if (text == "1") entry.after.removeSuffix("s") else entry.after, variant = LightTextVariant.Heading, lighten = text.isEmpty())
        }
        val last = listOf(if (entry.decimals > 0) "." else "", "0", NumberEntry.DELETE)
        (listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")) + listOf(last)).forEach { keys ->
            Row(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = unit * 2f)) {
                keys.forEach { key -> Key(key, onKey, Modifier.weight(1f)) }
            }
        }
        BottomActions(listOf(entry.submit to onSave))
    }
}

@Composable
private fun Key(key: String, onKey: (String) -> Unit, modifier: Modifier) {
    val press = if (key.isEmpty()) Modifier else Modifier.lightClickable { onKey(key) }
    Box(modifier = modifier.fillMaxSize().then(press), contentAlignment = Alignment.Center) {
        if (key == NumberEntry.DELETE) {
            DeleteIcon(Modifier.semantics { contentDescription = "Delete" })
        } else {
            LightText(text = key, variant = LightTextVariant.Heading)
        }
    }
}
