package com.zachgrosser.barkeep

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(private val store: BarStore) : LightViewModel<Unit>() {

    private val _bar = MutableStateFlow(Bar())
    val bar: StateFlow<Bar> = _bar

    init {
        viewModelScope.launch { BarStore.changed.collect { _bar.value = store.bar() } }
    }

    fun edit(change: (Bar) -> Bar) {
        viewModelScope.launch { store.update(change) }
    }
}

class SettingsScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, SettingsViewModel>(sealedActivity) {

    override val viewModelClass: Class<SettingsViewModel>
        get() = SettingsViewModel::class.java

    override fun createViewModel() = SettingsViewModel(lightContext.barStore())

    private val place = ScrollState(0)

    @Composable
    override fun Content() {
        val bar by viewModel.bar.collectAsState()
        BarTheme(place) { SettingsContent(bar, onUnits = ::pickUnits, onCurrency = ::pickCurrency, onBack = { goBack() }) }
    }

    private fun pickUnits() {
        val choices = Units.entries.map { Choice(it.name, detail = it.detail) }
        navigateTo({ ChoiceScreen(it, "Recipes open in", choices, viewModel.bar.value.units.name) }) { name ->
            viewModel.edit { it.copy(units = Units.valueOf(name)) }
        }
    }

    // The phone's own first.
    private fun pickCurrency() {
        val current = viewModel.bar.value.currency.ifEmpty { phoneCurrency() }
        val choices = (listOf(phoneCurrency()) + CURRENCIES).distinct().map { Choice(it, currencyName(it), it) }
        navigateTo({ ChoiceScreen(it, "Currency", choices, current) }) { code ->
            viewModel.edit { it.copy(currency = code) }
        }
    }
}

@Composable
internal fun SettingsContent(bar: Bar, onUnits: () -> Unit, onCurrency: () -> Unit, onBack: () -> Unit) {
    BarPage(title = "Settings", onBack = onBack) {
        ListRow(title = "Recipes open in", detail = bar.units.name, onClick = onUnits)
        ListRow(title = "Currency", detail = currencyName(bar.currency.ifEmpty { phoneCurrency() }), onClick = onCurrency)
        ListHeading("Export & import")
        Note("Your collection is a CSV in Light's Tool Manager. To add to it, upload one with a Name column to the Import folder. Recipes aren't in it, and the ones you write stay on this phone.")
        ListHeading("Privacy")
        Note(
            "Barkeep only goes online to look up a barcode, with Open Food Facts and then UPCitemdb. Nothing about your collection " +
                "leaves the phone, and there are no ads or tracking.",
        )
        ListHeading("Credits")
        Note(
            "Barcodes come from Open Food Facts (openfoodfacts.org, under the Open Database License) and UPCitemdb " +
                "(upcitemdb.com). Barkeep isn't affiliated with them or with Light.",
        )
        ListHeading("Open source")
        Note("MIT licensed: $SOURCE_CODE_URL\n\nVersion ${BuildConfig.VERSION_NAME}")
    }
}
