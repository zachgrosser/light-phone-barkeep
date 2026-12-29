package com.zachgrosser.barkeep

import kotlin.random.Random

data class Section<T>(val title: String?, val items: List<T>)

enum class BottleSort(val title: String, val detail: String) {
    Category("Category", "Then alphabetical"),
    Name("Alphabetical", "Without categories"),
    Newest("Newest added", "Latest first"),
    Oldest("Oldest added", "Earliest first"),
    Viewed("Recently viewed", "Last looked at first"),
    Opened("Recently opened", "Last opened first"),
    OpenLongest("Open longest", "What to finish next"),
    AlmostOut("Almost out & finished", "What you're running low on"),
    Rating("Rating", "Your favorites first"),
    Age("Age", "Oldest whiskies, rums and so on first"),
    Abv("Strength", "Highest ABV first"),
    Country("Country", "Then alphabetical"),
    Random("Random", "Shuffled each time"),
}

enum class BottleView(val title: String, val detail: String, val empty: String) {
    All("Collections", "Everything you have", "Nothing here yet. Tap + to add a bottle by scanning its barcode or typing its name."),
    Open("Open", "Bottles you've started", "Nothing open."),
    Unopened("Unopened", "Bottles still sealed", "Nothing unopened."),
    Wishlist("Wishlist", "Bottles you'd like to get", "Bottles you'd like to get go here. Tap +, find one and choose Add to wishlist."),
    Finished("Finished", "Bottles you've had", "Finished bottles are kept here with your notes.");

    fun includes(bottle: Bottle) = when (this) {
        All -> bottle.inStock
        Open -> bottle.owned && bottle.opened > 0
        Unopened -> bottle.owned && bottle.sealed > 0
        Wishlist -> !bottle.owned
        Finished -> bottle.finished
    }
}

const val DONT_BUY = "Wouldn't buy again"

// Finished, but bought again as a new bottle.
fun replaced(bottle: Bottle, bottles: List<Bottle>) =
    bottle.finished && bottles.any { it.inStock && it.category == bottle.category && sortKey(it.name) == sortKey(bottle.name) }

private val byName: Comparator<Bottle> = compareBy { sortKey(it.name) }

fun sortBottles(bottles: List<Bottle>, sort: BottleSort, seed: Int): List<Section<Bottle>> {
    val named = bottles.sortedWith(byName)
    // Bottles without the detail being sorted by go in a section of their own at the end.
    fun ranked(missing: String, value: (Bottle) -> Double?): List<Section<Bottle>> {
        val (with, without) = named.partition { value(it) != null }
        return listOf(Section(null, with.sortedByDescending { value(it) }), Section(missing, without))
    }
    return when (sort) {
        BottleSort.Category -> Category.listed.map { c -> Section(c.title, named.filter { it.category == c }) }
        BottleSort.Name -> listOf(Section(null, named))
        BottleSort.Newest -> listOf(Section(null, named.sortedByDescending { it.addedAt }))
        BottleSort.Oldest -> listOf(Section(null, named.sortedBy { it.addedAt }))
        BottleSort.Viewed -> ranked("Not viewed yet") { b -> b.viewedAt.takeIf { it > 0 }?.toDouble() }
        BottleSort.Opened -> ranked("Not open") { b -> b.openedAt.takeIf { it > 0 }?.toDouble() }
        BottleSort.OpenLongest -> ranked("Not open") { b -> b.openedAt.takeIf { it > 0 }?.toDouble()?.unaryMinus() }
        // Emptiest first. With another one behind it there's no rush. Everything stays on the list.
        BottleSort.AlmostOut -> {
            val (enough, wanted) = named.partition { it.dontBuyAgain }
            val (finished, stocked) = wanted.partition { it.finished }
            val (open, sealed) = stocked.partition { it.owned && it.opened > 0 }
            val (spare, last) = open.sortedBy { it.level }.partition { it.opened + it.sealed > 1 }
            val (replaced, gone) = finished.partition { replaced(it, stocked) }
            listOf(
                Section("Finished", gone.sortedByDescending { it.finishedAt }),
                Section(if (gone.isEmpty()) null else "Open", last),
                Section("You have another", spare + replaced),
                Section("Not open", sealed),
                Section(DONT_BUY, enough),
            )
        }
        BottleSort.Rating -> ranked("Not rated") { b -> b.rating.takeIf { it > 0 }?.toDouble() }
        BottleSort.Age -> ranked("No age") { it.age }
        BottleSort.Abv -> ranked("No ABV") { numberIn(it.abv) }
        BottleSort.Country -> named.groupBy { it.country.trim() }.toList()
            .sortedWith(compareBy({ it.first.isEmpty() }, { it.first.lowercase() }))
            .map { (country, items) -> Section(country.ifEmpty { "No country" }, items) }
        BottleSort.Random -> listOf(Section(null, named.shuffled(Random(seed))))
    }.filter { it.items.isNotEmpty() }
}

enum class RecipeSort(val title: String, val detail: String) {
    Category("Category", "Then alphabetical"),
    Name("Alphabetical", "Without categories"),
    Newest("Newest added", "Latest first"),
    Oldest("Oldest added", "Earliest first"),
    Viewed("Recently viewed", "Last looked at first"),
    Simplest("Fewest ingredients", "Simplest first"),
    Random("Random", "Shuffled each time"),
}

enum class RecipeView(val title: String, val detail: String, val empty: String) {
    All("Recipes", "Every cocktail", "No recipes yet."),
    CanMake("Can make now", "You have every bottle", "Nothing yet. Add your bottles to Collections and what you can make shows up here."),
    OneShort("One bottle short", "You're missing just one", "Nothing is one bottle away."),
    Bookmarked("Bookmarked", "Only the ones you've saved", "Open a recipe and tap the bookmark to keep it here."),
    Own("Your own", "Recipes you've added", "Tap + to write down one of your own."),
}

// Bookmarks are on top whatever the order, and in their usual place as well.
fun sortRecipes(
    recipes: List<Recipe>,
    sort: RecipeSort,
    bookmarks: Set<String>,
    viewed: Map<String, Long>,
    seed: Int,
): List<Section<Recipe>> {
    val named = recipes.sortedBy { sortKey(it.name) }
    fun order(list: List<Recipe>): List<Recipe> = when (sort) {
        RecipeSort.Category, RecipeSort.Name -> list
        RecipeSort.Newest -> list.sortedByDescending { it.added }
        RecipeSort.Oldest -> list.sortedBy { it.added }
        RecipeSort.Viewed -> list.sortedByDescending { viewed[it.key] ?: 0 }
        RecipeSort.Simplest -> list.sortedBy { it.ingredients.size }
        RecipeSort.Random -> list.shuffled(Random(seed))
    }
    val saved = named.filter { it.key in bookmarks }
    val sections = if (sort == RecipeSort.Category) {
        named.groupBy { it.section }.map { (title, items) -> Section(title, items) }.sortedWith(compareBy(Category.order) { it.title.orEmpty() })
    } else {
        listOf(Section(if (saved.isEmpty()) null else "All recipes", order(named)))
    }
    return (listOf(Section("Bookmarked", order(saved))) + sections).filter { it.items.isNotEmpty() }
}
