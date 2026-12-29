package com.zachgrosser.barkeep

import android.view.KeyEvent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.textentry.LightTextEditResult
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RecipeState(
    val recipe: Recipe? = null,
    val book: RecipeBook? = null,
    val bar: Bar = Bar(),
    // Picked at the bottom, for this recipe only. Settings has the usual one.
    val picked: Units? = null,
) {
    val units: Units get() = picked ?: bar.units
}

class RecipeViewModel(private val store: BarStore, private val library: RecipeLibrary, private val key: String) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow(RecipeState())
    val state: StateFlow<RecipeState> = _state

    init {
        viewModelScope.launch {
            store.update { it.copy(recipesViewed = it.recipesViewed + (key to System.currentTimeMillis())) }
        }
        viewModelScope.launch {
            BarStore.changed.collect {
                val bar = store.bar()
                val book = library.book(bar)
                _state.update { it.copy(recipe = book.recipes.firstOrNull { r -> r.key == key }, book = book, bar = bar) }
            }
        }
    }

    fun toggleBookmark() = edit { it.copy(bookmarks = if (key in it.bookmarks) it.bookmarks - key else it.bookmarks + key) }

    fun setUnits(units: Units) = _state.update { it.copy(picked = units) }

    fun setNotes(text: String) = edit {
        it.copy(recipeNotes = if (text.isBlank()) it.recipeNotes - key else it.recipeNotes + (key to text.trimEnd()))
    }

    private fun edit(change: (Bar) -> Bar) {
        viewModelScope.launch { store.update(change) }
    }
}

class RecipeScreen(sealedActivity: SealedLightActivity, private val key: String) : LightScreen<Unit, RecipeViewModel>(sealedActivity) {

    override val viewModelClass: Class<RecipeViewModel>
        get() = RecipeViewModel::class.java

    override fun createViewModel() = RecipeViewModel(lightContext.barStore(), lightContext.recipeLibrary(), key)

    // Wet hands: the dial on the side scrolls.
    private val dial = Dial()

    override fun onKeyDown(keyCode: Int, event: KeyEvent) = dial.turn(keyCode) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent) = dialTurn(keyCode) != 0 || super.onKeyUp(keyCode, event)

    private val place = ScrollState(0)

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme(place) {
            val recipe = state.recipe
            val book = state.book
            when {
                book == null -> MessageScreen(title = "", message = "", onBack = { goBack() })
                recipe == null -> MessageScreen(title = "Gone", message = "This recipe isn't in Barkeep any more.", onBack = { goBack() })
                else -> RecipeContent(
                    recipe = recipe,
                    book = book,
                    bar = state.bar,
                    units = state.units,
                    onIngredient = { bottles -> openBottles(bottles) },
                    onUnits = viewModel::setUnits,
                    onBookmark = viewModel::toggleBookmark,
                    onNotes = {
                        editText(title = "Your notes", text = state.bar.recipeNotes[recipe.key].orEmpty(), submitLabel = "SAVE") { result ->
                            if (result is LightTextEditResult.Submitted) viewModel.setNotes(result.text)
                        }
                    },
                    onBack = { goBack() },
                    onEdit = { navigateTo({ EditRecipeScreen(it, recipe.key) }) { removed -> if (removed) goBack() } },
                    dial = dial.turns,
                )
            }
        }
    }

    // Straight to the bottle when there's only one that fits.
    private fun openBottles(bottles: List<Bottle>) {
        if (bottles.size == 1) {
            navigateTo({ BottleScreen(it, bottles.first().id) })
        } else {
            navigateTo({ ChoiceScreen(it, "Your bottles", bottles.map { b -> Choice(b.id, b.name, stock(b)) }) }) { id ->
                navigateTo({ BottleScreen(it, id) })
            }
        }
    }
}

@Composable
internal fun RecipeContent(
    recipe: Recipe,
    book: RecipeBook,
    bar: Bar,
    units: Units,
    onIngredient: (List<Bottle>) -> Unit,
    onUnits: (Units) -> Unit,
    onBookmark: () -> Unit,
    onNotes: () -> Unit,
    onBack: () -> Unit,
    // Only for the owner's own.
    onEdit: () -> Unit = {},
    dial: Flow<Int>? = null,
) {
    val bookmarked = recipe.key in bar.bookmarks
    val fitsBar = recipe.name.length <= TITLE_LENGTH
    BarPage(
        title = if (fitsBar) recipe.name else recipe.section,
        onBack = onBack,
        rightButton = LightBarButton.Icon(
            painter = bookmarkPainter(filled = bookmarked),
            onClick = onBookmark,
            contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark",
        ),
        bottomBar = { UnitsBar(units, onUnits) },
        dial = dial,
    ) {
        if (!fitsBar) Summary(recipe.name)
        recipe.lines(units).forEach { (ingredient, line) ->
            val fits = book.bottlesFor(ingredient, bar.bottles.filter { it.inStock })
            val (name, amount) = columns(line)
            IngredientRow(capitalized(name), amount, onClick = if (fits.isEmpty()) null else ({ onIngredient(fits) }))
        }
        if (recipe.instructions.isNotEmpty()) {
            Steps(recipe.instructions)
        }
        listOf("Glass" to recipe.glass, "Ice" to recipe.ice, "Garnish" to recipe.garnish)
            .filter { it.second.isNotEmpty() }
            .forEach { (label, value) -> Field(label, value, "", onClick = null) }
        if (recipe.substitutions.isNotEmpty()) {
            ListHeading("Substitutions")
            Note(recipe.substitutions)
        }
        if (recipe.background.isNotEmpty()) {
            ListHeading("Background")
            Note(recipe.background)
        }
        Field("Your notes", bar.recipeNotes[recipe.key].orEmpty(), "More ice next time…", onClick = onNotes)
        if (recipe.source.isNotEmpty()) Field("From", recipe.source, "", onClick = null)
        if (recipe.own) ActionRow("Edit recipe", onEdit)
    }
}

// Set apart by space instead of a heading. Each line is a step, with a gap between them so it's
// clear where one ends when they wrap.
@Composable
private fun Steps(instructions: String) {
    val unit = 1f.gridUnitsAsDp()
    Column(
        modifier = Modifier.padding(top = unit * 1.9f, bottom = unit * 0.9f, end = unit),
        verticalArrangement = Arrangement.spacedBy(unit * 0.5f),
    ) {
        instructions.lines().filter { it.isNotBlank() }.forEach { step ->
            LightText(text = step.trim(), variant = LightTextVariant.Copy, lineHeight = 1.2.em)
        }
    }
}

@Composable
private fun UnitsBar(current: Units, onUnits: (Units) -> Unit) {
    val unit = 1f.gridUnitsAsDp()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = unit * 0.5f),
    ) {
        Units.entries.forEach { units ->
            LightText(
                text = units.symbol,
                variant = LightTextVariant.Copy,
                align = TextAlign.Center,
                underline = units == current,
                lighten = units != current,
                modifier = Modifier
                    .weight(1f)
                    .lightClickable { onUnits(units) }
                    .padding(vertical = unit * 0.5f)
                    .semantics {
                        contentDescription = units.name
                        selected = units == current
                    },
            )
        }
    }
}
