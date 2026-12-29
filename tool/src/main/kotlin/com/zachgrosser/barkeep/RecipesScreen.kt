package com.zachgrosser.barkeep

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import java.time.LocalDate
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
            BarStore.changed.collect {
                val bar = store.bar()
                val book = library.book(bar)
                _state.update { it.copy(bar = bar, sort = bar.recipeSort, book = book) }
            }
        }
    }

    fun sort(by: RecipeSort) {
        _state.update { it.copy(sort = by, seed = Random.nextInt()) }
        viewModelScope.launch { store.update { it.copy(recipeSort = by) } }
    }

    fun add(own: OwnRecipe) {
        viewModelScope.launch { store.update { it.copy(ownRecipes = it.ownRecipes + own) } }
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

    // Starts over when the list is in a different order.
    private var place by mutableStateOf(ScrollState(0))

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme(place) {
            RecipesContent(
                state = state,
                onRecipe = { recipe -> navigateTo({ RecipeScreen(it, recipe.key) }) },
                onShow = {
                    navigateTo({ RecipeListScreen(it, state.view, state.sort) }) { picked ->
                        when (picked) {
                            is Shown.Sort -> {
                                viewModel.sort(picked.sort)
                                place = ScrollState(0)
                            }
                            is Shown.View -> when (picked.view) {
                                state.view -> Unit
                                RecipeView.All -> goBack()
                                else -> navigateTo({ RecipesScreen(it, picked.view) })
                            }
                        }
                    }
                },
                onSearch = ::search,
                onAdd = ::add,
                onBack = { goBack() },
            )
        }
    }

    // Just a name to start with. The rest is on the next screen.
    private fun add() {
        editText(title = "What's it called?", text = "", singleLine = true, submitLabel = "NEXT") { result ->
            if (result is LightTextEditResult.Submitted && result.text.isNotBlank()) {
                val own = OwnRecipe(BarStore.newId(), result.text.trim(), added = LocalDate.now().toString())
                viewModel.add(own)
                viewModel.afterEdit { navigateTo({ EditRecipeScreen(it, own.key) }) }
            }
        }
    }

    private fun search() {
        editText(title = "Name or ingredient", text = viewModel.state.value.query, singleLine = true, submitLabel = "SEARCH") { result ->
            if (result is LightTextEditResult.Submitted && result.text.isNotBlank()) {
                val words = result.text.trim()
                place = if (query.isNotEmpty()) ScrollState(0) else place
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
    onAdd: () -> Unit,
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
                        LightBarButton.LightIcon(icon = LightIcons.ADD, onClick = onAdd, contentDescription = "Add your own recipe"),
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
                    // Just the lime, and not that it's cut into wedges.
                    capitalized(recipe.ingredients.joinToString(", ") { it.name.substringBefore(',') })
                },
                onClick = { onRecipe(recipe) },
                trailing = if (recipe.key in state.bar.bookmarks) {
                    { BookmarkIcon() }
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
