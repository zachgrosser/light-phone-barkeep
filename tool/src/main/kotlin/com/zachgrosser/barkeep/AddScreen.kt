package com.zachgrosser.barkeep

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
        editText(title = "Barcode", text = "", singleLine = true, autoCapitalize = false, submitLabel = "LOOK UP") { result ->
            if (result !is LightTextEditResult.Submitted || result.text.isBlank()) return@editText
            val code = Barcode.normalize(result.text)
            if (code == null) {
                viewModel.say("“${result.text.trim()}” isn't a valid barcode. It's the 8, 12 or 13 digits under the bars.")
            } else {
                viewModel.afterEdit { preview(name = "", code = code) }
            }
        }
    }

    private fun typeName() {
        viewModel.say(null)
        editText(title = "Name on the bottle", text = "", singleLine = true, submitLabel = "NEXT") { result ->
            if (result is LightTextEditResult.Submitted && result.text.isNotBlank()) {
                viewModel.afterEdit { preview(name = result.text.trim(), code = "") }
            }
        }
    }

    private fun preview(name: String, code: String) = navigateTo({ PreviewScreen(it, name, code, wishlist) }) { id -> goBack(id) }
}

@Composable
internal fun AddContent(wishlist: Boolean, message: String?, onScan: () -> Unit, onCode: () -> Unit, onName: () -> Unit, onBack: () -> Unit) {
    BarPage(title = if (wishlist) "Add to wishlist" else "Add a bottle", onBack = onBack) {
        message?.let { StatusLine(it) }
        ListRow(title = "Scan barcode", detail = "Usually on the back label", onClick = onScan)
        ListRow(title = "Type the name", detail = "Like Lagavulin 16 Year", onClick = onName)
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
                mine != null -> ready(Candidate(mine.name, mine.category, mine.style, mine.producer, mine.country, mine.region, mine.abv, mine.size, type = mine.details[TYPE].orEmpty(), code = code))
                else -> BarcodeLookup.find(code).fold(
                    onSuccess = { found ->
                        if (found == null) {
                            _state.value = PreviewState.Failed("Nobody we asked knows barcode $code. Type the name and Barkeep keeps the barcode.")
                        } else {
                            ready(names.read(found.name, code, found.size))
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
            ready(
                read.copy(
                    category = read.category ?: before?.category,
                    style = read.style.ifEmpty { before?.style.orEmpty() },
                    producer = read.producer.ifEmpty { before?.producer.orEmpty() },
                    country = read.country.ifEmpty { before?.country.orEmpty() },
                    region = read.region.ifEmpty { before?.region.orEmpty() },
                    abv = read.abv.ifEmpty { before?.abv.orEmpty() },
                    size = read.size.ifEmpty { before?.size.orEmpty() },
                    type = read.type.ifEmpty { before?.type.orEmpty() },
                    age = read.age.ifEmpty { before?.age.orEmpty() },
                ),
            )
        }
    }

    fun setCategory(category: Category) {
        val ready = _state.value as? PreviewState.Ready ?: return
        // A style from another category wouldn't make sense.
        val same = ready.candidate.category == category
        val changed = if (same) ready.candidate else ready.candidate.copy(category = category, style = "", type = "")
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

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme {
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
            if (result is LightTextEditResult.Submitted) viewModel.rename(result.text)
        }
    }

    private fun add(candidate: Candidate, owned: Boolean) {
        val category = candidate.category
        if (category == null) pickCategory { viewModel.add(it, owned) { id -> goBack(id) } } else viewModel.add(category, owned) { id -> goBack(id) }
    }

    private fun pickCategory(then: ((Category) -> Unit)?) {
        navigateTo({ ChoiceScreen(it, "What is it?", Category.entries.map { c -> Choice(c.name, c.title) }) }) { picked ->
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
            "Style" to listOf(found.style, found.type).filter { it.isNotEmpty() }.joinToString(", "),
            (found.category?.maker ?: "Producer") to found.producer,
            "From" to listOf(found.region, found.country).filter { it.isNotEmpty() }.joinToString(", "),
            AGE to found.age,
            "ABV" to if (found.abv.isEmpty()) "" else "${found.abv}%",
            "Size" to found.size,
        ).filter { it.second.isNotEmpty() }.forEach { (label, value) -> Field(label, value, "", onClick = null) }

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
