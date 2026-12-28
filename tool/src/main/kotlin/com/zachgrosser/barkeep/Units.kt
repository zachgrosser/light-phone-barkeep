package com.zachgrosser.barkeep

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

enum class Units(val detail: String) {
    Parts("2 parts, 1 part"),
    Metric("60 ml, 30 ml"),
    Imperial("2 oz, 1 oz"),
}

// Bartenders' ounce, so 3/4 oz is 22.5 ml.
private const val ML_PER_OZ = 30.0

// Pours are converted. Dashes, spoons, leaves and so on read the same in every system.
enum class Pour(val ml: Double, vararg val names: String) {
    Oz(ML_PER_OZ, "oz", "ounce", "ounces"),
    Ml(1.0, "ml", "milliliter", "milliliters", "millilitre", "millilitres"),
    Cl(10.0, "cl"),
    Cup(8 * ML_PER_OZ, "cup", "cups"),
    Part(ML_PER_OZ, "part", "parts");

    companion object {
        fun of(word: String) = entries.firstOrNull { word.lowercase().trimEnd('.') in it.names }
    }
}

private val PLURALS = mapOf("dash" to "dashes", "splash" to "splashes", "pinch" to "pinches", "leaf" to "leaves")
private val COUNTED = setOf("barspoon", "teaspoon", "tablespoon", "drop", "slice", "sprig", "cube", "wedge", "scoop", "piece")

private fun counts(word: String): Boolean = word.lowercase().let {
    it in PLURALS || it in PLURALS.values || it.removeSuffix("s") in COUNTED || it == "tsp" || it == "tbsp"
}

// One line of a recipe. [amount] is null for things like "soda water, to top".
data class Ingredient(
    val amount: Double?,
    val upper: Double?,
    val pour: Pour?,
    // What's being measured: "lime juice", "dashes Angostura bitters", "sugar cube".
    val rest: String,
    val note: String,
    val optional: Boolean,
) {
    // Without a counting word in front: "Angostura bitters".
    val name: String
        get() {
            return if (' ' in rest && counts(rest.substringBefore(' '))) rest.substringAfter(' ').removePrefix("of ") else rest
        }

    // "bourbon or rye"
    val choices: List<String> get() = name.split(OR).map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        private val OR = Regex("\\s+or\\s+", RegexOption.IGNORE_CASE)
        private val PARENS = Regex("\\(([^)]*)\\)")
        private const val N = "\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d*\\.\\d+|\\d+"
        private val LINE = Regex("^($N)(?:\\s*(?:-|–|to)\\s*($N))?\\s*(.*)$")
        private val GLYPHS = mapOf('½' to "1/2", '¼' to "1/4", '¾' to "3/4", '⅓' to "1/3", '⅔' to "2/3", '⅛' to "1/8", '⅜' to "3/8", '⅝' to "5/8", '⅞' to "7/8")
        private val SPACES = Regex("\\s+")

        fun parse(line: String): Ingredient {
            val notes = PARENS.findAll(line).map { it.groupValues[1].trim() }.toList()
            val optional = notes.any { it.equals("optional", ignoreCase = true) }
            val note = notes.filterNot { it.equals("optional", ignoreCase = true) }.joinToString(", ")
            val text = buildString {
                line.replace(PARENS, " ").forEach { c -> GLYPHS[c]?.let { append(' ').append(it).append(' ') } ?: append(c) }
            }.replace(SPACES, " ").trim()
            val match = LINE.find(text) ?: return Ingredient(null, null, null, text, note, optional)
            val (low, high, after) = match.destructured
            val words = after.removePrefix("fl ").removePrefix("fl. ").split(' ')
            val pour = Pour.of(words.first())
            val rest = if (pour == null) after else words.drop(1).joinToString(" ").removePrefix("of ")
            return Ingredient(number(low), high.ifEmpty { null }?.let(::number), pour, rest, note, optional)
        }

        private fun number(text: String): Double = text.trim().split(' ').sumOf { piece ->
            if ('/' in piece) {
                val (top, bottom) = piece.split('/')
                top.toDouble() / bottom.toDouble().coerceAtLeast(1.0)
            } else {
                piece.toDouble()
            }
        }
    }
}

// How much one part is, in ml. The smallest pour if the others are simple multiples of it (a
// Negroni is 1, 1, 1 and a Manhattan 2, 1), or else an ounce.
fun partSize(ingredients: List<Ingredient>): Double {
    val pours = ingredients.filter { it.pour != null && it.amount != null }
    if (pours.isEmpty() || pours.any { it.pour == Pour.Part }) return ML_PER_OZ
    val sizes = pours.map { it.amount!! * it.pour!!.ml }
    val smallest = sizes.min()
    val simple = smallest > 0 && sizes.all { size ->
        val ratio = size / smallest
        ratio <= 6.01 && abs(ratio * 2 - round(ratio * 2)) < 0.02
    }
    return when {
        simple -> smallest
        pours.any { it.pour == Pour.Oz } -> ML_PER_OZ
        else -> 25.0
    }
}

// The line as shown. Parts are a ratio, so [drinks] only changes them for things that are counted.
fun Ingredient.show(units: Units, partMl: Double, drinks: Int = 1): String {
    val tail = if (note.isEmpty()) "" else " ($note)"
    val end = tail + if (optional) ", optional" else ""
    if (amount == null) return rest + end
    if (pour == null) {
        val low = amount * drinks
        val count = range(low, upper?.times(drinks), ::fraction)
        return "$count ${plural(rest, amount, low)}$end"
    }
    val scale = if (units == Units.Parts) 1 else drinks
    fun measure(value: Double): Double = value * pour.ml * scale / when (units) {
        Units.Parts -> partMl
        Units.Metric -> 1.0
        Units.Imperial -> ML_PER_OZ
    }
    val low = measure(amount)
    val high = upper?.let(::measure)
    val unit = when (units) {
        Units.Parts -> if ((high ?: low) > 1.01) "parts" else "part"
        Units.Metric -> "ml"
        Units.Imperial -> "oz"
    }
    return "${range(low, high, if (units == Units.Metric) ::milliliters else ::fraction)} $unit $rest$end"
}

private val LEADING_NUMBER = Regex("^[\\d¼½¾⅐-⅞][\\d¼½¾⅐-⅞./\\s]*(?:(?:-|–|to\\s)[\\d¼½¾⅐-⅞./\\s]+)?")
private val ONLY_NOTE = Regex("^(.+?)\\s*\\((to top|top|to taste|to rinse|rinse)\\)$", RegexOption.IGNORE_CASE)

// A shown line as the two sides of a table: "2 dashes orange bitters" is "orange bitters" and
// "2 dashes", and "soda water (to top)" is "soda water" and "to top".
fun columns(line: String): Pair<String, String> {
    val number = LEADING_NUMBER.find(line)?.value
        ?: return ONLY_NOTE.find(line)?.destructured?.let { (name, note) -> name to note } ?: (line to "")
    var amount = number.trim()
    var name = line.removePrefix(number).trim().removePrefix("× ")
    if (name.startsWith("fl")) name = name.removePrefix("fl.").removePrefix("fl ").trim()
    val word = name.substringBefore(' ')
    if (' ' in name && (Pour.of(word) != null || counts(word))) {
        amount += " $word"
        name = name.substringAfter(' ').removePrefix("of ")
    }
    return name to amount
}

private fun range(low: Double, high: Double?, format: (Double) -> String) =
    if (high == null) format(low) else "${format(low)}–${format(high)}"

// "1 dash" becomes "4 dashes" for four drinks. Things without a counting word stay as written.
private fun plural(rest: String, written: Double, now: Double): String {
    if (written > 1 || now <= 1) return rest
    val word = rest.substringBefore(' ')
    val more = PLURALS[word.lowercase()] ?: if (word.lowercase() in COUNTED) word + "s" else return "× $rest"
    return if (' ' in rest) more + " " + rest.substringAfter(' ') else more
}

private val FRACTIONS = listOf(
    0.0 to "", 1 / 8.0 to "⅛", 1 / 4.0 to "¼", 1 / 3.0 to "⅓", 3 / 8.0 to "⅜", 1 / 2.0 to "½",
    5 / 8.0 to "⅝", 2 / 3.0 to "⅔", 3 / 4.0 to "¾", 7 / 8.0 to "⅞", 1.0 to "",
)

fun fraction(value: Double): String {
    val nearest = FRACTIONS.minBy { abs(value - floor(value) - it.first) }
    val whole = floor(value).toInt() + if (nearest.first == 1.0) 1 else 0
    return when {
        whole == 0 && nearest.second.isEmpty() -> "⅛".takeIf { value > 0 } ?: "0"
        whole == 0 -> nearest.second
        else -> "$whole${nearest.second}"
    }
}

// To the nearest half: 22.5, 30, 7.5.
fun milliliters(value: Double): String {
    val halves = round(value * 2) / 2
    return if (halves == floor(halves)) halves.toInt().toString() else halves.toString()
}
