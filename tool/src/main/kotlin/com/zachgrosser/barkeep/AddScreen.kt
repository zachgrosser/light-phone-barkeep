package com.zachgrosser.barkeep

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightQrCodeScanner
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.textentry.LightTextEditResult
import com.thelightphone.sdk.ui.LightBarcodeFormats
import com.thelightphone.sdk.ui.LightThemeTokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class AddViewModel : LightViewModel<String>() {

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    fun say(text: String?) {
        _message.value = text
    }
}

// Every way of adding a bottle ends by going back with its id, all the way to the collection.
class AddScreen(sealedActivity: SealedLightActivity, private val wishlist: Boolean) : LightScreen<String, AddViewModel>(sealedActivity) {

    override val viewModelClass: Class<AddViewModel>
        get() = AddViewModel::class.java

    override fun createViewModel() = AddViewModel()

    @Composable
    override fun Content() {
        val message by viewModel.message.collectAsState()
        BarTheme {
            AddContent(wishlist, message, onScan = ::scan, onCode = ::typeCode, onName = ::typeName, onBack = { goBack() })
        }
    }

    private fun scan() {
        viewModel.say(null)
        navigateTo({ ScanScreen(it) }) { value ->
            val code = Barcode.normalize(value)
            if (code == null) viewModel.say("Couldn't read that barcode ($value). Try again, or type it.") else preview(name = "", code = code)
        }
    }

    private fun typeCode() {
        viewModel.say(null)
        navigateTo({ NumberScreen(it, NumberEntry.barcode(), "") }) { typed ->
            val code = Barcode.normalize(typed)
            when {
                typed.isEmpty() -> Unit
                code == null -> viewModel.say("“$typed” isn't a valid barcode. It's the 8, 12 or 13 digits under the bars.")
                else -> preview(name = "", code = code)
            }
        }
    }

    private fun typeName() {
        viewModel.say(null)
        editText(title = "Name on the bottle", text = "", singleLine = true, submitLabel = "NEXT") { result ->
            if (result is LightTextEditResult.Submitted && result.text.isNotBlank()) {
                viewModel.afterEdit { whichOne(lightContext.bottleNames(), result.text.trim()) { preview(name = it, code = "") } }
            }
        }
    }

    private fun preview(name: String, code: String) = navigateTo({ PreviewScreen(it, name, code, wishlist) }) { id -> goBack(id) }
}

// The bottles we know that look like what was typed, and then exactly what was typed.
private fun SimpleLightScreen<*>.whichOne(names: BottleNames, typed: String, then: (String) -> Unit) {
    val known = names.suggest(typed).map { c ->
        Choice(c.name, detail = listOf(c.kind, if (c.abv.isEmpty()) "" else "${c.abv}%").filter { it.isNotEmpty() }.joinToString(" · "))
    }
    val own = names.corrected(typed)
    if (known.isEmpty() || known.any { sortKey(it.value) == sortKey(own) }) {
        then(own)
    } else {
        navigateTo({ ChoiceScreen(it, "Which one?", known + Choice(own, "“$own”", "None of these")) }, then)
    }
}

@Composable
internal fun AddContent(wishlist: Boolean, message: String?, onScan: () -> Unit, onCode: () -> Unit, onName: () -> Unit, onBack: () -> Unit) {
    BarPage(title = if (wishlist) "Add to wishlist" else "Add a bottle", onBack = onBack) {
        message?.let { StatusLine(it) }
        ListRow(title = "Scan barcode", detail = "Usually on the back label", onClick = onScan)
        ListRow(title = "Type the name", detail = "No barcode? Type what's on the label", onClick = onName)
        ListRow(title = "Type the barcode", detail = "For a barcode that won't scan", onClick = onCode)
    }
}

class ScanScreen(sealedActivity: SealedLightActivity) : SimpleLightScreen<String>(sealedActivity) {

    @Composable
    override fun Content() {
        var scanned by remember { mutableStateOf<String?>(null) }
        BarTheme {
            LightQrCodeScanner(
                title = "Scan barcode",
                formats = listOf(LightBarcodeFormats.UPC_A, LightBarcodeFormats.EAN_13, LightBarcodeFormats.EAN_8),
                onScanned = {},
                onScannedBarcode = { scanned = it.value },
                onBack = { goBack() },
                modifier = Modifier.background(LightThemeTokens.colors.background),
            )
        }
        // The SDK asks us to navigate away outside of the scan callback.
        LaunchedEffect(scanned) {
            scanned?.let { goBack(it) }
        }
    }
}

sealed interface PreviewState {
    data object Loading : PreviewState
    data class Failed(val message: String) : PreviewState
    data class Ready(val candidate: Candidate, val existing: Bottle? = null) : PreviewState
}

class PreviewViewModel(
    private val store: BarStore,
    private val names: BottleNames,
    private val name: String,
    private val code: String,
) : LightViewModel<String>() {

    private val _state = MutableStateFlow<PreviewState>(PreviewState.Loading)
    val state: StateFlow<PreviewState> = _state

    init {
        load()
    }

    fun load() {
        _state.value = PreviewState.Loading
        viewModelScope.launch {
            val mine = if (code.isEmpty()) null else store.bar().bottles.firstOrNull { it.code == code }
            when {
                name.isNotEmpty() -> ready(names.read(name, code))
                // No need to look up something that's already here.
                mine != null -> ready(Candidate(mine.name, mine.category, mine.style, mine.producer, mine.country, mine.region, mine.abv, mine.volume, code, mine.details))
                else -> BarcodeLookup.find(code).fold(
                    onSuccess = { found ->
                        if (found == null) {
                            _state.value = PreviewState.Failed("Nobody we asked knows barcode $code. Type the name and Barkeep keeps the barcode.")
                        } else {
                            ready(names.read(names.corrected(tidyShopName(found.name)), code, found.volume, found.abv))
                        }
                    },
                    onFailure = { _state.value = PreviewState.Failed(BarcodeLookup.message(it)) },
                )
            }
        }
    }

    // Typed after a barcode found nothing, or to tidy up what a shop calls it.
    fun rename(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val read = names.read(text, code)
            val before = (_state.value as? PreviewState.Ready)?.candidate
            ready(read.orElse(before))
        }
    }

    fun setCategory(category: Category) {
        val ready = _state.value as? PreviewState.Ready ?: return
        // A style from another category wouldn't make sense.
        val same = ready.candidate.category == category
        val changed = if (same) ready.candidate else ready.candidate.copy(category = category, style = "", details = ready.candidate.details - TYPE)
        viewModelScope.launch { ready(changed) }
    }

    private suspend fun ready(candidate: Candidate) {
        _state.value = PreviewState.Ready(candidate, findSame(store.bar().bottles, candidate.name, candidate.category, candidate.code))
    }

    fun add(category: Category, owned: Boolean, done: (String) -> Unit) {
        val ready = _state.value as? PreviewState.Ready ?: return
        viewModelScope.launch { done(store.add(ready.candidate, category, owned).id) }
    }

    fun addToExisting(done: (String) -> Unit) {
        val existing = (_state.value as? PreviewState.Ready)?.existing ?: return
        viewModelScope.launch {
            store.edit(existing.id) { it.buy(System.currentTimeMillis()) }
            done(existing.id)
        }
    }
}

// What we know about a bottle before it's added.
class PreviewScreen(sealedActivity: SealedLightActivity, private val name: String, private val code: String, private val wishlist: Boolean) :
    LightScreen<String, PreviewViewModel>(sealedActivity) {

    override val viewModelClass: Class<PreviewViewModel>
        get() = PreviewViewModel::class.java

    override fun createViewModel() = PreviewViewModel(lightContext.barStore(), lightContext.bottleNames(), name, code)

    private val place = ScrollState(0)

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme(place) {
            when (val current = state) {
                PreviewState.Loading -> MessageScreen(title = "Looking up", message = if (name.isEmpty()) "Looking it up…" else "", onBack = { goBack() })
                is PreviewState.Failed -> FailedContent(current.message, onName = { rename("") }, onRetry = viewModel::load, onBack = { goBack() })
                is PreviewState.Ready -> PreviewContent(
                    state = current,
                    wishlistFirst = wishlist,
                    onName = { rename(current.candidate.name) },
                    onCategory = { pickCategory(null) },
                    onAdd = { owned -> add(current.candidate, owned) },
                    onAddToExisting = { viewModel.addToExisting { goBack(it) } },
                    onOpenExisting = { current.existing?.let { goBack(it.id) } },
                    onBack = { goBack() },
                )
            }
        }
    }

    private fun rename(text: String) {
        editText(title = "Name on the bottle", text = text, singleLine = true, submitLabel = "SAVE") { result ->
            if (result is LightTextEditResult.Submitted && result.text.isNotBlank()) {
                viewModel.afterEdit { whichOne(lightContext.bottleNames(), result.text.trim(), viewModel::rename) }
            }
        }
    }

    private fun add(candidate: Candidate, owned: Boolean) {
        val category = candidate.category
        if (category == null) pickCategory { viewModel.add(it, owned) { id -> goBack(id) } } else viewModel.add(category, owned) { id -> goBack(id) }
    }

    private fun pickCategory(then: ((Category) -> Unit)?) {
        navigateTo({ ChoiceScreen(it, "What is it?", Category.listed.map { c -> Choice(c.name, c.title) }) }) { picked ->
            val category = Category.valueOf(picked)
            if (then != null) then(category) else viewModel.setCategory(category)
        }
    }
}

@Composable
internal fun FailedContent(message: String, onName: () -> Unit, onRetry: () -> Unit, onBack: () -> Unit) {
    BarPage(title = "Not found", onBack = onBack) {
        Note(message)
        ActionRow("Type the name", onName)
        ActionRow("Try again", onRetry)
    }
}

@Composable
internal fun PreviewContent(
    state: PreviewState.Ready,
    wishlistFirst: Boolean,
    onName: () -> Unit,
    onCategory: () -> Unit,
    onAdd: (owned: Boolean) -> Unit,
    onAddToExisting: () -> Unit,
    onOpenExisting: () -> Unit,
    onBack: () -> Unit,
) {
    val found = state.candidate
    val existing = state.existing
    BarPage(title = "Add a bottle", onBack = onBack) {
        if (existing != null) Note("You already have this: ${stock(existing).replaceFirstChar { it.lowercase() }}.")
        Summary(found.name, onClick = onName)
        Field("Category", found.category?.title.orEmpty(), "Choose one", onClick = onCategory)
        listOf(
            "Style" to found.kind,
            (found.category?.maker ?: "Producer") to found.producer,
            "From" to listOf(found.region, found.country).filter { it.isNotEmpty() }.joinToString(", "),
            "ABV" to if (found.abv.isEmpty()) "" else "${found.abv}%",
            "Volume" to showVolume(found.volume),
        ).plus((found.details - TYPE).toList()).filter { it.second.isNotEmpty() }.forEach { (label, value) -> Field(label, value, "", onClick = null) }

        ListHeading("")
        if (existing != null) {
            ActionRow(if (existing.owned) "Add another unopened one" else "Got it: move to Collections", onAddToExisting)
            ActionRow("Open it", onOpenExisting)
            ActionRow("Add as a separate bottle") { onAdd(true) }
        } else {
            val actions = listOf("Add to Collections" to true, "Add to wishlist" to false)
            (if (wishlistFirst) actions.reversed() else actions).forEach { (text, owned) -> ActionRow(text) { onAdd(owned) } }
        }
    }
}
