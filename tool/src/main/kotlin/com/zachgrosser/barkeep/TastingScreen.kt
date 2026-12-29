package com.zachgrosser.barkeep

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.textentry.LightTextEditResult
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.designVerticalPxToSp
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable

// A nose, palate or finish, with words to tap under it. Typing opens Light's keyboard with what's
// there so far. Goes back with the text.
class TastingScreen(
    sealedActivity: SealedLightActivity,
    private val field: BottleField,
    private val category: Category,
    current: String,
) : SimpleLightScreen<String>(sealedActivity) {

    private var text by mutableStateOf(current)
    private var cursor by mutableIntStateOf(current.length)

    @Composable
    override fun Content() {
        BarTheme {
            TastingContent(
                title = field.label,
                text = text,
                cursor = cursor,
                placeholder = field.placeholder,
                words = Flavors.words(field, category),
                onCursor = { cursor = it },
                onWord = { word ->
                    val (added, at) = Flavors.insert(text, cursor, word)
                    text = added
                    cursor = at
                },
                onType = ::type,
                onSave = { goBack(tidyNotes(text)) },
                onBack = { goBack() },
            )
        }
    }

    private fun type() {
        editText(title = field.label, text = text, submitLabel = "DONE") { result ->
            if (result is LightTextEditResult.Submitted) {
                text = result.text
                cursor = result.text.length
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TastingContent(
    title: String,
    text: String,
    cursor: Int,
    placeholder: String,
    words: List<String>,
    onCursor: (Int) -> Unit,
    onWord: (String) -> Unit,
    onType: () -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    val unit = 1f.gridUnitsAsDp()
    BarPage(title = title, onBack = onBack, bottomBar = { BottomActions(listOf("Type" to onType, "Save" to onSave)) }) {
        Box(modifier = Modifier.fillMaxWidth().padding(top = unit * 0.5f, end = unit)) {
            if (text.isEmpty()) {
                LightText(
                    text = placeholder,
                    variant = LightTextVariant.Copy,
                    lighten = true,
                    modifier = Modifier.fillMaxWidth().lightClickable(onClick = onType),
                )
            } else {
                TextWithCursor(text, cursor, onCursor)
            }
        }
        Spacer(Modifier.padding(top = unit * 0.5f, end = unit).fillMaxWidth().height(1.dp).background(LightThemeTokens.colors.content))
        FlowRow(
            modifier = Modifier.padding(top = unit * 0.5f, end = unit),
            horizontalArrangement = Arrangement.spacedBy(unit * 1.25f),
        ) {
            words.forEach { word ->
                LightText(
                    text = word,
                    variant = LightTextVariant.Copy,
                    lighten = true,
                    modifier = Modifier.lightClickable { onWord(word) }.padding(vertical = unit * 0.45f),
                )
            }
        }
    }
}

// Tapping the text moves the cursor there.
@Composable
private fun TextWithCursor(text: String, cursor: Int, onCursor: (Int) -> Unit) {
    val colors = LightThemeTokens.colors
    val copy = LightThemeTokens.typography.copy
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val moved by rememberUpdatedState(onCursor)
    BasicText(
        text = text,
        // The same as a LightText, which doesn't say where its letters are.
        style = copy.copy(color = colors.content, fontSize = copy.fontSize.value.designVerticalPxToSp(), lineHeight = 1.2.em),
        onTextLayout = { layout = it },
        modifier = Modifier.fillMaxWidth().pointerInput(Unit) {
            detectTapGestures { tap -> layout?.let { moved(it.getOffsetForPosition(tap)) } }
        },
    )
    layout?.takeIf { cursor <= it.layoutInput.text.length }?.let {
        val rect = it.getCursorRect(cursor)
        Box(
            Modifier
                .offset { IntOffset(rect.left.toInt(), rect.top.toInt()) }
                .width(2.dp)
                .height(with(LocalDensity.current) { rect.height.toDp() })
                .background(colors.content),
        )
    }
}
