package com.zachgrosser.barkeep

data class Recipe(
    val name: String,
    val category: Category,
    // The ingredient lines as written, for whichever units the recipe has them in.
    val written: Map<Units, List<String>>,
    val instructions: String = "",
    val substitutions: String = "",
    val background: String = "",
    val glass: String = "",
    val ice: String = "",
    val garnish: String = "",
    val tags: List<String> = emptyList(),
    val source: String = "",
    // "2026-12-28", which also sorts.
    val added: String = "",
    // What it's listed under, when that's narrower than the category: "Sparkling" for a wine.
    val section: String = category.title,
    // Bookmarks and notes are kept by name, so capitals and accents can be fixed without losing them.
    val key: String = keyOf(name),
) {
    val own: Boolean get() = key.startsWith("own:")

    // One way of writing them, for matching bottles and searching.
    val ingredients: List<Ingredient> =
        listOf(Units.Metric, Units.Imperial, Units.Parts).firstNotNullOfOrNull { written[it] }.orEmpty().map(Ingredient::parse)

    // As written if we have it in these units, and otherwise converted.
    fun lines(units: Units): List<Pair<Ingredient, String>> {
        written[units]?.let { own -> return own.map { Ingredient.parse(it) to it } }
        val partMl = partSize(ingredients)
        return ingredients.map { it to it.show(units, partMl) }
    }

    companion object {
        fun keyOf(name: String) = Fuzzy.plain(name.trim())
    }
}

// Something a recipe can ask for. [bottles] are the categories it's found in, empty for juice,
// sugar and other things that aren't in the collection. [matches] are the words a bottle needs.
data class Kind(
    val name: String,
    val phrases: List<List<String>>,
    val bottles: List<Category>,
    val matches: List<Match>,
    val groups: List<String>,
) {
    data class Match(val needs: List<String>, val not: List<String>)

    fun fits(bottle: Bottle): Boolean {
        if (bottle.category !in bottles) return false
        if (matches.isEmpty()) return true
        val words = Fuzzy.tokens("${bottle.name} ${bottle.style} ${bottle.details[TYPE].orEmpty()} ${bottle.producer} ${bottle.region} ${bottle.country}").toSet()
        return matches.any { m -> m.needs.all { it in words } && m.not.none { it in words } }
    }
}

class RecipeBook(val recipes: List<Recipe>, internal val kinds: List<Kind>) {

    // The most specific kind named in the text: "fresh lime juice" is lime, "orange bitters" is
    // orange bitters rather than orange.
    fun kindOf(text: String): Kind? {
        val words = Fuzzy.tokens(text)
        return kinds.flatMap { kind -> kind.phrases.map { kind to it } }
            .filter { (_, phrase) -> phrase.isNotEmpty() && words.windowed(phrase.size).any { it == phrase } }
            .maxWithOrNull(compareBy({ it.second.size }, { it.second.sumOf(String::length) }))
            ?.first
    }

    // Any one of these will do.
    fun kindsOf(ingredient: Ingredient): List<Kind> = ingredient.choices.mapNotNull(::kindOf)

    fun bottlesFor(ingredient: Ingredient, bottles: List<Bottle>): List<Bottle> {
        val kinds = kindsOf(ingredient)
        return bottles.filter { b -> kinds.any { it.fits(b) } }.sortedBy { sortKey(it.name) }
    }

    // True for spirits, liqueurs, wine and bitters, unless something from the kitchen would do.
    fun needsBottle(ingredient: Ingredient): Boolean {
        val kinds = kindsOf(ingredient)
        return !ingredient.optional && kinds.isNotEmpty() && kinds.all { it.bottles.isNotEmpty() }
    }

    fun missing(recipe: Recipe, bottles: List<Bottle>): List<Ingredient> {
        val inStock = bottles.filter { it.inStock }
        return recipe.ingredients.filter { needsBottle(it) && bottlesFor(it, inStock).isEmpty() }
    }

    fun recipesWith(bottle: Bottle): List<Recipe> =
        recipes.filter { r -> r.ingredients.any { bottlesFor(it, listOf(bottle)).isNotEmpty() } }.sortedBy { sortKey(it.name) }

    fun view(view: RecipeView, bottles: List<Bottle>, bookmarks: Set<String>): List<Recipe> = when (view) {
        RecipeView.All -> recipes
        RecipeView.CanMake -> recipes.filter { it.ingredients.isNotEmpty() && missing(it, bottles).isEmpty() }
        RecipeView.OneShort -> recipes.filter { missing(it, bottles).size == 1 }
        RecipeView.Bookmarked -> recipes.filter { it.key in bookmarks }
        RecipeView.Own -> recipes.filter { it.own }
    }

    // Looks at names, ingredients, tags and categories first, and then at the instructions, so
    // "orange" ends with the drinks that only have it as a garnish. Groups make "citrus" find
    // lemon, lime, grapefruit and orange.
    fun search(query: String): List<Recipe> {
        val main = Fuzzy.search(query, recipes, { it.name }, ::words)
        return (main + Fuzzy.search(query, recipes, { it.name }) { words(it) + it.garnish + it.instructions }).distinct()
    }

    private fun words(recipe: Recipe): List<String> =
        recipe.tags + recipe.section + recipe.category.title + recipe.category.name + recipe.glass +
            recipe.ingredients.flatMap { i ->
                val kinds = kindsOf(i)
                listOf(i.name) + kinds.map { it.name } + kinds.flatMap { it.groups } + kinds.flatMap { k -> k.bottles.map { it.name } }
            }

    companion object {
        fun parse(recipesCsv: String, ingredientsCsv: String) = RecipeBook(parseRecipes(recipesCsv), parseKinds(ingredientsCsv))

        // Rows without a name, a category we know or any ingredients are left out.
        fun parseRecipes(csv: String): List<Recipe> = Csv.table(csv).mapNotNull { row ->
            fun cell(name: String) = row[name]?.trim().orEmpty()
            val written = Units.entries.associateWith { units ->
                cell(units.name.lowercase()).lines().map { it.trim() }.filter { it.isNotEmpty() }
            }.filterValues { it.isNotEmpty() }
            val (category, section) = heading(cell("category")) ?: return@mapNotNull null
            if (cell("name").isEmpty() || written.isEmpty()) return@mapNotNull null
            Recipe(
                name = cell("name"),
                category = category,
                written = written,
                instructions = cell("instructions"),
                substitutions = cell("substitutions"),
                background = cell("background"),
                glass = cell("glass"),
                ice = cell("ice"),
                garnish = cell("garnish"),
                tags = cell("tags").split(',').map { it.trim() }.filter { it.isNotEmpty() },
                source = cell("source"),
                added = cell("added"),
                section = section,
            )
        }.distinctBy { it.key }

        fun parseKinds(csv: String): List<Kind> = Csv.table(csv).mapNotNull { row ->
            fun list(name: String) = row[name].orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() }
            val name = row["ingredient"]?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            Kind(
                name = name,
                phrases = (listOf(name) + list("also")).map(Fuzzy::tokens),
                bottles = list("bottle").mapNotNull(Category::parse),
                matches = list("matches").map { match ->
                    val (not, needs) = match.split(' ').partition { it.startsWith("-") }
                    Kind.Match(needs.flatMap(Fuzzy::tokens), not.flatMap(Fuzzy::tokens))
                },
                groups = list("groups"),
            )
        }
    }
}
