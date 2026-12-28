package com.zachgrosser.barkeep

import java.text.Normalizer

// Typo-tolerant word matching, for searching the collection and the recipes.
object Fuzzy {

    private val STOP_WORDS = setOf("the", "a", "an", "of", "and", "with", "in", "on", "to")
    private val MARKS = Regex("\\p{M}+")
    private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")
    private val APOSTROPHES = Regex("['’‘]")

    // Lowercase, without accents: "Añejo" and "anejo" are the same word.
    fun plain(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(MARKS, "")

    // "Peychaud's Bitters" is peychaud, bitter; plurals and possessives count as the same word.
    fun tokens(text: String): List<String> =
        plain(text).replace(APOSTROPHES, "").split(SEPARATORS).filter { it.isNotEmpty() }.map(::singular)

    private fun singular(word: String): String = when {
        word.length > 4 && word.endsWith("ies") -> word.dropLast(3) + "y"
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") && !word.endsWith("us") && !word.endsWith("is") -> word.dropLast(1)
        else -> word
    }

    fun queryTokens(query: String): List<String> {
        val all = tokens(query)
        return all.filterNot { it in STOP_WORDS }.ifEmpty { all }
    }

    // 1.0 for the same word, a bit less for a prefix ("negr" for "negroni"), less again for typos.
    fun wordScore(query: String, word: String): Double {
        if (query == word) return 1.0
        if (query.length >= 2 && word.startsWith(query)) return 0.9
        val allowed = when {
            query.length >= 8 -> 2
            query.length >= 4 -> 1
            else -> 0
        }
        if (allowed == 0) return 0.0
        val distance = minOf(distance(query, word), distance(query, word.take(query.length)) + 1)
        return if (distance <= allowed) 0.8 - 0.1 * distance else 0.0
    }

    // Everything that matches each word of the query, best first. When something has the exact
    // word, near misses for it don't count, so "gin" doesn't find ginger beer.
    fun <T> search(query: String, items: List<T>, name: (T) -> String, words: (T) -> List<String>): List<T> {
        val wanted = queryTokens(query)
        if (wanted.isEmpty()) return emptyList()
        val indexed = items.map { item -> Triple(item, tokens(name(item)).toSet(), words(item).flatMap(::tokens).toSet()) }
        val exact = wanted.filter { q -> indexed.any { q in it.second || q in it.third } }.toSet()
        fun score(q: String, among: Set<String>) =
            if (q in exact) (if (q in among) 1.0 else 0.0) else among.maxOfOrNull { wordScore(q, it) } ?: 0.0
        return indexed.mapNotNull { (item, inName, elsewhere) ->
            // A match in the name counts for a little more.
            val scores = wanted.map { q -> maxOf(score(q, inName) * 1.1, score(q, elsewhere)) }
            if (scores.any { it == 0.0 }) null else item to scores.average()
        }.sortedWith(compareByDescending<Pair<T, Double>> { it.second }.thenBy { sortKey(name(it.first)) }).map { it.first }
    }

    // Optimal string alignment distance: Levenshtein plus swapping two neighbouring letters.
    fun distance(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
                }
            }
        }
        return d[a.length][b.length]
    }
}

fun searchBottles(query: String, bottles: List<Bottle>): List<Bottle> =
    Fuzzy.search(query, bottles, { it.name }) {
        listOf(it.category.title, it.category.name, it.style, it.producer, it.country, it.region, it.place, it.nose, it.palate, it.finish, it.notes, it.code) +
            it.details.values
    }
