package com.zachgrosser.barkeep

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeState(
    val bottles: Int? = null,
    val recipes: Int? = null,
    val messages: List<String> = emptyList(),
)

// The first screen stays open underneath the others, so it's the one that imports uploads.
class HomeViewModel(
    private val store: BarStore,
    private val library: RecipeLibrary,
    private val files: CollectionFiles,
) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state

    init {
        viewModelScope.launch {
            // Once a launch, in case the file was deleted or came from an older version.
            files.export(store.bar().bottles)
            BarStore.changed.collect {
                val bar = store.bar()
                val stocked = bar.bottles.filter { it.inStock }.sumOf { it.sealed + it.opened }
                val recipes = library.book(bar).recipes.size
                _state.update { it.copy(bottles = stocked, recipes = recipes) }
            }
        }
        viewModelScope.launch {
            BarkeepEntryPoint.uploads.collect {
                val messages = files.importUploads(store)
                if (messages.isNotEmpty()) _state.update { it.copy(messages = messages) }
            }
        }
    }

    fun clearMessages() = _state.update { it.copy(messages = emptyList()) }
}

@InitialScreen
class HomeScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, HomeViewModel>(sealedActivity) {

    override val viewModelClass: Class<HomeViewModel>
        get() = HomeViewModel::class.java

    override fun createViewModel() =
        HomeViewModel(lightContext.barStore(), lightContext.recipeLibrary(), CollectionFiles(lightContext.fileShare))

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BarTheme {
            HomeContent(
                state = state,
                onCollections = {
                    viewModel.clearMessages()
                    navigateTo({ CollectionScreen(it) })
                },
                onRecipes = {
                    viewModel.clearMessages()
                    navigateTo({ RecipesScreen(it) })
                },
                onSettings = { navigateTo({ SettingsScreen(it) }) },
            )
        }
    }
}

@Composable
internal fun HomeContent(state: HomeState, onCollections: () -> Unit, onRecipes: () -> Unit, onSettings: () -> Unit) {
    val unit = 1f.gridUnitsAsDp()
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(
            center = LightTopBarCenter.Text("Barkeep"),
            rightButton = LightBarButton.LightIcon(icon = LightIcons.SETTINGS, onClick = onSettings, contentDescription = "Settings"),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = unit, end = unit, bottom = unit),
            verticalArrangement = Arrangement.spacedBy(unit),
        ) {
            state.messages.forEach { StatusLine(it) }
            val tile = Modifier.weight(1f)
            Tile("Collections", state.bottles?.let(::bottles).orEmpty(), COLLECTION_ART, onCollections, tile)
            Tile("Recipes", state.recipes?.let(::cocktails).orEmpty(), RECIPE_ART, onRecipes, tile)
        }
    }
}

fun cocktails(n: Int) = if (n == 1) "1 cocktail" else "$n cocktails"

private const val ROOMY = 320

@Composable
private fun Tile(title: String, detail: String, art: TileArt, onClick: () -> Unit, modifier: Modifier) {
    val color = LightThemeTokens.colors.content
    // The Light Flip's screen is too narrow for more than the words.
    val roomy = LocalConfiguration.current.screenWidthDp >= ROOMY
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (roomy) Modifier.border(1.dp, color).drawBehind { drawArt(art, color.copy(alpha = 0.3f)) } else Modifier)
            .lightClickable(onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LightText(text = title, variant = LightTextVariant.Heading)
        LightText(text = detail, variant = LightTextVariant.Detail, lighten = true)
    }
}
