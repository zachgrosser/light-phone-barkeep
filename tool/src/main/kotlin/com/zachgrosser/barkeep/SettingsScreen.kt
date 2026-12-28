package com.zachgrosser.barkeep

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

class SettingsViewModel(private val store: BarStore, private val library: RecipeLibrary) : LightViewModel<Unit>() {

    private val _status = MutableStateFlow("Barkeep looks once a day")
    val status: StateFlow<String> = _status

    private val _units = MutableStateFlow(Units.Metric)
    val units: StateFlow<Units> = _units

    init {
        viewModelScope.launch { BarStore.changed.collect { _units.value = store.bar().units } }
    }

    fun setUnits(units: Units) {
        viewModelScope.launch { store.update { it.copy(units = units) } }
    }

    fun check() {
        _status.value = "Looking…"
        viewModelScope.launch {
            _status.value = library.refresh(System.currentTimeMillis()).fold(
                onSuccess = { names -> if (names.isEmpty()) "You have them all" else "New: " + names.joinToString(", ") },
                onFailure = { "Couldn't reach GitHub. Check the phone is online." },
            )
        }
    }
}

class SettingsScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, SettingsViewModel>(sealedActivity) {

    override val viewModelClass: Class<SettingsViewModel>
        get() = SettingsViewModel::class.java

    override fun createViewModel() = SettingsViewModel(lightContext.barStore(), lightContext.recipeLibrary())

    @Composable
    override fun Content() {
        val status by viewModel.status.collectAsState()
        val units by viewModel.units.collectAsState()
        BarTheme { SettingsContent(units, status, onUnits = ::pickUnits, onCheck = viewModel::check, onBack = { goBack() }) }
    }

    private fun pickUnits() {
        val choices = Units.entries.map { Choice(it.name, detail = it.detail) }
        navigateTo({ ChoiceScreen(it, "Recipes open in", choices, viewModel.units.value.name) }) { name ->
            viewModel.setUnits(Units.valueOf(name))
        }
    }
}

@Composable
internal fun SettingsContent(units: Units, status: String, onUnits: () -> Unit, onCheck: () -> Unit, onBack: () -> Unit) {
    BarPage(title = "Settings", onBack = onBack) {
        ListRow(title = "Recipes open in", detail = units.name, onClick = onUnits)
        ListRow(title = "Check for new recipes", detail = status, onClick = onCheck)
        ListHeading("Export and import")
        Note(
            "Your collection stays on this phone. In Light's Tool Manager, the Collection folder has it as a CSV that opens in any " +
                "spreadsheet app. Upload a CSV with a Name column to the Import folder and Barkeep adds what's in it next time it " +
                "opens. Rows that match something you have update it, and nothing is removed.",
        )
        ListHeading("Privacy")
        Note(
            "When you scan or type a barcode, Barkeep sends it to Open Food Facts, and to UPCitemdb if they don't know it. About " +
                "once a day, when you open Recipes, it downloads the recipe list from GitHub. Nothing about your collection leaves " +
                "the phone, and there are no ads or tracking.",
        )
        ListHeading("Credits")
        Note(
            "Bottle names come from Open Food Facts (openfoodfacts.org, under the Open Database License) and UPCitemdb " +
                "(upcitemdb.com). Barkeep isn't affiliated with them or with Light.",
        )
        ListHeading("Open source")
        Note("MIT licensed: $SOURCE_CODE_URL\n\nVersion ${BuildConfig.VERSION_NAME}")
    }
}
