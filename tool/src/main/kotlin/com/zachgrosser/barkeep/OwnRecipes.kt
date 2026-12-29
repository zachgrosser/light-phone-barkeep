package com.zachgrosser.barkeep

import kotlinx.serialization.Serializable

// A recipe the owner wrote, as they typed it: an ingredient per line and a step per line. These
// are only kept on the phone.
@Serializable
data class OwnRecipe(
    val id: String,
    val name: String,
    // What it's listed under. Empty goes by the ingredients.
    val heading: String = "",
    val ingredients: String = "",
    val instructions: String = "",
    val added: String = "",
) {
    // Not the name, so there can be another Negroni next to the one in the app.
    val key: String get() = "own:$id"
}

private val BULLET = Regex("^\\s*[-–•*]\\s+")
private val DECIMAL_COMMA = Regex("(?<=\\d),(?=\\d)")
private val NEXT_AMOUNT = Regex(",\\s+(?=[\\d¼½¾⅓⅔⅛])")

// "60 ml gin, 30 ml Campari" on one line is fine too.
fun ingredientLines(text: String): List<String> {
    val lines = text.lines().map { it.replace(BULLET, "").replace(DECIMAL_COMMA, ".").trim() }.filter { it.isNotEmpty() }
    return if (lines.size == 1) lines.first().split(NEXT_AMOUNT) else lines
}

// Which units somebody was writing in, going by the first pour. The others are worked out.
fun unitsOf(lines: List<String>): Units = when (lines.firstNotNullOfOrNull { Ingredient.parse(it).pour }) {
    Pour.Oz, Pour.Cup -> Units.Imperial
    Pour.Part -> Units.Parts
    Pour.Ml, Pour.Cl, null -> Units.Metric
}

fun RecipeBook.read(own: OwnRecipe): Recipe {
    val lines = ingredientLines(own.ingredients)
    // The first bottle in it, which is usually what it's built on.
    val base = lines.map(Ingredient::parse).firstNotNullOfOrNull { i -> kindsOf(i).firstNotNullOfOrNull { it.bottles.firstOrNull() } }
    val (category, section) = heading(own.heading) ?: (base ?: Category.Other).let { it to it.title }
    return Recipe(
        name = own.name,
        category = category,
        written = if (lines.isEmpty()) emptyMap() else mapOf(unitsOf(lines) to lines),
        instructions = own.instructions,
        added = own.added,
        section = section,
        key = own.key,
    )
}

fun RecipeBook.with(own: List<OwnRecipe>) = if (own.isEmpty()) this else RecipeBook(recipes + own.map(::read), kinds)

// A category, or a style of wine, which gets its own heading in the list.
fun heading(text: String): Pair<Category, String>? =
    Category.parse(text)?.let { it to it.title }
        ?: Category.Wine.styles.firstOrNull { it.equals(text.trim(), ignoreCase = true) }?.let { Category.Wine to it }
