package com.zachgrosser.barkeep

import android.view.KeyEvent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.em
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class BottleState(val loaded: Boolean = false, val bottle: Bottle? = null, val recipes: List<Recipe> = emptyList(), val currency: String = "")

class BottleViewModel(private val store: BarStore, private val library: RecipeLibrary, private val id: String) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow(BottleState())
    val state: StateFlow<BottleState> = _state

    init {
        viewModelScope.launch { store.edit(id) { it.copy(viewedAt = System.currentTimeMillis()) } }
        viewModelScope.launch {
            BarStore.changed.collect {
                val bar = store.bar()
                val bottle = bar.bottles.firstOrNull { it.id == id }
                _state.value = BottleState(loaded = true, bottle, bottle?.let { library.book(bar).recipesWith(it) }.orEmpty(), bar.currency)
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

    // The dial on the side pours, once there's something to pour.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val turn = dialTurn(keyCode)
        if (turn == 0 || viewModel.state.value.bottle?.inStock != true) return super.onKeyDown(keyCode, event)
        viewModel.edit { it.pour(turn, System.currentTimeMillis()) }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent) =
        (dialTurn(keyCode) != 0 && viewModel.state.value.bottle?.inStock == true) || super.onKeyUp(keyCode, event)

    private val place = ScrollState(0)

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme(place) {
            val bottle = state.bottle
            when {
                !state.loaded -> MessageScreen(title = "", message = "", onBack = { goBack() })
                bottle == null -> MessageScreen(title = "Deleted", message = "This is no longer in your collection.", onBack = { goBack() })
                else -> BottleContent(
                    bottle = bottle,
                    recipes = state.recipes,
                    onChange = viewModel::edit,
                    currency = state.currency,
                    onRate = {
                        navigateTo({ RatingScreen(it, bottle.rating) }) { rating -> viewModel.edit { it.copy(rating = rating) } }
                    },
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
    currency: String = "",
    onRate: () -> Unit = {},
) {
    val fits = bottle.name.length <= TITLE_LENGTH
    BarPage(
        title = if (fits) bottle.name else bottle.category.title,
        onBack = onBack,
        rightButton = LightBarButton.LightIcon(icon = LightIcons.PENCIL, onClick = onEdit, contentDescription = "Edit"),
        bottomBar = actions(bottle, onChange, now).takeIf { it.isNotEmpty() }?.let { { BottomActions(it) } },
    ) {
        if (!fits) Summary(bottle.name)
        AtAGlance(bottle, now, onTurn = if (bottle.inStock) ({ steps -> onChange { it.pour(steps, now) } }) else null)
        // Asked once it's gone, and tapping changes the answer.
        if (bottle.finished || bottle.dontBuyAgain) {
            FactRow("Would buy again", if (bottle.dontBuyAgain) "No" else "Yes", onClick = { onChange { it.copy(dontBuyAgain = !it.dontBuyAgain) } })
        }
        facts(bottle, currency).forEach { (label, value) -> FactRow(label, value, onClick = if (label == RATING) onRate else null) }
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

// Finishing one is only offered once it's poured empty, so it stays out of the way until then.
private fun actions(bottle: Bottle, onChange: ((Bottle) -> Bottle) -> Unit, now: Long): List<Pair<String, () -> Unit>> = when {
    !bottle.owned -> listOf("Got it" to { onChange { it.buy(now) } })
    bottle.finished -> listOf(
        "Bought another" to { onChange { it.buy(now) } },
        "Wishlist" to { onChange { it.copy(owned = false) } },
    )
    bottle.opened == 0 -> listOf("Open one" to { onChange { it.open(now) } })
    bottle.level == 0 -> listOf("Finished it" to { onChange { it.finish() } })
    else -> emptyList()
}

@Composable
private fun AtAGlance(bottle: Bottle, now: Long, onTurn: ((Int) -> Unit)?) {
    val unit = 1f.gridUnitsAsDp()
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = unit * 0.5f, bottom = unit, end = unit),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(unit * 0.25f)) {
            LightText(text = bottle.kind.ifEmpty { bottle.category.title }, variant = LightTextVariant.Subheading, lineHeight = 1.2.em)
            stockLines(bottle, now).forEach { LightText(text = it, variant = LightTextVariant.Copy, lighten = true) }
        }
        Spacer(Modifier.width(unit))
        // On the same side as the dial.
        BottleDrawing(
            level = if (bottle.inStock) bottle.level else 0,
            corked = bottle.inStock && bottle.opened == 0,
            onTurn = onTurn,
        )
    }
}

// "Open 3 months" and "1 unopened", next to the drawing.
internal fun stockLines(bottle: Bottle, now: Long): List<String> {
    if (!bottle.inStock) return listOf(stock(bottle))
    val time = openFor(bottle.openedAt, now)
    return listOfNotNull(
        when {
            bottle.opened == 0 -> null
            bottle.opened > 1 -> "${bottle.opened} open"
            time.isEmpty() -> "Open"
            else -> capitalized(time)
        },
        when {
            bottle.sealed == 0 -> null
            bottle.opened == 0 && bottle.sealed == 1 -> "Unopened"
            else -> "${bottle.sealed} unopened"
        },
        if (bottle.opened > 0 && bottle.level == 0) "Empty" else null,
    )
}

private const val RATING = "Rating"

// Only what's been filled in, most useful first.
internal fun facts(bottle: Bottle, currency: String = ""): List<Pair<String, String>> {
    val extras = (bottle.category.extras + SERVE_AS + bottle.details.keys).distinct() - TYPE
    return (
        listOf(
            RATING to if (bottle.rating > 0) "${bottle.rating} of $BEST" else "",
            bottle.category.maker to bottle.producer,
            "From" to listOf(bottle.region, bottle.country).filter { it.isNotEmpty() }.joinToString(", "),
            "ABV" to if (bottle.abv.isEmpty()) "" else bottle.abv + "%",
        ) + extras.map { it to bottle.details[it].orEmpty() } + listOf(
            "Volume" to showVolume(bottle.volume),
            "Bought" to bottle.yearPurchased,
            "Price" to showPrice(bottle.price, currency),
            "Kept" to bottle.place,
        )
        ).filter { it.second.isNotEmpty() }
}
