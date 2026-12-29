package com.zachgrosser.barkeep

import androidx.compose.foundation.ScrollState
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The fields that are typed, on the keyboard, the number keys or with words to tap. The rest are
// picked from a list, or are details.
enum class BottleField(val label: String, val placeholder: String = "Not set", val singleLine: Boolean = true) {
    Name("Name"),
    Nose("Nose", "What you smell", singleLine = false),
    Palate("Palate", "What you taste", singleLine = false),
    Finish("Finish", "What stays", singleLine = false),
    Notes("Notes", "Gifts, prices, pairings…", singleLine = false),
    Abv("ABV"),
    Volume("Volume"),
    Bought("Year purchased"),
    Price("Price"),
    Code("Barcode");

    fun of(b: Bottle): String = when (this) {
        Name -> b.name
        Nose -> b.nose
        Palate -> b.palate
        Finish -> b.finish
        Notes -> b.notes
        Abv -> b.abv
        Volume -> b.volume
        Bought -> b.yearPurchased
        Price -> b.price
        Code -> b.code
    }

    fun set(b: Bottle, text: String): Bottle {
        val value = if (singleLine) text.trim() else text.trimEnd()
        return when (this) {
            Name -> if (value.isEmpty()) b else b.copy(name = value)
            Nose -> b.copy(nose = tidyNotes(value))
            Palate -> b.copy(palate = tidyNotes(value))
            Finish -> b.copy(finish = tidyNotes(value))
            Notes -> b.copy(notes = value)
            Abv -> b.copy(abv = if (value.isEmpty()) "" else parseAbv(value))
            Volume -> b.copy(volume = parseVolume(value))
            Bought -> b.copy(yearPurchased = Csv.year(value))
            Price -> b.copy(price = parsePrice(value))
            Code -> b.copy(code = Barcode.normalize(value) ?: value)
        }
    }
}

data class EditBottleState(
    val loaded: Boolean = false,
    val bottle: Bottle? = null,
    val bottles: List<Bottle> = emptyList(),
    val currency: String = "",
    // Deleting needs a second tap.
    val confirmRemove: Boolean = false,
)

class EditBottleViewModel(private val store: BarStore, private val id: String) : LightViewModel<Boolean>() {

    private val _state = MutableStateFlow(EditBottleState())
    val state: StateFlow<EditBottleState> = _state

    init {
        viewModelScope.launch {
            BarStore.changed.collect {
                val bar = store.bar()
                val bottles = bar.bottles
                _state.update { it.copy(loaded = true, bottle = bottles.firstOrNull { b -> b.id == id }, bottles = bottles, currency = bar.currency) }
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

// Everything about a bottle. Goes back with true when it was deleted.
class EditBottleScreen(sealedActivity: SealedLightActivity, private val id: String) : LightScreen<Boolean, EditBottleViewModel>(sealedActivity) {

    override val viewModelClass: Class<EditBottleViewModel>
        get() = EditBottleViewModel::class.java

    override fun createViewModel() = EditBottleViewModel(lightContext.barStore(), id)

    private val place = ScrollState(0)

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme(place) {
            val bottle = state.bottle
            if (bottle == null) {
                MessageScreen(title = "", message = "", onBack = { goBack() })
            } else {
                EditBottleContent(
                    state = state,
                    bottle = bottle,
                    onChange = viewModel::edit,
                    onEdit = { edit(bottle, it) },
                    onCategory = { pickCategory(bottle) },
                    onStyle = { pickStyle(bottle, state.bottles) },
                    // Everyone already in the collection, so a distiller only gets typed once.
                    onProducer = {
                        pick(bottle.category.maker, used(state.bottles.filter { it.category.maker == bottle.category.maker }) { it.producer }, bottle.producer) { b, value ->
                            b.copy(producer = value)
                        }
                    },
                    onRegion = {
                        pick("Region", used(state.bottles) { it.region }, bottle.region) { b, value -> b.copy(region = value) }
                    },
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
                    onRemove = { viewModel.remove { goBack(true) } },
                    onBack = { goBack() },
                )
            }
        }
    }

    private fun edit(bottle: Bottle, field: BottleField) {
        val save = { value: String -> viewModel.edit { field.set(it, value) } }
        val number = when (field) {
            BottleField.Abv -> NumberEntry.abv()
            BottleField.Volume -> NumberEntry.volume()
            BottleField.Bought -> NumberEntry.year(field.label)
            BottleField.Price -> NumberEntry.price(viewModel.state.value.currency)
            BottleField.Code -> NumberEntry.barcode().copy(submit = "Save")
            else -> null
        }
        if (number != null) {
            navigateTo({ NumberScreen(it, number, field.of(bottle)) }, save)
            return
        }
        if (field in TASTING) {
            navigateTo({ TastingScreen(it, field, bottle.category, field.of(bottle)) }, save)
            return
        }
        editText(title = field.label, text = field.of(bottle), singleLine = field.singleLine, submitLabel = "SAVE") { result ->
            if (result is LightTextEditResult.Submitted) save(result.text)
        }
    }

    // With nothing to pick from yet, straight to the keyboard.
    private fun pick(title: String, choices: List<String>, current: String, set: (Bottle, String) -> Bottle) {
        if ((choices - current).isEmpty()) {
            editText(title = title, text = current, singleLine = true, submitLabel = "SAVE") { result ->
                if (result is LightTextEditResult.Submitted) viewModel.edit { set(it, result.text.trim()) }
            }
            return
        }
        navigateTo({ ChoiceScreen(it, title, choices.map { c -> Choice(c) }, current, canType = true, canClear = true) }) { value ->
            viewModel.edit { set(it, value) }
        }
    }

    private fun pickCategory(bottle: Bottle) {
        navigateTo({ ChoiceScreen(it, "Category", Category.listed.map { c -> Choice(c.name, c.title) }, bottle.category.name) }) { name ->
            viewModel.edit { it.copy(category = Category.valueOf(name)) }
        }
    }

    // The usual styles, plus any others already used in this category.
    private fun pickStyle(bottle: Bottle, bottles: List<Bottle>) {
        val own = used(bottles.filter { it.category == bottle.category }) { it.style }
        pick("Style", (bottle.category.styles + own).distinctBy { it.lowercase() }, bottle.style) { b, value -> b.copy(style = b.category.styled(value)) }
    }

    private fun pickDetail(bottle: Bottle, label: String, choices: List<String>, canType: Boolean) {
        val current = bottle.details[label].orEmpty()
        navigateTo({ ChoiceScreen(it, label, choices.map { c -> Choice(c) }, current, canType, canClear = true) }) { value ->
            viewModel.setDetail(label, value)
        }
    }

    private fun pickRating(bottle: Bottle) {
        navigateTo({ RatingScreen(it, bottle.rating) }) { rating -> viewModel.edit { it.copy(rating = rating) } }
    }

    private fun editDetail(label: String, value: String) {
        val number = NumberEntry.detail(label)
        if (number != null) {
            val current = numberIn(value)?.toInt()?.toString().orEmpty()
            navigateTo({ NumberScreen(it, number, current) }) { typed ->
                viewModel.setDetail(label, if (label == AGE && typed.isNotEmpty()) BottleNames.years(typed) else typed)
            }
            return
        }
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

private val TASTING = setOf(BottleField.Nose, BottleField.Palate, BottleField.Finish)

private fun used(bottles: List<Bottle>, value: (Bottle) -> String): List<String> =
    bottles.map { value(it).trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

@Composable
internal fun EditBottleContent(
    state: EditBottleState,
    bottle: Bottle,
    onChange: ((Bottle) -> Bottle) -> Unit,
    onEdit: (BottleField) -> Unit,
    onCategory: () -> Unit,
    onStyle: () -> Unit,
    onProducer: () -> Unit,
    onRegion: () -> Unit,
    onCountry: () -> Unit,
    onPlace: () -> Unit,
    onRating: () -> Unit,
    onDetail: (String) -> Unit,
    onAddDetail: () -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
    now: Long = System.currentTimeMillis(),
) {
    @Composable
    fun Text(field: BottleField, value: String = field.of(bottle)) {
        Field(field.label, value, field.placeholder, onClick = { onEdit(field) })
    }

    BarPage(title = "Edit", onBack = onBack) {
        Text(BottleField.Name)
        if (bottle.owned) {
            Counter("Unopened", bottle.sealed) { n -> onChange { it.copy(sealed = n) } }
            Counter("Open", bottle.opened) { n ->
                onChange { it.copy(opened = n, openedAt = if (n == 0) 0 else if (n > it.opened) now else it.openedAt, level = if (n > it.opened) 100 else it.level) }
            }
        }

        ListHeading("Tasting")
        Field("Rating", if (bottle.rating > 0) "${bottle.rating} of $BEST" else "", "Not rated", onClick = onRating)
        listOf(BottleField.Nose, BottleField.Palate, BottleField.Finish, BottleField.Notes).forEach { Text(it) }

        ListHeading("Details")
        Field("Category", bottle.category.title, "", onClick = onCategory)
        Field("Style", bottle.style, "Not set", onClick = onStyle)
        Field(bottle.category.maker, bottle.producer, "Not set", onClick = onProducer)
        Field("Country", bottle.country, "Not set", onClick = onCountry)
        Field("Region", bottle.region, "Not set", onClick = onRegion)
        Text(BottleField.Abv, if (bottle.abv.isEmpty()) "" else bottle.abv + "%")
        (bottle.category.extras + SERVE_AS + bottle.details.keys).distinct().forEach { label ->
            Field(label, bottle.details[label].orEmpty(), "Not set", onClick = { onDetail(label) })
        }
        Text(BottleField.Volume, showVolume(bottle.volume))
        Text(BottleField.Bought)
        Text(BottleField.Price, showPrice(bottle.price, state.currency))
        Field("Where it's kept", bottle.place, "Not set", onClick = onPlace)
        Text(BottleField.Code)
        ActionRow("Add a detail", onAddDetail)

        ListHeading("")
        ActionRow(if (state.confirmRemove) "Tap again to delete it" else "Delete this bottle", onRemove)
    }
}

@Composable
private fun Counter(title: String, count: Int, onCount: (Int) -> Unit) {
    val unit = 1f.gridUnitsAsDp()
    ListRow(
        title = title,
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
