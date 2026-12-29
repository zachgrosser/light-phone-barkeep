package com.zachgrosser.barkeep

import java.time.Year

// Words on a label that say something about what's in the bottle, from labels.csv: a grape, an
// agave, a place, or a way of making it. [alone] is false for ones that only mean something once
// we know what kind of drink it is, like "Orange" or "Highland".
data class Label(
    val category: Category,
    val phrases: List<String>,
    val style: String,
    val type: String,
    val madeOf: String,
    val region: String,
    val country: String,
    val alone: Boolean,
) {
    val tokens: List<List<String>> = phrases.map(Fuzzy::tokens)

    // "Château" makes it a wine, but doesn't say which.
    val vague: Boolean get() = listOf(style, madeOf, region, country).all { it.isEmpty() }
}

// What the labels in a name add up to.
data class LabelFacts(val style: String, val type: String, val madeOf: String, val region: String, val country: String)

class Labels(private val all: List<Label>) {

    private class Found(val label: Label, val at: Int, val size: Int, val length: Int)

    private val byFirstWord = all.flatMap { l -> l.tokens.filter { it.isNotEmpty() }.map { l to it } }.groupBy { it.second.first() }

    // Longer ones first, so "Sauvignon Blanc" isn't also a "Blanc".
    private fun find(words: List<String>, wanted: (Label) -> Boolean): List<Found> {
        val matches = words.indices.flatMap { at ->
            byFirstWord[words[at]].orEmpty()
                .filter { (label, phrase) -> wanted(label) && words.drop(at).take(phrase.size) == phrase }
                .map { (label, phrase) -> Found(label, at, phrase.size, phrase.sumOf(String::length)) }
        }
        val taken = mutableSetOf<Int>()
        return matches.sortedWith(compareByDescending<Found> { it.size }.thenByDescending { it.length }).filter { m ->
            val span = m.at until m.at + m.size
            span.none { it in taken }.also { free -> if (free) taken += span }
        }
    }

    val words: Set<String> get() = all.flatMap { it.phrases }.flatMap { it.split(' ') }.map(Fuzzy::plain).toSet()

    fun categoryOf(words: List<String>): Category? =
        find(words) { it.alone }.sortedBy { it.label.vague }.firstOrNull()?.label?.category

    fun read(words: List<String>, category: Category, producerStyle: String): LabelFacts {
        val found = find(words) { it.category == category }
        val labels = found.map { it.label }
        val inOrder = found.sortedBy { it.at }.map { it.label }
        val madeOf = inOrder.map { it.madeOf }.filterIndexed { i, m -> m.isNotEmpty() && inOrder[i].region.isEmpty() }
        val place = labels.filter { it.country.isNotEmpty() }.sortedByDescending { it.region.isNotEmpty() }
        // A word like "Rosé" says more than the grape, and the grape more than the place.
        val said = (labels.filter { it.madeOf.isEmpty() && it.country.isEmpty() } + labels.filter { it.country.isEmpty() } + place)
            .map { it.style }.filter { it.isNotEmpty() }
        val style = (said + producerStyle).firstOrNull { category == Category.Wine && it in OUTRANKS_COLOR } ?: said.firstOrNull() ?: producerStyle
        // Chablis is Chardonnay, but a red Sancerre isn't Sauvignon Blanc.
        val local = place.firstOrNull { it.style == style || it.style.isEmpty() }?.madeOf.orEmpty()
        return LabelFacts(
            style = style,
            type = labels.firstOrNull { it.type.isNotEmpty() && it.style == style }?.type.orEmpty(),
            madeOf = madeOf.distinct().joinToString(", ").ifEmpty { local },
            region = place.firstOrNull()?.region.orEmpty(),
            country = place.firstOrNull()?.country.orEmpty(),
        )
    }

    // "Zinfendel" is Zinfandel. Only long words, as short ones are too easily something else.
    fun corrected(text: String, category: Category?, right: Set<String>): String {
        val words = text.split(' ').toMutableList()
        val phrases = all.filter { it.alone && (category == null || it.category == category) }.flatMap { it.phrases }.map { it.split(' ') }
        phrases.sortedByDescending { it.size }.forEach { phrase ->
            for (at in 0..words.size - phrase.size) {
                val pairs = words.subList(at, at + phrase.size).map(Fuzzy::plain).zip(phrase.map(Fuzzy::plain))
                val same = pairs.count { (a, b) -> a == b }
                val close = pairs.all { (a, b) -> a == b || (b.length >= 6 && a !in right && a.first() == b.first() && Fuzzy.distance(a, b) == 1) }
                if (close && same < phrase.size) phrase.forEachIndexed { i, word -> words[at + i] = word }
            }
        }
        return words.joinToString(" ")
    }

    companion object {
        private val OUTRANKS_COLOR = setOf("Sparkling", "Dessert", "Fortified", "Aromatized", "Orange")
        private val YEAR = Regex("(?<![\\d.])(?:19|20)\\d{2}(?![\\d.])")
        private val FOUNDED = Regex("\\b(?:since|est\\.?|established|founded(?: in)?|depuis|fond[ée]e? en|dal|desde)\\s+\\d{4}\\b", RegexOption.IGNORE_CASE)

        // What the made-of details are called for each kind of drink.
        fun madeOfLabel(category: Category?): String? = when (category) {
            Category.Wine -> "Grape"
            Category.Mezcal -> "Agave"
            Category.Brandy -> "Grape or fruit"
            Category.Vodka -> "Made from"
            Category.Rum -> "Still"
            Category.Liqueur, Category.Bitters -> "Flavor"
            else -> null
        }

        fun vintage(name: String): String =
            YEAR.findAll(name.replace(FOUNDED, " ")).map { it.value }.lastOrNull { it.toInt() <= Year.now().value }.orEmpty()

        fun parse(csv: String) = Labels(
            Csv.table(csv).mapNotNull { row ->
                fun cell(name: String) = row[name]?.trim().orEmpty()
                val category = Category.parse(cell("category")) ?: return@mapNotNull null
                Label(
                    category, (listOf(cell("name")) + cell("also").split(';').map { it.trim() }).filter { it.isNotEmpty() },
                    cell("style"), cell("type"), cell("made of"), cell("region"), cell("country"), cell("alone") != "no",
                )
            },
        )
    }
}
