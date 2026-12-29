package com.zachgrosser.barkeep

import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Everything the owner puts in. Bookmarks and notes go by a recipe's key, as the recipes
// themselves come with the app (RecipeLibrary), apart from the ones they wrote.
@Serializable
data class Bar(
    val bottles: List<Bottle> = emptyList(),
    val bookmarks: Set<String> = emptySet(),
    val recipeNotes: Map<String, String> = emptyMap(),
    val recipesViewed: Map<String, Long> = emptyMap(),
    val ownRecipes: List<OwnRecipe> = emptyList(),
    // What recipes open in.
    val units: Units = Units.Metric,
    // An ISO code like "EUR", or empty for the one that goes with the phone's language and region.
    val currency: String = "",
    val bottleSort: BottleSort = BottleSort.Category,
    val recipeSort: RecipeSort = RecipeSort.Category,
    // What the bottles were saved as. Files from before 0.2.0 don't say.
    val version: Int = 1,
)

private const val VERSION = 2

// One JSON file in the tool's private storage. [onBottles] gets the collection whenever it
// changes, so the CSV can follow.
class BarStore(filesDir: File, private val onBottles: (List<Bottle>) -> Unit = {}) {

    private val file = File(filesDir, "bar.json")

    suspend fun bar(): Bar = withContext(Dispatchers.IO) { lock.withLock { read() } }

    suspend fun update(change: (Bar) -> Bar): Bar = withContext(Dispatchers.IO) {
        val (before, after) = lock.withLock {
            val before = read()
            before to change(before).also { if (it != before) write(it) }
        }
        if (after != before) {
            changes.value++
            if (after.bottles != before.bottles) onBottles(after.bottles)
        }
        after
    }

    suspend fun add(candidate: Candidate, category: Category, owned: Boolean): Bottle {
        val bottle = candidate.toBottle(newId(), category, owned, System.currentTimeMillis())
        update { it.copy(bottles = it.bottles + bottle) }
        return bottle
    }

    suspend fun edit(id: String, change: (Bottle) -> Bottle) {
        update { bar ->
            bar.copy(
                bottles = bar.bottles.map { before ->
                    if (before.id != id) return@map before
                    val after = change(before)
                    if (after.finished && before.inStock) after.copy(finishedAt = System.currentTimeMillis()) else after
                },
            )
        }
    }

    suspend fun remove(id: String) {
        update { bar -> bar.copy(bottles = bar.bottles.filterNot { it.id == id }) }
    }

    suspend fun editRecipe(key: String, change: (OwnRecipe) -> OwnRecipe) {
        update { bar -> bar.copy(ownRecipes = bar.ownRecipes.map { if (it.key == key) change(it) else it }) }
    }

    suspend fun removeRecipe(key: String) {
        update { bar ->
            bar.copy(
                ownRecipes = bar.ownRecipes.filterNot { it.key == key },
                bookmarks = bar.bookmarks - key,
                recipeNotes = bar.recipeNotes - key,
                recipesViewed = bar.recipesViewed - key,
            )
        }
    }

    suspend fun importCsv(text: String): Csv.ImportResult {
        var result: Csv.ImportResult? = null
        update { bar ->
            val merged = Csv.merge(bar.bottles, text, ::newId, System.currentTimeMillis())
            result = merged
            bar.copy(bottles = merged.bottles)
        }
        return result!!
    }

    private fun read(): Bar {
        if (!file.exists()) return Bar(version = VERSION)
        return runCatching {
            val bar = json.decodeFromString(Bar.serializer(), file.readText())
            if (bar.version >= VERSION) bar else bar.copy(bottles = bar.bottles.map { it.updated() }, version = VERSION)
        }.getOrElse {
            // Keep an unreadable file instead of overwriting it on the next save.
            file.renameTo(File(file.parentFile, "bar-unreadable-${System.currentTimeMillis()}.json"))
            Bar(version = VERSION)
        }
    }

    private fun write(bar: Bar) = replaceFile(file, json.encodeToString(Bar.serializer(), bar))

    companion object {
        private val lock = Mutex()
        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        // Bumped on every save, so open screens can reload.
        private val changes = MutableStateFlow(0)
        val changed: StateFlow<Int> = changes

        fun newId(): String = UUID.randomUUID().toString()
    }
}

// Written next to it first, so a crash halfway doesn't lose the old one.
fun replaceFile(file: File, text: String) {
    file.parentFile?.mkdirs()
    val temp = File(file.parentFile, "${file.name}.tmp")
    temp.writeText(text)
    if (!temp.renameTo(file)) {
        file.delete()
        temp.renameTo(file)
    }
}
