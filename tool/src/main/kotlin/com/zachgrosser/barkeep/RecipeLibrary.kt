package com.zachgrosser.barkeep

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The recipes that came with the app. New ones come with an app update.
class RecipeLibrary(private val asset: (String) -> String) {

    suspend fun book(): RecipeBook = withContext(Dispatchers.IO) {
        cached ?: RecipeBook.parse(asset("recipes.csv"), asset("ingredients.csv")).also { cached = it }
    }

    private companion object {
        @Volatile private var cached: RecipeBook? = null
    }
}
