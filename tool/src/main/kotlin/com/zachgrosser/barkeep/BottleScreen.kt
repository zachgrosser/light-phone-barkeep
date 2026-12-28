package com.zachgrosser.barkeep

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class BottleState(val loaded: Boolean = false, val bottle: Bottle? = null, val recipes: List<Recipe> = emptyList())

class BottleViewModel(private val store: BarStore, private val library: RecipeLibrary, private val id: String) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow(BottleState())
    val state: StateFlow<BottleState> = _state

    init {
        viewModelScope.launch { store.edit(id) { it.copy(viewedAt = System.currentTimeMillis()) } }
        viewModelScope.launch {
            combine(BarStore.changed, RecipeLibrary.changed) { _, _ -> }.collect {
                val bottle = store.bar().bottles.firstOrNull { it.id == id }
                _state.value = BottleState(loaded = true, bottle, bottle?.let { library.book().recipesWith(it) }.orEmpty())
            }
        }
    }

    fun edit(change: (Bottle) -> Bottle) {
        viewModelScope.launch { store.edit(id, change) }
    }
}

// What there is to say about a bottle. The pencil opens the screen where it's filled in.
class BottleScreen(sealedActivity: SealedLightActivity, private val id: String) : LightScreen<Unit, BottleViewModel>(sealedActivity) {

    override val viewModelClass: Class<BottleViewModel>
        get() = BottleViewModel::class.java

    override fun createViewModel() = BottleViewModel(lightContext.barStore(), lightContext.recipeLibrary(), id)

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme {
            val bottle = state.bottle
            when {
                !state.loaded -> MessageScreen(title = "", message = "", onBack = { goBack() })
                bottle == null -> MessageScreen(title = "Removed", message = "This is no longer in your collection.", onBack = { goBack() })
                else -> BottleContent(
                    bottle = bottle,
                    recipes = state.recipes,
                    onChange = viewModel::edit,
                    onEdit = { navigateTo({ EditBottleScreen(it, id) }) { removed -> if (removed) goBack() } },
                    onRecipe = { recipe -> navigateTo({ RecipeScreen(it, recipe.key) }) },
                    onBack = { goBack() },
                )
            }
        }
    }
}

// Longer names don't fit in the top bar.
private const val TITLE_LENGTH = 24

@Composable
internal fun BottleContent(
    bottle: Bottle,
    recipes: List<Recipe>,
    onChange: ((Bottle) -> Bottle) -> Unit,
    onEdit: () -> Unit,
    onRecipe: (Recipe) -> Unit,
    onBack: () -> Unit,
    now: Long = System.currentTimeMillis(),
) {
    val fits = bottle.name.length <= TITLE_LENGTH
    BarPage(
        title = if (fits) bottle.name else bottle.category.title,
        onBack = onBack,
        rightButton = LightBarButton.LightIcon(icon = LightIcons.PENCIL, onClick = onEdit, contentDescription = "Edit"),
        bottomBar = {
            BottomActions(
                when {
                    !bottle.owned -> listOf("Got it" to { onChange { it.buy(now) } })
                    bottle.finished -> listOf(
                        "Bought another" to { onChange { it.buy(now) } },
                        "Wishlist" to { onChange { it.copy(owned = false) } },
                    )
                    else -> listOfNotNull(
                        if (bottle.sealed > 0) "Open one" to { onChange { it.open(now) } } else null,
                        if (bottle.opened > 0) "Finish one" to { onChange { it.finish() } } else null,
                    )
                },
            )
        },
    ) {
        if (!fits) Summary(bottle.name)
        facts(bottle, now).forEach { (label, value) -> FactRow(label, value) }
        listOf("Nose" to bottle.nose, "Palate" to bottle.palate, "Finish" to bottle.finish, "Notes" to bottle.notes)
            .filter { it.second.isNotBlank() }
            .forEach { (label, text) ->
                ListHeading(label)
                Note(text)
            }
        if (recipes.isNotEmpty()) {
            ListHeading("Cocktails")
            recipes.forEach { ListRow(title = it.name, onClick = { onRecipe(it) }) }
        }
    }
}

// Only what's been filled in, most useful first.
internal fun facts(bottle: Bottle, now: Long): List<Pair<String, String>> {
    val time = openFor(bottle.openedAt, now).removePrefix("open ").removePrefix("opened ")
    val stock = when {
        !bottle.owned -> listOf("On your wishlist" to " ")
        bottle.finished -> listOf("Finished" to " ")
        else -> listOf(
            "Unopened" to if (bottle.sealed > 0) bottle.sealed.toString() else "",
            // "3 months", or "2, 3 months" when there's more than one.
            "Open" to when {
                bottle.opened == 0 -> ""
                time.isEmpty() -> bottle.opened.toString()
                bottle.opened == 1 -> time
                else -> "${bottle.opened}, $time"
            },
        )
    }
    val extras = (bottle.category.extras + SERVE_AS + bottle.details.keys).distinct() - TYPE
    val about = listOf(
        (if (bottle.kind.isEmpty()) "Category" else "Style") to bottle.kind.ifEmpty { bottle.category.title },
        bottle.category.maker to bottle.producer,
        "From" to listOf(bottle.region, bottle.country).filter { it.isNotEmpty() }.joinToString(", "),
        "ABV" to if (bottle.abv.isEmpty()) "" else bottle.abv + "%",
    ) + extras.map { it to bottle.details[it].orEmpty() } + listOf(
        "Size" to bottle.size,
        "Bought" to bottle.yearPurchased,
        "Price" to bottle.price,
        "Kept" to bottle.place,
        "Rating" to if (bottle.rating > 0) "${bottle.rating} of 5" else "",
    )
    return (stock + about).filter { it.second.isNotEmpty() }
}
