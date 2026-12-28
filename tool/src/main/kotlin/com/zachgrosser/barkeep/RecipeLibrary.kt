package com.zachgrosser.barkeep

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

// The recipes that came with the app, or newer ones from its GitHub repo. New recipes reach
// phones once they're on main, without a new version of the app.
class RecipeLibrary(filesDir: File, private val asset: (String) -> String) {

    private val dir = File(filesDir, "recipes")
    private val version = File(dir, "version")
    private val checked = File(dir, "checked")

    suspend fun book(): RecipeBook = withContext(Dispatchers.IO) {
        cached ?: load().also { cached = it }
    }

    private fun load(): RecipeBook {
        // Downloaded recipes are dropped after an app update, which comes with at least those.
        if (version.exists() && version.readText() == BuildConfig.VERSION_NAME) {
            runCatching { RecipeBook.parse(File(dir, RECIPES).readText(), File(dir, INGREDIENTS).readText()) }
                .getOrNull()?.takeIf { it.recipes.isNotEmpty() }?.let { return it }
        }
        return RecipeBook.parse(asset(RECIPES), asset(INGREDIENTS))
    }

    suspend fun refreshIfDue(now: Long) {
        val last = withContext(Dispatchers.IO) { checked.takeIf { it.exists() }?.readText()?.toLongOrNull() ?: 0 }
        if (now - last >= CHECK_EVERY || last > now) refresh(now)
    }

    // The names of the recipes that weren't there before.
    suspend fun refresh(now: Long): Result<List<String>> = webCall {
        val recipes = fetch(RECIPES)
        val ingredients = fetch(INGREDIENTS)
        val before = book()
        val fresh = withContext(Dispatchers.Default) { RecipeBook.parse(recipes, ingredients) }
        // A broken file on GitHub shouldn't empty the app.
        if (fresh.recipes.isEmpty()) throw IOException("No recipes in the download")
        withContext(Dispatchers.IO) {
            version.delete()
            replaceFile(File(dir, RECIPES), recipes)
            replaceFile(File(dir, INGREDIENTS), ingredients)
            replaceFile(version, BuildConfig.VERSION_NAME)
            replaceFile(checked, now.toString())
        }
        cached = fresh
        changes.value++
        val known = before.recipes.map { it.key }.toSet()
        fresh.recipes.filterNot { it.key in known }.map { it.name }
    }

    private suspend fun fetch(name: String): String {
        val response = webClient.get("$SOURCE/$name")
        if (!response.status.isSuccess()) throw IOException("GitHub answered ${response.status.value}")
        return response.bodyAsText()
    }

    companion object {
        const val RECIPES = "recipes.csv"
        const val INGREDIENTS = "ingredients.csv"
        const val PRODUCERS = "producers.csv"
        private const val SOURCE = "https://raw.githubusercontent.com/zachgrosser/light-phone-barkeep/main/tool/src/main/assets"
        private const val CHECK_EVERY = 24 * 60 * 60 * 1000L

        @Volatile private var cached: RecipeBook? = null

        private val changes = MutableStateFlow(0)
        val changed: StateFlow<Int> = changes
    }
}
