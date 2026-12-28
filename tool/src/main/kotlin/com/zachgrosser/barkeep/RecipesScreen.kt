package com.zachgrosser.barkeep

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.textentry.LightTextEditResult
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RecipesState(
    val view: RecipeView,
    val query: String = "",
    val seed: Int = 0,
    val sort: RecipeSort = RecipeSort.Category,
    val bar: Bar = Bar(),
    val book: RecipeBook? = null,
) {
    val shown: List<Section<Recipe>>
        get() {
            val book = book ?: return emptyList()
            if (query.isNotEmpty()) return listOf(Section(null, book.search(query))).filter { it.items.isNotEmpty() }
            // On their own there's no need to set bookmarks apart.
            val bookmarks = if (view == RecipeView.Bookmarked) emptySet() else bar.bookmarks
            return sortRecipes(book.view(view, bar.bottles, bar.bookmarks), sort, bookmarks, bar.recipesViewed, seed)
        }
}

class RecipesViewModel(
    private val store: BarStore,
    private val library: RecipeLibrary,
    view: RecipeView,
    query: String,
) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow(RecipesState(view, query, Random.nextInt()))
    val state: StateFlow<RecipesState> = _state

    init {
        viewModelScope.launch {
            combine(BarStore.changed, RecipeLibrary.changed) { _, _ -> }.collect {
                val bar = store.bar()
                val book = library.book()
                _state.update { it.copy(bar = bar, sort = bar.recipeSort, book = book) }
            }
        }
        // Quietly: without a connection the recipes already here are fine.
        viewModelScope.launch { library.refreshIfDue(System.currentTimeMillis()) }
    }

    fun sort(by: RecipeSort) {
        _state.update { it.copy(sort = by, seed = Random.nextInt()) }
        viewModelScope.launch { store.update { it.copy(recipeSort = by) } }
    }

    fun search(query: String) = _state.update { it.copy(query = query) }
}

class RecipesScreen(
    sealedActivity: SealedLightActivity,
    private val view: RecipeView = RecipeView.All,
    private val query: String = "",
) : LightScreen<Unit, RecipesViewModel>(sealedActivity) {

    override val viewModelClass: Class<RecipesViewModel>
        get() = RecipesViewModel::class.java

    override fun createViewModel() = RecipesViewModel(lightContext.barStore(), lightContext.recipeLibrary(), view, query)

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme {
            RecipesContent(
                state = state,
                onRecipe = { recipe -> navigateTo({ RecipeScreen(it, recipe.key) }) },
                onShow = {
                    navigateTo({ RecipeListScreen(it, state.view, state.sort) }) { picked ->
                        when (picked) {
                            is Shown.Sort -> viewModel.sort(picked.sort)
                            is Shown.View -> when (picked.view) {
                                state.view -> Unit
                                RecipeView.All -> goBack()
                                else -> navigateTo({ RecipesScreen(it, picked.view) })
                            }
                        }
                    }
                },
                onSearch = ::search,
                onBack = { goBack() },
            )
        }
    }

    private fun search() {
        editText(title = "Name or ingredient", text = viewModel.state.value.query, singleLine = true, submitLabel = "SEARCH") { result ->
            if (result is LightTextEditResult.Submitted && result.text.isNotBlank()) {
                val words = result.text.trim()
                if (query.isNotEmpty()) viewModel.search(words) else viewModel.afterEdit { navigateTo({ RecipesScreen(it, query = words) }) }
            }
        }
    }
}

@Composable
internal fun RecipesContent(
    state: RecipesState,
    onRecipe: (Recipe) -> Unit,
    onShow: () -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
) {
    val searching = state.query.isNotEmpty()
    BarPage(
        title = if (searching) "“${state.query}”" else state.view.title,
        onBack = onBack,
        onTitleClick = if (searching) onSearch else onShow,
        rightButton = if (searching) {
            LightBarButton.LightIcon(icon = LightIcons.SEARCH, onClick = onSearch, contentDescription = "Change search")
        } else {
            null
        },
        bottomBar = if (searching) {
            null
        } else {
            {
                LightBottomBar(
                    items = listOf(
                        LightBarButton.LightIcon(icon = LightIcons.LIST, onClick = onShow, contentDescription = "Sort and choose what to show"),
                        LightBarButton.LightIcon(icon = LightIcons.SEARCH, onClick = onSearch, contentDescription = "Search recipes"),
                    ),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )
            }
        },
    ) {
        val book = state.book ?: return@BarPage
        val shown = state.shown
        if (shown.isEmpty()) {
            Note(if (searching) "No recipes match. Try a cocktail, an ingredient, or something broader like citrus or whiskey." else state.view.empty)
        }
        Sections(shown) { recipe ->
            ListRow(
                title = recipe.name,
                detail = if (state.view == RecipeView.OneShort) {
                    "Needs " + book.missing(recipe, state.bar.bottles).joinToString(", ") { it.name }
                } else {
                    recipe.ingredients.joinToString(", ") { it.name }
                },
                onClick = { onRecipe(recipe) },
                trailing = if (recipe.key in state.bar.bookmarks) {
                    { LightIcon(icon = LightIcons.STAR, contentDescription = "Bookmarked") }
                } else {
                    null
                },
            )
        }
    }
}

class RecipeListScreen(sealedActivity: SealedLightActivity, private val view: RecipeView, private val sort: RecipeSort) :
    SimpleLightScreen<Shown<RecipeView, RecipeSort>>(sealedActivity) {

    @Composable
    override fun Content() {
        BarTheme {
            BarPage(title = "Show", onBack = { goBack() }) {
                RecipeView.entries.forEach { v ->
                    ListRow(title = if (v == RecipeView.All) "Everything" else v.title, detail = v.detail + mark(v == view), onClick = { goBack(Shown.View(v)) })
                }
                ListHeading("Sort by")
                RecipeSort.entries.forEach { s ->
                    ListRow(title = s.title, detail = s.detail + mark(s == sort), onClick = { goBack(Shown.Sort(s)) })
                }
            }
        }
    }
}
