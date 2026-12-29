package com.zachgrosser.barkeep

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The recipes that came with the app, and the owner's own. New ones come with an app update.
class RecipeLibrary(private val asset: (String) -> String) {

    suspend fun book(bar: Bar): RecipeBook = withContext(Dispatchers.IO) {
        val shipped = cached ?: RecipeBook.parse(asset("recipes.csv"), asset("ingredients.csv")).also { cached = it }
        shipped.with(bar.ownRecipes)
    }

    private companion object {
        @Volatile private var cached: RecipeBook? = null
    }
}
