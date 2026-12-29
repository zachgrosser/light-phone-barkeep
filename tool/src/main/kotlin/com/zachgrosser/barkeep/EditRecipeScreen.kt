package com.zachgrosser.barkeep

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.textentry.LightTextEditResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditRecipeState(
    val own: OwnRecipe? = null,
    val recipe: Recipe? = null,
    val headings: List<String> = emptyList(),
    // Deleting needs a second tap.
    val confirmRemove: Boolean = false,
)

class EditRecipeViewModel(private val store: BarStore, private val library: RecipeLibrary, private val key: String) :
    LightViewModel<Boolean>() {

    private val _state = MutableStateFlow(EditRecipeState())
    val state: StateFlow<EditRecipeState> = _state

    init {
        viewModelScope.launch {
            BarStore.changed.collect {
                val bar = store.bar()
                val book = library.book(bar)
                _state.update {
                    it.copy(
                        own = bar.ownRecipes.firstOrNull { r -> r.key == key },
                        recipe = book.recipes.firstOrNull { r -> r.key == key },
                        headings = (Category.entries.map { c -> c.title } + book.recipes.map { r -> r.section }).distinct().sortedWith(Category.order),
                    )
                }
            }
        }
    }

    fun edit(change: (OwnRecipe) -> OwnRecipe) {
        _state.update { it.copy(confirmRemove = false) }
        viewModelScope.launch { store.editRecipe(key, change) }
    }

    fun remove(done: () -> Unit) {
        if (!_state.value.confirmRemove) {
            _state.update { it.copy(confirmRemove = true) }
            return
        }
        viewModelScope.launch {
            store.removeRecipe(key)
            done()
        }
    }
}

// A recipe of the owner's own. Goes back with true when it was deleted.
class EditRecipeScreen(sealedActivity: SealedLightActivity, private val key: String) : LightScreen<Boolean, EditRecipeViewModel>(sealedActivity) {

    override val viewModelClass: Class<EditRecipeViewModel>
        get() = EditRecipeViewModel::class.java

    override fun createViewModel() = EditRecipeViewModel(lightContext.barStore(), lightContext.recipeLibrary(), key)

    private val place = ScrollState(0)

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme(place) {
            val own = state.own
            if (own == null) {
                MessageScreen(title = "", message = "", onBack = { goBack() })
            } else {
                EditRecipeContent(
                    state = state,
                    own = own,
                    onName = {
                        edit("Name", own.name, singleLine = true) { r, text -> if (text.isBlank()) r else r.copy(name = text.trim()) }
                    },
                    onIngredients = { edit("Ingredients, one per line", own.ingredients) { r, text -> r.copy(ingredients = text.trim()) } },
                    onInstructions = { edit("Instructions, a step per line", own.instructions) { r, text -> r.copy(instructions = text.trim()) } },
                    onHeading = {
                        val current = state.recipe?.section.orEmpty()
                        navigateTo({ ChoiceScreen(it, "Category", state.headings.map { h -> Choice(h) }, current) }) { picked ->
                            viewModel.edit { it.copy(heading = picked) }
                        }
                    },
                    onRemove = { viewModel.remove { goBack(true) } },
                    onBack = { goBack() },
                )
            }
        }
    }

    private fun edit(title: String, text: String, singleLine: Boolean = false, set: (OwnRecipe, String) -> OwnRecipe) {
        editText(title = title, text = text, singleLine = singleLine, submitLabel = "SAVE") { result ->
            if (result is LightTextEditResult.Submitted) viewModel.edit { set(it, result.text) }
        }
    }
}

@Composable
internal fun EditRecipeContent(
    state: EditRecipeState,
    own: OwnRecipe,
    onName: () -> Unit,
    onIngredients: () -> Unit,
    onInstructions: () -> Unit,
    onHeading: () -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
) {
    BarPage(title = "Your recipe", onBack = onBack) {
        Field("Name", own.name, "", onClick = onName)
        Field("Ingredients", own.ingredients, "60 ml gin\n30 ml lime juice…", onClick = onIngredients)
        Field("Instructions", own.instructions, "Shake with ice…", onClick = onInstructions)
        Field("Category", state.recipe?.section.orEmpty(), "", onClick = onHeading)
        ListHeading("")
        ActionRow(if (state.confirmRemove) "Tap again to delete it" else "Delete this recipe", onRemove)
    }
}
