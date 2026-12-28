package com.zachgrosser.barkeep

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.textentry.LightTextEditResult
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The fields that open the keyboard. The rest are picked from a list, or are details.
enum class BottleField(val label: String, val placeholder: String = "Not set", val singleLine: Boolean = true) {
    Name("Name"),
    Nose("Nose", "What you smell", singleLine = false),
    Palate("Palate", "What you taste", singleLine = false),
    Finish("Finish", "What stays", singleLine = false),
    Notes("Notes", "Gifts, prices, pairings…", singleLine = false),
    Producer("Producer"),
    Region("Region"),
    Abv("ABV"),
    Size("Size"),
    Bought("Year purchased"),
    Price("Price"),
    Code("Barcode");

    fun of(b: Bottle): String = when (this) {
        Name -> b.name
        Nose -> b.nose
        Palate -> b.palate
        Finish -> b.finish
        Notes -> b.notes
        Producer -> b.producer
        Region -> b.region
        Abv -> b.abv
        Size -> b.size
        Bought -> b.yearPurchased
        Price -> b.price
        Code -> b.code
    }

    fun set(b: Bottle, text: String): Bottle {
        val value = if (singleLine) text.trim() else text.trimEnd()
        return when (this) {
            Name -> if (value.isEmpty()) b else b.copy(name = value)
            Nose -> b.copy(nose = value)
            Palate -> b.copy(palate = value)
            Finish -> b.copy(finish = value)
            Notes -> b.copy(notes = value)
            Producer -> b.copy(producer = value)
            Region -> b.copy(region = value)
            Abv -> b.copy(abv = parseAbv(value))
            Size -> b.copy(size = value)
            Bought -> b.copy(yearPurchased = Csv.year(value))
            Price -> b.copy(price = value)
            Code -> b.copy(code = Barcode.normalize(value) ?: value)
        }
    }
}

data class BottleState(
    val loaded: Boolean = false,
    val bottle: Bottle? = null,
    val bottles: List<Bottle> = emptyList(),
    val recipes: List<Recipe> = emptyList(),
    // Remove needs a second tap.
    val confirmRemove: Boolean = false,
)

class BottleViewModel(private val store: BarStore, private val library: RecipeLibrary, private val id: String) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow(BottleState())
    val state: StateFlow<BottleState> = _state

    init {
        viewModelScope.launch { store.edit(id) { it.copy(viewedAt = System.currentTimeMillis()) } }
        viewModelScope.launch {
            combine(BarStore.changed, RecipeLibrary.changed) { _, _ -> }.collect {
                val bottles = store.bar().bottles
                val bottle = bottles.firstOrNull { it.id == id }
                val recipes = bottle?.let { library.book().recipesWith(it) }.orEmpty()
                _state.update { it.copy(loaded = true, bottle = bottle, bottles = bottles, recipes = recipes) }
            }
        }
    }

    fun edit(change: (Bottle) -> Bottle) {
        _state.update { it.copy(confirmRemove = false) }
        viewModelScope.launch { store.edit(id, change) }
    }

    fun setDetail(label: String, value: String) = edit {
        it.copy(details = if (value.isBlank()) it.details - label else it.details + (label to value.trim()))
    }

    fun remove(done: () -> Unit) {
        if (!_state.value.confirmRemove) {
            _state.update { it.copy(confirmRemove = true) }
            return
        }
        viewModelScope.launch {
            store.remove(id)
            done()
        }
    }
}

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
                    state = state,
                    bottle = bottle,
                    onChange = viewModel::edit,
                    onEdit = { edit(bottle, it) },
                    onCategory = { pickCategory(bottle) },
                    onStyle = { pickStyle(bottle, state.bottles) },
                    onCountry = {
                        pick("Country", used(state.bottles) { it.country }, bottle.country) { b, value -> b.copy(country = value) }
                    },
                    onPlace = {
                        pick("Where it's kept", used(state.bottles) { it.place }, bottle.place) { b, value -> b.copy(place = value) }
                    },
                    onRating = { pickRating(bottle) },
                    onDetail = { label ->
                        when (label) {
                            TYPE -> pickDetail(bottle, label, WINE_TYPES, canType = true)
                            SERVE_AS -> pickDetail(bottle, label, SERVINGS, canType = false)
                            else -> editDetail(label, bottle.details[label].orEmpty())
                        }
                    },
                    onAddDetail = ::addDetail,
                    onRecipe = { recipe -> navigateTo({ RecipeScreen(it, recipe.key) }) },
                    onRemove = { viewModel.remove { goBack() } },
                    onBack = { goBack() },
                )
            }
        }
    }

    private fun edit(bottle: Bottle, field: BottleField) {
        val title = if (field == BottleField.Producer) bottle.category.maker else field.label
        editText(title = title, text = field.of(bottle), singleLine = field.singleLine, submitLabel = "SAVE") { result ->
            if (result is LightTextEditResult.Submitted) viewModel.edit { field.set(it, result.text) }
        }
    }

    private fun pick(title: String, choices: List<String>, current: String, set: (Bottle, String) -> Bottle) {
        navigateTo({ ChoiceScreen(it, title, choices.map { c -> Choice(c) }, current, canType = true, canClear = true) }) { value ->
            viewModel.edit { set(it, value) }
        }
    }

    private fun pickCategory(bottle: Bottle) {
        navigateTo({ ChoiceScreen(it, "Category", Category.entries.map { c -> Choice(c.name, c.title) }, bottle.category.name) }) { name ->
            viewModel.edit { it.copy(category = Category.valueOf(name)) }
        }
    }

    // The usual styles, plus any others already used in this category.
    private fun pickStyle(bottle: Bottle, bottles: List<Bottle>) {
        val own = used(bottles.filter { it.category == bottle.category }) { it.style }
        pick("Style", (bottle.category.styles + own).distinctBy { it.lowercase() }, bottle.style) { b, value -> b.copy(style = value) }
    }

    private fun pickDetail(bottle: Bottle, label: String, choices: List<String>, canType: Boolean) {
        val current = bottle.details[label].orEmpty()
        navigateTo({ ChoiceScreen(it, label, choices.map { c -> Choice(c) }, current, canType, canClear = true) }) { value ->
            viewModel.setDetail(label, value)
        }
    }

    private fun pickRating(bottle: Bottle) {
        val choices = (5 downTo 1).map { Choice(it.toString(), "$it of 5") }
        val current = bottle.rating.takeIf { it > 0 }?.toString().orEmpty()
        navigateTo({ ChoiceScreen(it, "Rating", choices, current, canClear = true) }) { value ->
            viewModel.edit { it.copy(rating = value.toIntOrNull() ?: 0) }
        }
    }

    private fun editDetail(label: String, value: String) {
        editText(title = label, text = value, singleLine = true, submitLabel = "SAVE") { result ->
            if (result is LightTextEditResult.Submitted) viewModel.setDetail(label, result.text)
        }
    }

    private fun addDetail() {
        editText(title = "What's it called?", text = "", singleLine = true, submitLabel = "NEXT") { result ->
            if (result is LightTextEditResult.Submitted && result.text.isNotBlank()) {
                val label = result.text.trim().replaceFirstChar { it.uppercase() }
                viewModel.afterEdit { editDetail(label, viewModel.state.value.bottle?.details?.get(label).orEmpty()) }
            }
        }
    }
}

private fun used(bottles: List<Bottle>, value: (Bottle) -> String): List<String> =
    bottles.map { value(it).trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

@Composable
internal fun BottleContent(
    state: BottleState,
    bottle: Bottle,
    onChange: ((Bottle) -> Bottle) -> Unit,
    onEdit: (BottleField) -> Unit,
    onCategory: () -> Unit,
    onStyle: () -> Unit,
    onCountry: () -> Unit,
    onPlace: () -> Unit,
    onRating: () -> Unit,
    onDetail: (String) -> Unit,
    onAddDetail: () -> Unit,
    onRecipe: (Recipe) -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
    now: Long = System.currentTimeMillis(),
) {
    @Composable
    fun Text(field: BottleField, label: String = field.label, suffix: String = "") {
        val value = field.of(bottle)
        Field(label, if (value.isEmpty()) "" else value + suffix, field.placeholder, onClick = { onEdit(field) })
    }

    BarPage(title = if (bottle.owned) bottle.category.title else "Wishlist", onBack = onBack) {
        Summary(bottle.name, bottle.kind, onClick = { onEdit(BottleField.Name) })
        when {
            !bottle.owned -> ActionRow("Got it: move to Collections") { onChange { it.buy(now) } }
            bottle.finished -> {
                Note("You've finished this one.")
                ActionRow("Bought another") { onChange { it.buy(now) } }
                ActionRow("Move to wishlist") { onChange { it.copy(owned = false) } }
            }
            else -> {
                Counter("Unopened", "", bottle.sealed) { n -> onChange { it.copy(sealed = n) } }
                Counter("Open", openFor(bottle.openedAt, now).removePrefix("open "), bottle.opened) { n ->
                    onChange { it.copy(opened = n, openedAt = if (n == 0) 0 else if (n > it.opened) now else it.openedAt) }
                }
                if (bottle.sealed > 0) ActionRow("Open one") { onChange { it.open(now) } }
                if (bottle.opened > 0) ActionRow("Finished one") { onChange { it.finish() } }
            }
        }

        ListHeading("Tasting")
        Field("Rating", if (bottle.rating > 0) "${bottle.rating} of 5" else "", "Not rated", onClick = onRating)
        listOf(BottleField.Nose, BottleField.Palate, BottleField.Finish, BottleField.Notes).forEach { Text(it) }

        ListHeading("Details")
        Field("Category", bottle.category.title, "", onClick = onCategory)
        Field("Style", bottle.style, "Not set", onClick = onStyle)
        Text(BottleField.Producer, label = bottle.category.maker)
        Field("Country", bottle.country, "Not set", onClick = onCountry)
        Text(BottleField.Region)
        Text(BottleField.Abv, suffix = "%")
        (bottle.category.extras + SERVE_AS + bottle.details.keys).distinct().forEach { label ->
            Field(label, bottle.details[label].orEmpty(), "Not set", onClick = { onDetail(label) })
        }
        Text(BottleField.Size)
        Text(BottleField.Bought)
        Text(BottleField.Price)
        Field("Where it's kept", bottle.place, "Not set", onClick = onPlace)
        Text(BottleField.Code)
        ActionRow("Add a detail", onAddDetail)

        ListHeading("Cocktails")
        if (state.recipes.isEmpty()) Note("None of the recipes use this yet.")
        state.recipes.forEach { recipe ->
            ListRow(title = recipe.name, detail = recipe.ingredients.joinToString(", ") { it.name }, onClick = { onRecipe(recipe) })
        }

        ListHeading("")
        ActionRow(if (state.confirmRemove) "Tap again to remove it" else "Remove from Barkeep", onRemove)
    }
}

@Composable
private fun Counter(title: String, detail: String, count: Int, onCount: (Int) -> Unit) {
    val unit = 1f.gridUnitsAsDp()
    ListRow(
        title = title,
        detail = detail,
        onClick = null,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val button = Modifier.padding(horizontal = unit, vertical = unit * 0.25f)
                LightText(
                    text = "–",
                    variant = LightTextVariant.Copy,
                    lighten = count == 0,
                    modifier = Modifier.lightClickable { if (count > 0) onCount(count - 1) }.then(button),
                )
                LightText(text = count.toString(), variant = LightTextVariant.Copy)
                LightText(text = "+", variant = LightTextVariant.Copy, modifier = Modifier.lightClickable { onCount(count + 1) }.then(button))
            }
        },
    )
}
