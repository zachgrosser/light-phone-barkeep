package com.zachgrosser.barkeep

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable

const val SOURCE_CODE_URL = "github.com/zachgrosser/light-phone-barkeep"

fun SealedLightContext.barStore() = BarStore(filesDir) { bottles -> CollectionFiles(fileShare).export(bottles) }

fun SealedLightContext.recipeLibrary() = RecipeLibrary { name -> readAsset(name).decodeToString() }

fun SealedLightContext.bottleNames() =
    listOf(BottleNames.PRODUCERS, BottleNames.BOTTLES, BottleNames.LABELS).map { readAsset(it).decodeToString() }
        .let { (producers, bottles, labels) -> BottleNames.parse(producers, bottles, labels) }

// The SDK's own text editor reports the result before it closes, and closing it would also
// close a screen opened from the result. Wait until it's gone.
fun LightViewModel<*>.afterEdit(block: () -> Unit) {
    viewModelScope.launch(Dispatchers.Main) { block() }
}

private val LocalPlace = staticCompositionLocalOf<ScrollState?> { null }

// The keyboard and anything else that opens on top takes a screen's content away, and how far it
// was scrolled with it. A screen that keeps its own [place] comes back where it was.
@Composable
fun BarTheme(place: ScrollState? = null, content: @Composable () -> Unit) {
    val colors by LightThemeController.colors.collectAsState()
    LightTheme(colors = colors) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LightThemeTokens.colors.background),
        ) {
            CompositionLocalProvider(LocalPlace provides place, content = content)
        }
    }
}

fun backButton(onClick: () -> Unit) = LightBarButton.LightIcon(
    icon = LightIcons.BACK,
    onClick = onClick,
    contentDescription = "Back",
)

// Top bar plus a scrolling column with the usual left margin.
@Composable
fun BarPage(
    title: String,
    onBack: (() -> Unit)?,
    rightButton: LightBarButton? = null,
    onTitleClick: (() -> Unit)? = null,
    bottomBar: @Composable (() -> Unit)? = null,
    // Turns of the dial on the side of the phone, which scroll the page.
    dial: Flow<Int>? = null,
    content: @Composable () -> Unit,
) {
    val unit = 1f.gridUnitsAsDp()
    val scroll = LocalPlace.current ?: rememberScrollState()
    if (dial != null) ScrollWithDial(scroll, dial)
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(
            leftButton = onBack?.let { backButton(it) },
            center = LightTopBarCenter.Text(title, onClick = onTitleClick),
            rightButton = rightButton,
        )
        LightScrollView(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = unit),
            scrollState = scroll,
        ) {
            content()
            Spacer(Modifier.height(unit * 2f))
        }
        bottomBar?.invoke()
    }
}

@Composable
fun MessageScreen(title: String, message: String, onBack: (() -> Unit)? = null) {
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(
            leftButton = onBack?.let { backButton(it) },
            center = LightTopBarCenter.Text(title),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 1f.gridUnitsAsDp()),
            contentAlignment = Alignment.Center,
        ) {
            LightText(text = message, variant = LightTextVariant.Copy, align = TextAlign.Center)
        }
    }
}

@Composable
fun ListRow(
    title: String,
    onClick: (() -> Unit)?,
    detail: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val unit = 1.2f.gridUnitsAsDp()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.lightClickable(onClick = onClick) else Modifier)
            .padding(top = unit * 0.5f, bottom = unit * 0.5f, end = unit),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            LightText(
                text = title,
                variant = LightTextVariant.Copy,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                // In em, because the SDK scales the text to the screen but not a line height we pass.
                lineHeight = 1.2.em,
            )
            detail?.takeIf { it.isNotEmpty() }?.let {
                LightText(text = it, variant = LightTextVariant.Detail, lighten = true, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(unit))
            Box(modifier = Modifier.height(unit * 2f), contentAlignment = Alignment.Center) { trailing() }
        }
    }
}

// The ingredient on the left and how much of it on the right, so the amounts line up.
@Composable
fun IngredientRow(name: String, amount: String, onClick: (() -> Unit)?) {
    val unit = 1.2f.gridUnitsAsDp()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.lightClickable(onClick = onClick) else Modifier)
            .padding(top = unit * 0.5f, bottom = unit * 0.5f, end = unit),
    ) {
        LightText(text = name, variant = LightTextVariant.Copy, lineHeight = 1.2.em, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(unit))
        LightText(text = amount, variant = LightTextVariant.Copy, lineHeight = 1.2.em)
    }
}

// A quiet label on the left and what it says on the right, which gets the room if it's long.
@Composable
fun FactRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    val unit = 1.2f.gridUnitsAsDp()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.lightClickable(onClick = onClick) else Modifier)
            .padding(top = unit * 0.35f, bottom = unit * 0.35f, end = unit),
    ) {
        LightText(text = label, variant = LightTextVariant.Copy, lighten = true, lineHeight = 1.2.em)
        Spacer(Modifier.width(unit))
        LightText(
            text = value,
            variant = LightTextVariant.Copy,
            align = TextAlign.End,
            lineHeight = 1.2.em,
            modifier = Modifier.weight(1f),
        )
    }
}

// One or two things to do, at the bottom of the screen.
@Composable
fun BottomActions(actions: List<Pair<String, () -> Unit>>) {
    val unit = 1f.gridUnitsAsDp()
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = unit * 0.5f)) {
        actions.forEach { (label, onClick) ->
            LightText(
                text = label,
                variant = LightTextVariant.Copy,
                align = TextAlign.Center,
                modifier = Modifier.weight(1f).lightClickable(onClick = onClick).padding(vertical = unit * 0.5f),
            )
        }
    }
}

// LightOS settings style: a small label over the value. Tapping edits it.
@Composable
fun Field(label: String, value: String, placeholder: String, onClick: (() -> Unit)?, underline: Boolean = false) {
    val unit = 1f.gridUnitsAsDp()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.lightClickable(onClick = onClick) else Modifier)
            .padding(top = unit * 0.5f, bottom = unit * 0.5f, end = unit),
    ) {
        LightText(text = label, variant = LightTextVariant.Detail, lighten = true)
        LightText(
            text = value.ifBlank { placeholder },
            variant = LightTextVariant.Copy,
            lighten = value.isBlank(),
            underline = underline,
        )
    }
}

fun capitalized(text: String): String = text.replaceFirstChar { it.uppercase() }

@Composable
fun ListHeading(text: String) {
    val unit = 1f.gridUnitsAsDp()
    LightText(
        text = text,
        variant = LightTextVariant.Detail,
        lighten = true,
        modifier = Modifier.padding(top = unit, bottom = unit * 0.25f),
    )
}

@Composable
fun Note(text: String) {
    LightText(
        text = text,
        variant = LightTextVariant.Paragraph,
        modifier = Modifier.padding(end = 1f.gridUnitsAsDp(), bottom = 0.5f.gridUnitsAsDp()),
    )
}

@Composable
fun StatusLine(text: String) {
    val unit = 1f.gridUnitsAsDp()
    LightText(
        text = text,
        variant = LightTextVariant.Detail,
        modifier = Modifier.padding(end = unit, bottom = unit * 0.5f),
    )
}

@Composable
fun ActionRow(text: String, onClick: () -> Unit) {
    LightText(
        text = text,
        variant = LightTextVariant.Copy,
        modifier = Modifier
            .fillMaxWidth()
            .lightClickable(onClick = onClick)
            .padding(vertical = 0.75f.gridUnitsAsDp()),
    )
}

@Composable
fun Summary(title: String, vararg lines: String, onClick: (() -> Unit)? = null) {
    val unit = 1f.gridUnitsAsDp()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.lightClickable(onClick = onClick) else Modifier)
            .padding(top = unit * 0.5f, bottom = unit * 0.5f, end = unit),
    ) {
        LightText(text = title, variant = LightTextVariant.Subheading)
        lines.filter { it.isNotEmpty() }.forEach { LightText(text = it, variant = LightTextVariant.Copy) }
    }
}

// Titles over groups of rows. Groups without a title just follow on.
@Composable
fun <T> Sections(sections: List<Section<T>>, row: @Composable (T) -> Unit) {
    sections.forEach { section ->
        section.title?.let { ListHeading(it) }
        section.items.forEach { row(it) }
    }
}
