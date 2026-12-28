package com.zachgrosser.barkeep

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val DRINKS = listOf(1, 2, 4, 8)

data class RecipeState(
    val recipe: Recipe? = null,
    val book: RecipeBook? = null,
    val bar: Bar = Bar(),
    val drinks: Int = 1,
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
            combine(BarStore.changed, RecipeLibrary.changed) { _, _ -> }.collect {
                val bar = store.bar()
                val book = library.book()
                _state.update { it.copy(recipe = book.recipes.firstOrNull { r -> r.key == key }, book = book, bar = bar) }
            }
        }
    }

    fun toggleBookmark() = edit { it.copy(bookmarks = if (key in it.bookmarks) it.bookmarks - key else it.bookmarks + key) }

    fun setUnits(units: Units) = _state.update { it.copy(picked = units) }

    fun setNotes(text: String) = edit {
        it.copy(recipeNotes = if (text.isBlank()) it.recipeNotes - key else it.recipeNotes + (key to text.trimEnd()))
    }

    fun nextServing() = _state.update { it.copy(drinks = DRINKS[(DRINKS.indexOf(it.drinks) + 1) % DRINKS.size]) }

    private fun edit(change: (Bar) -> Bar) {
        viewModelScope.launch { store.update(change) }
    }
}

class RecipeScreen(sealedActivity: SealedLightActivity, private val key: String) : LightScreen<Unit, RecipeViewModel>(sealedActivity) {

    override val viewModelClass: Class<RecipeViewModel>
        get() = RecipeViewModel::class.java

    override fun createViewModel() = RecipeViewModel(lightContext.barStore(), lightContext.recipeLibrary(), key)

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme {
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
                    drinks = state.drinks,
                    onIngredient = { bottles -> openBottles(bottles) },
                    onServing = viewModel::nextServing,
                    onUnits = viewModel::setUnits,
                    onBookmark = viewModel::toggleBookmark,
                    onNotes = {
                        editText(title = "Your notes", text = state.bar.recipeNotes[recipe.key].orEmpty(), submitLabel = "SAVE") { result ->
                            if (result is LightTextEditResult.Submitted) viewModel.setNotes(result.text)
                        }
                    },
                    onBack = { goBack() },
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
    drinks: Int,
    onIngredient: (List<Bottle>) -> Unit,
    onServing: () -> Unit,
    onUnits: (Units) -> Unit,
    onBookmark: () -> Unit,
    onNotes: () -> Unit,
    onBack: () -> Unit,
) {
    val bookmarked = recipe.key in bar.bookmarks
    BarPage(
        title = recipe.category.title,
        onBack = onBack,
        rightButton = LightBarButton.Icon(
            painter = bookmarkPainter(filled = bookmarked),
            onClick = onBookmark,
            contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark",
        ),
        bottomBar = { UnitsBar(units, onUnits) },
    ) {
        Summary(recipe.name)
        recipe.lines(units, drinks).forEach { (ingredient, line) ->
            val fits = book.bottlesFor(ingredient, bar.bottles.filter { it.inStock })
            val (name, amount) = columns(line)
            IngredientRow(
                name = name,
                amount = amount,
                detail = when {
                    fits.isNotEmpty() -> fits.joinToString(", ") { it.name }
                    // Only worth saying once there's a collection to compare with.
                    bar.bottles.isNotEmpty() && book.needsBottle(ingredient) -> "Not in your collection"
                    else -> null
                },
                onClick = if (fits.isEmpty()) null else ({ onIngredient(fits) }),
            )
        }
        // A ratio is the same however many you make.
        if (units != Units.Parts) Field("Makes", if (drinks == 1) "1 drink" else "$drinks drinks", "", onClick = onServing)
        if (recipe.instructions.isNotEmpty()) {
            ListHeading("Method")
            Note(recipe.instructions)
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
        Field("Your notes", bar.recipeNotes[recipe.key].orEmpty(), "Less syrup next time…", onClick = onNotes)
        if (recipe.source.isNotEmpty()) Field("From", recipe.source, "", onClick = null)
    }
}

@Composable
private fun UnitsBar(current: Units, onUnits: (Units) -> Unit) {
    val unit = 1f.gridUnitsAsDp()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = unit * 2f, vertical = unit),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Units.entries.forEach { units ->
            LightText(
                text = units.name.uppercase(),
                variant = LightTextVariant.Detail,
                underline = units == current,
                lighten = units != current,
                modifier = Modifier
                    .lightClickable { onUnits(units) }
                    .padding(vertical = unit * 0.5f),
            )
        }
    }
}
