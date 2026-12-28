package com.zachgrosser.barkeep

import java.util.Locale

// A bottle that isn't saved yet: what the barcode or the name told us.
data class Candidate(
    val name: String,
    val category: Category? = null,
    val style: String = "",
    val producer: String = "",
    val country: String = "",
    val region: String = "",
    val abv: String = "",
    val size: String = "",
    val age: String = "",
    val type: String = "",
    val code: String = "",
) {
    fun toBottle(id: String, category: Category, owned: Boolean, now: Long) = Bottle(
        id = id,
        name = name,
        category = category,
        style = style,
        producer = producer,
        country = country,
        region = region,
        abv = abv,
        size = size,
        code = code,
        yearPurchased = if (owned) yearAt(now) else "",
        details = mapOf(AGE to age, TYPE to type).filterValues { it.isNotEmpty() },
        owned = owned,
        addedAt = now,
    )
}

data class Producer(
    val name: String,
    val phrases: List<List<String>>,
    val category: Category,
    val style: String,
    val country: String,
    val region: String,
    val type: String,
)

// Free databases rarely say more than a bottle's name, so read what we can out of that:
// "Lagavulin 16 Year Old Single Malt Scotch Whisky 43% 750ml".
class BottleNames(private val producers: List<Producer>) {

    fun read(text: String, code: String = "", size: String = ""): Candidate {
        val words = Fuzzy.tokens(text)
        val producer = producers.flatMap { p -> p.phrases.map { p to it } }
            .filter { (_, phrase) -> words.windowed(phrase.size).any { it == phrase } }
            .maxByOrNull { it.second.sumOf(String::length) }?.first
        // Campari calls itself a bitter, so a producer we know settles that one.
        val hint = HINTS.firstOrNull { it.words.all { w -> w in words } && (it.category != Category.Bitters || producer == null) }
        // The name knows better than the producer: Bulleit makes a rye too.
        val sameCategory = hint == null || producer == null || hint.category == producer.category
        val category = hint?.category ?: producer?.category
        val style = styleFrom(words, category) ?: hint?.style?.ifEmpty { null } ?: producer?.style?.takeIf { sameCategory }.orEmpty()
        return Candidate(
            name = clean(text),
            category = category,
            style = style,
            producer = producer?.name.orEmpty(),
            country = producer?.country?.ifEmpty { null } ?: hint?.country.orEmpty(),
            region = producer?.region.orEmpty(),
            abv = abv(text),
            size = SIZE.find(text)?.let(::size) ?: SIZE.find(size)?.let(::size).orEmpty(),
            age = AGED.find(text)?.let { it.groupValues[1] + " years" }.orEmpty(),
            type = hint?.type?.ifEmpty { null } ?: producer?.type?.takeIf { sameCategory }.orEmpty(),
            code = code,
        )
    }

    private fun abv(text: String): String {
        PERCENT.find(text)?.let { return it.groupValues[1].replace(',', '.') }
        val proof = PROOF.find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: return ""
        return trimmed(proof / 2)
    }

    private fun size(match: MatchResult): String {
        val number = match.groupValues[1].replace(',', '.')
        return "$number ${if (match.groupValues[2].startsWith("l", ignoreCase = true)) "L" else match.groupValues[2].lowercase()}"
    }

    // The name without the size, strength and anything in brackets.
    private fun clean(text: String): String {
        val short = text.replace(BRACKETS, " ").replace(SIZE, " ").replace(PERCENT, " ").replace(TRAILING_ALC, " ")
            .replace(SPACES, " ").trim(' ', ',', '-', '–', '|')
        return short.ifEmpty { text.trim() }
    }

    private class Hint(words: String, val category: Category, val style: String = "", val country: String = "", val type: String = "") {
        val words = Fuzzy.tokens(words)
    }

    companion object {
        private val AGED = Regex("\\b(\\d{1,2})\\s*-?\\s*(?:years?|yrs?|yo|y\\.o\\.?|ans|jahre|años)\\b", RegexOption.IGNORE_CASE)
        private val PERCENT = Regex("(\\d{1,2}(?:[.,]\\d+)?)\\s*(?:%|º|°|percent)(?:\\s*(?:vol|abv|alc)\\b\\.?)?", RegexOption.IGNORE_CASE)
        private val PROOF = Regex("(\\d{2,3}(?:\\.\\d+)?)\\s*proof", RegexOption.IGNORE_CASE)
        private val SIZE = Regex("\\b(\\d+(?:[.,]\\d+)?)\\s*(ml|cl|liters?|litres?|l)\\b\\.?", RegexOption.IGNORE_CASE)
        private val TRAILING_ALC = Regex("\\b(?:abv|alc|vol)\\b\\.?", RegexOption.IGNORE_CASE)
        private val BRACKETS = Regex("\\([^)]*\\)")
        private val SPACES = Regex("\\s+")

        // Most telling first.
        private val HINTS = listOf(
            Hint("sloe gin", Category.Gin, "Sloe"),
            Hint("irish cream", Category.Liqueur, "Cream", "Ireland"),
            Hint("bitters", Category.Bitters),
            Hint("sweet vermouth", Category.Wine, "Fortified", "", "Sweet vermouth"),
            Hint("vermouth rosso", Category.Wine, "Fortified", "", "Sweet vermouth"),
            Hint("vermouth rouge", Category.Wine, "Fortified", "", "Sweet vermouth"),
            Hint("dry vermouth", Category.Wine, "Fortified", "", "Dry vermouth"),
            Hint("vermouth blanc", Category.Wine, "Fortified", "", "Blanc vermouth"),
            Hint("vermouth bianco", Category.Wine, "Fortified", "", "Blanc vermouth"),
            Hint("vermouth", Category.Wine, "Fortified"),
            Hint("bourbon", Category.Whiskey, "Bourbon", "United States"),
            Hint("rye whiskey", Category.Whiskey, "Rye"),
            Hint("rye whisky", Category.Whiskey, "Rye"),
            Hint("straight rye", Category.Whiskey, "Rye", "United States"),
            Hint("single malt scotch", Category.Whiskey, "Single malt Scotch", "Scotland"),
            Hint("blended scotch", Category.Whiskey, "Blended Scotch", "Scotland"),
            Hint("scotch", Category.Whiskey, "", "Scotland"),
            Hint("irish whiskey", Category.Whiskey, "Irish whiskey", "Ireland"),
            Hint("tennessee whiskey", Category.Whiskey, "Tennessee", "United States"),
            Hint("japanese whisky", Category.Whiskey, "Japanese", "Japan"),
            Hint("canadian whisky", Category.Whiskey, "Canadian", "Canada"),
            Hint("whiskey", Category.Whiskey),
            Hint("whisky", Category.Whiskey),
            Hint("tequila", Category.Mezcal, "Tequila", "Mexico"),
            Hint("mezcal", Category.Mezcal, "Mezcal", "Mexico"),
            Hint("cognac", Category.Brandy, "Cognac", "France"),
            Hint("armagnac", Category.Brandy, "Armagnac", "France"),
            Hint("calvados", Category.Brandy, "Calvados", "France"),
            Hint("pisco", Category.Brandy, "Pisco"),
            Hint("apple brandy", Category.Brandy, "Apple brandy"),
            Hint("fino sherry", Category.Wine, "Fortified", "Spain", "Fino sherry"),
            Hint("amontillado", Category.Wine, "Fortified", "Spain", "Amontillado sherry"),
            Hint("oloroso sherry", Category.Wine, "Fortified", "Spain", "Oloroso sherry"),
            Hint("sherry", Category.Wine, "Fortified", "Spain", "Sherry"),
            Hint("madeira", Category.Wine, "Fortified", "Portugal", "Madeira"),
            Hint("tawny port", Category.Wine, "Fortified", "Portugal", "Port"),
            Hint("ruby port", Category.Wine, "Fortified", "Portugal", "Port"),
            Hint("champagne", Category.Wine, "Sparkling", "France", "Champagne"),
            Hint("prosecco", Category.Wine, "Sparkling", "Italy", "Prosecco"),
            Hint("cava", Category.Wine, "Sparkling", "Spain", "Cava"),
            Hint("liqueur", Category.Liqueur),
            Hint("triple sec", Category.Liqueur, "Orange"),
            Hint("amaro", Category.Liqueur, "Amaro", "Italy"),
            Hint("brandy", Category.Brandy),
            Hint("london dry gin", Category.Gin, "London dry"),
            Hint("old tom gin", Category.Gin, "Old Tom"),
            Hint("genever", Category.Gin, "Genever"),
            Hint("gin", Category.Gin),
            Hint("vodka", Category.Vodka),
            Hint("rhum agricole", Category.Rum, "Agricole"),
            Hint("jamaican rum", Category.Rum, "Jamaican", "Jamaica"),
            Hint("cachaca", Category.Rum, "Cachaça", "Brazil"),
            Hint("spiced rum", Category.Rum, "Spiced"),
            Hint("rum", Category.Rum),
            Hint("rhum", Category.Rum),
            Hint("absinthe", Category.Other, "Absinthe"),
            Hint("aquavit", Category.Other, "Aquavit"),
            Hint("sake", Category.Other, "Sake", "Japan"),
            Hint("stout", Category.Malt, "Stout"),
            Hint("lager", Category.Malt, "Lager"),
            Hint("malt liquor", Category.Malt, "Malt liquor"),
            Hint("ale", Category.Malt, "Ale"),
            Hint("beer", Category.Malt),
            Hint("wine", Category.Wine),
        )

        // Tequila and rum are told apart by color and aging, and "Bulleit Rye" doesn't say whiskey.
        private fun styleFrom(words: List<String>, category: Category?): String? = when (category) {
            Category.Whiskey -> if ("rye" in words && "bourbon" !in words) "Rye" else null
            Category.Mezcal -> when {
                "mezcal" in words -> null
                "anejo" in words -> "Añejo tequila"
                "reposado" in words -> "Reposado tequila"
                words.any { it in setOf("blanco", "silver", "plata") } -> "Blanco tequila"
                else -> null
            }
            Category.Rum -> when {
                words.any { it in setOf("overproof", "151", "agricole", "jamaican", "spiced") } -> null
                words.any { it in setOf("white", "blanco", "silver", "blanc", "plata") } -> "White"
                "dark" in words || "black" in words -> "Dark"
                "gold" in words -> "Gold"
                else -> null
            }
            else -> null
        }

        fun trimmed(value: Double): String =
            if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

        fun parse(csv: String) = BottleNames(
            Csv.table(csv).mapNotNull { row ->
                val category = Category.parse(row["category"]) ?: return@mapNotNull null
                val name = row["producer"]?.trim().orEmpty().ifEmpty { return@mapNotNull null }
                val also = row["also"].orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() }
                Producer(
                    name, (listOf(name) + also).map(Fuzzy::tokens), category,
                    row["style"].orEmpty(), row["country"].orEmpty(), row["region"].orEmpty(), row["type"].orEmpty(),
                )
            },
        )
    }
}

// "45%", "45 % vol" and "90 proof" are all 45.
fun parseAbv(text: String): String {
    val number = numberIn(text) ?: return text.trim()
    return BottleNames.trimmed(if (text.contains("proof", ignoreCase = true)) number / 2 else number)
}
