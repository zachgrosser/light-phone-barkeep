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
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CollectionState(
    val view: BottleView,
    val loaded: Boolean = false,
    val bottles: List<Bottle> = emptyList(),
    val sort: BottleSort = BottleSort.Category,
    val query: String = "",
    val seed: Int = 0,
) {
    val shown: List<Section<Bottle>>
        get() = if (query.isNotEmpty()) {
            listOf(Section(null, searchBottles(query, bottles))).filter { it.items.isNotEmpty() }
        } else {
            // What you've run out of is the first thing to buy.
            val finishedToo = view == BottleView.All && sort == BottleSort.AlmostOut
            sortBottles(bottles.filter { view.includes(it) || (finishedToo && it.finished) }, sort, seed)
        }
}

class CollectionViewModel(private val store: BarStore, view: BottleView, query: String) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow(CollectionState(view, query = query, seed = Random.nextInt()))
    val state: StateFlow<CollectionState> = _state

    init {
        viewModelScope.launch {
            BarStore.changed.collect { _ ->
                val bar = store.bar()
                _state.update { it.copy(loaded = true, bottles = bar.bottles, sort = bar.bottleSort) }
            }
        }
    }

    fun sort(by: BottleSort) {
        _state.update { it.copy(sort = by, seed = Random.nextInt()) }
        viewModelScope.launch { store.update { it.copy(bottleSort = by) } }
    }

    fun search(query: String) = _state.update { it.copy(query = query) }
}

// Everything in stock, or one part of it. Wishlist and Finished open on top, so Back returns
// here. With a [query] it's a search through all of them.
class CollectionScreen(
    sealedActivity: SealedLightActivity,
    private val view: BottleView = BottleView.All,
    private val query: String = "",
) : LightScreen<Unit, CollectionViewModel>(sealedActivity) {

    override val viewModelClass: Class<CollectionViewModel>
        get() = CollectionViewModel::class.java

    override fun createViewModel() = CollectionViewModel(lightContext.barStore(), view, query)

    // Starts over when the list is in a different order.
    private var place by mutableStateOf(ScrollState(0))

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme(place) {
            CollectionContent(
                state = state,
                onBottle = ::openBottle,
                onView = { view -> navigateTo({ CollectionScreen(it, view) }) },
                onShow = {
                    navigateTo({ BottleListScreen(it, state.view, state.sort) }) { picked ->
                        when (picked) {
                            is Shown.Sort -> {
                                viewModel.sort(picked.sort)
                                place = ScrollState(0)
                            }
                            is Shown.View -> when (picked.view) {
                                state.view -> Unit
                                BottleView.All -> goBack()
                                else -> navigateTo({ CollectionScreen(it, picked.view) })
                            }
                        }
                    }
                },
                onSearch = ::search,
                onAdd = {
                    navigateTo({ AddScreen(it, wishlist = state.view == BottleView.Wishlist) }) { id -> openBottle(id) }
                },
                onBack = { goBack() },
            )
        }
    }

    private fun openBottle(id: String) = navigateTo({ BottleScreen(it, id) })

    private fun search() {
        editText(title = "Search your collection", text = viewModel.state.value.query, singleLine = true, submitLabel = "SEARCH") { result ->
            if (result is LightTextEditResult.Submitted && result.text.isNotBlank()) {
                val words = result.text.trim()
                place = if (query.isNotEmpty()) ScrollState(0) else place
                if (query.isNotEmpty()) viewModel.search(words) else viewModel.afterEdit { navigateTo({ CollectionScreen(it, query = words) }) }
            }
        }
    }
}

@Composable
internal fun CollectionContent(
    state: CollectionState,
    onBottle: (String) -> Unit,
    onView: (BottleView) -> Unit,
    onShow: () -> Unit,
    onSearch: () -> Unit,
    onAdd: () -> Unit,
    onBack: () -> Unit,
    now: Long = System.currentTimeMillis(),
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
                        LightBarButton.LightIcon(icon = LightIcons.SEARCH, onClick = onSearch, contentDescription = "Search your collection"),
                        LightBarButton.LightIcon(icon = LightIcons.ADD, onClick = onAdd, contentDescription = "Add a bottle"),
                    ),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )
            }
        },
    ) {
        if (!state.loaded) return@BarPage
        val shown = state.shown
        if (shown.isEmpty()) {
            Note(if (searching) "Nothing matches. Search looks at names, styles, producers, places and notes, wishlist and finished bottles too." else state.view.empty)
        }
        Sections(shown) { bottle ->
            ListRow(title = bottle.name, detail = bottleDetail(bottle, state, now), onClick = { onBottle(bottle.id) })
        }
        if (state.view == BottleView.All && !searching) {
            ListHeading("")
            listOf(BottleView.Wishlist, BottleView.Finished).forEach { view ->
                ListRow(title = view.title, detail = bottles(state.bottles.count(view::includes)), onClick = { onView(view) })
            }
        }
    }
}

// The style, then whatever the list is sorted by.
private fun bottleDetail(bottle: Bottle, state: CollectionState, now: Long): String {
    val style = bottle.kind.ifEmpty { bottle.producer }
    val stock = when {
        state.query.isNotEmpty() && !bottle.inStock -> stock(bottle)
        state.view == BottleView.Wishlist || state.view == BottleView.Finished -> ""
        bottle.sealed + bottle.opened > 1 -> stock(bottle)
        else -> ""
    }
    val sorted = when (state.sort) {
        BottleSort.Opened, BottleSort.OpenLongest -> openFor(bottle.openedAt, now)
        BottleSort.AlmostOut -> when {
            bottle.owned && bottle.opened > 0 -> left(bottle)
            state.view == BottleView.All && replaced(bottle, state.bottles) -> "Finished"
            else -> ""
        }
        BottleSort.Rating -> if (bottle.rating > 0) "${bottle.rating} of 10" else ""
        BottleSort.Age -> bottle.details[AGE].orEmpty()
        BottleSort.Abv -> if (bottle.abv.isEmpty()) "" else "${bottle.abv}%"
        else -> ""
    }
    // In Almost out it's the heading already.
    val tag = if (bottle.dontBuyAgain && (state.sort != BottleSort.AlmostOut || state.view != BottleView.All || state.query.isNotEmpty())) DONT_BUY else ""
    return listOf(style, sorted, stock, tag).filter { it.isNotEmpty() }.joinToString(" · ")
}

private fun left(bottle: Bottle) = when (bottle.level) {
    0 -> "Empty"
    100 -> "Full"
    else -> "${bottle.level}% left"
}

class BottleListScreen(sealedActivity: SealedLightActivity, private val view: BottleView, private val sort: BottleSort) :
    SimpleLightScreen<Shown<BottleView, BottleSort>>(sealedActivity) {

    @Composable
    override fun Content() {
        BarTheme {
            BarPage(title = "Show", onBack = { goBack() }) {
                BottleView.entries.forEach { v ->
                    ListRow(title = if (v == BottleView.All) "Everything" else v.title, detail = v.detail + mark(v == view), onClick = { goBack(Shown.View(v)) })
                }
                ListHeading("Sort by")
                BottleSort.entries.forEach { s ->
                    ListRow(title = s.title, detail = s.detail + mark(s == sort), onClick = { goBack(Shown.Sort(s)) })
                }
            }
        }
    }
}

fun mark(current: Boolean) = if (current) " · now" else ""
