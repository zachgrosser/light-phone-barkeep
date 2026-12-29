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
    val volume: String = "",
    val code: String = "",
    // Age, Barrel, Type and so on, by label.
    val details: Map<String, String> = emptyMap(),
) {
    val kind: String get() = listOf(style, details[TYPE].orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")

    // What this one doesn't say, from another reading of the same bottle.
    fun orElse(other: Candidate?): Candidate = if (other == null) this else copy(
        category = category ?: other.category,
        style = style.ifEmpty { other.style },
        producer = producer.ifEmpty { other.producer },
        country = country.ifEmpty { other.country },
        region = region.ifEmpty { other.region },
        abv = abv.ifEmpty { other.abv },
        volume = volume.ifEmpty { other.volume },
        details = other.details + details,
    )

    fun toBottle(id: String, category: Category, owned: Boolean, now: Long) = Bottle(
        id = id,
        name = name,
        category = category,
        style = style,
        producer = producer,
        country = country,
        region = region,
        abv = abv,
        volume = volume,
        code = code,
        yearPurchased = if (owned) yearAt(now) else "",
        details = details,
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
    // False for names that are also ordinary words, like Ridge. Those need to be on a wine.
    val alone: Boolean = true,
)

// Free databases rarely say more than a bottle's name. So we read what we can out of that, as in
// "Lagavulin 16 Year Old Single Malt Scotch Whisky 43% 750ml", and get the rest from bottles.csv
// if it's one of the well-known ones there. For all the others, labels.csv knows what the words mean.
class BottleNames(
    private val producers: List<Producer>,
    private val known: List<Known> = emptyList(),
    private val labels: Labels = Labels(emptyList()),
) {

    // [names] are the ones it's found under, as the words that tell it apart.
    class Known(val candidate: Candidate, val names: List<Set<String>>, val also: List<String>)

    fun read(text: String, code: String = "", volume: String = "", abv: String = ""): Candidate {
        val english = inEnglish(text)
        // A whisky from sherry casks isn't a sherry.
        val words = Fuzzy.tokens(english.replace(BARRELS, " "))
        val sure = producerIn(words) { it.alone }
        // Campari calls itself a bitter, and Macallan has a Sherry Oak, so a producer we know settles those.
        val hint = HINTS.firstOrNull { it.words.all { w -> w in words } && !(sure != null && overruled(it.category, sure.category)) }
        // The name knows better than the producer: Bulleit makes a rye too.
        val same = find(english)
        val category = same?.category ?: hint?.category ?: sure?.category ?: labels.categoryOf(words)
        val producer = producerIn(words) { it.category == category } ?: sure
        val sameCategory = producer?.category == category
        val made = producer?.style?.takeIf { sameCategory }.orEmpty()
        val facts = category?.let { labels.read(words, it, made) } ?: LabelFacts(made, "", "", "", "")
        // Wine goes by where it's from, and a big house has more than one place. Spirits go by who makes them.
        val from = listOf(facts.country to facts.region, producer?.country.orEmpty() to producer?.region.orEmpty())
            .filter { it.first.isNotEmpty() }.let { if (category == Category.Wine) it else it.reversed() }
        val country = from.firstOrNull()?.first ?: hint?.country.orEmpty()
        val region = from.firstOrNull { it.first == country && it.second.isNotEmpty() }?.second.orEmpty()
        val style = styleFrom(words, category, country) ?: hint?.style?.ifEmpty { null } ?: facts.style
        val type = hint?.type?.ifEmpty { null } ?: facts.type.ifEmpty { null } ?: producer?.type?.takeIf { sameCategory && made == style }.orEmpty()
        val madeOf = Labels.madeOfLabel(category)
        val found = Candidate(
            name = clean(english),
            category = category,
            style = style,
            producer = producer?.name.orEmpty(),
            country = country,
            region = region,
            abv = abvIn(english),
            volume = parseVolume(SIZE.find(english)?.value ?: volume),
            code = code,
            details = mapOf(
                AGE to AGED.find(english)?.let { years(it.groupValues[1]) }.orEmpty(),
                BARREL to BARRELS.find(english)?.let { capitalized(it.groupValues[1].trim().lowercase()) }.orEmpty(),
                TYPE to type,
                (madeOf ?: TYPE) to if (madeOf == null) type else facts.madeOf,
                VINTAGE to if (category == Category.Wine) Labels.vintage(english) else "",
                DISTILLED to DISTILLED_IN.find(english)?.groupValues?.get(1).orEmpty(),
                BOTTLED to BOTTLED_IN.find(english)?.groupValues?.get(1).orEmpty(),
            ).filterValues { it.isNotEmpty() },
        )
        if (same == null) return found.orElse(Candidate("", abv = abv))
        // Our list is better at everything but what's printed on this very bottle.
        return same.copy(
            abv = found.abv.ifEmpty { abv }.ifEmpty { same.abv },
            volume = found.volume,
            code = code,
            details = found.details + same.details,
        ).orElse(found)
    }

    private fun overruled(said: Category, made: Category) = when (made) {
        Category.Liqueur -> said == Category.Bitters
        Category.Whiskey -> said == Category.Wine || said == Category.Malt
        else -> false
    }

    // Every word we know is spelled right, so it isn't a typo for another one.
    private val vocabulary: Set<String> by lazy {
        val names = known.map { it.candidate.name } + known.flatMap { it.also }
        (names.flatMap { it.split(SPACES) }.map(Fuzzy::plain) + producers.flatMap { p -> p.name.split(' ').map(Fuzzy::plain) + p.phrases.flatten() } + labels.words).toSet()
    }

    private fun producerIn(words: List<String>, wanted: (Producer) -> Boolean): Producer? =
        producers.filter(wanted).flatMap { p -> p.phrases.map { p to it } }
            .filter { (_, phrase) -> words.windowed(phrase.size).any { it == phrase } }
            .maxByOrNull { it.second.sumOf(String::length) }?.first

    // The bottle this can only be. "Lagavulin 12" isn't Lagavulin 16, so every word that isn't
    // just describing it has to match.
    private fun find(text: String): Candidate? {
        val words = telling(clean(text))
        // A proof on the label isn't usually part of the name, but for Old Grand-Dad 114 it is.
        val alternatives = listOf(words, telling(clean(text.replace(PROOF, " ")))).filter { it.isNotEmpty() }
        val matches = known.filter { k -> alternatives.any { it in k.names } }
        if (matches.size < 2) return matches.firstOrNull()?.candidate
        val all = Fuzzy.tokens(text)
        return matches.maxBy { k -> Fuzzy.tokens("${k.candidate.name} ${k.candidate.style}").count { it in all } }.candidate
    }

    // Bottles it could be, best first, whatever the spelling.
    fun suggest(text: String): List<Candidate> {
        val wanted = clean(inEnglish(text))
        val matches = Fuzzy.search(wanted, known, { it.candidate.name }) { k ->
            val c = k.candidate
            k.also + listOf(c.producer, c.style, c.kind, c.category?.title.orEmpty(), c.category?.name.orEmpty(), c.details[AGE].orEmpty())
        }
        return matches.map { it.candidate }.take(MOST_SUGGESTIONS)
    }

    // The same name with the producer, grape and so on spelled right: "Lagavuln 12" is "Lagavulin 12".
    fun corrected(text: String): String = withProducer(text).let { labels.corrected(it, read(it).category, vocabulary) }

    private fun withProducer(text: String): String {
        val words = text.trim().split(SPACES)
        val spelled = words.joinToString(" ")
        val tokens = Fuzzy.tokens(text)
        if (producerIn(tokens) { it.alone } != null) return spelled
        // "Chianti" isn't a misspelled producer.
        for (producer in producers.filter { it.alone }) {
            val name = producer.name.split(' ')
            for (at in 0..words.size - name.size) {
                val typed = words.subList(at, at + name.size)
                val close = typed.zip(name).all { (a, b) ->
                    val (x, y) = Fuzzy.plain(a) to Fuzzy.plain(b)
                    x == y || (x.length >= 5 && x !in vocabulary && x.first() == y.first() && Fuzzy.distance(x, y) <= if (x.length >= 8) 2 else 1)
                }
                if (close) return (words.take(at) + name + words.drop(at + name.size)).joinToString(" ")
            }
        }
        return spelled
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
        const val PRODUCERS = "producers.csv"
        const val BOTTLES = "bottles.csv"
        const val LABELS = "labels.csv"
        private const val MOST_SUGGESTIONS = 12

        private val AGED = Regex("\\b(\\d{1,2})\\s*-?\\s*(?:years?|yrs?|yo|y\\.\\s?o\\.?)(?:[\\s-]+old)?(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
        private val FOREIGN_AGE = Regex(
            "\\b(\\d{1,2})\\s*-?\\s*(?:ans(?:\\s+d['’]\\s?[âa]ge)?|jahre(?:\\s+alt)?|años|anos|anni|jaar(?:\\s+oud)?|år)(?![\\p{L}\\d])",
            RegexOption.IGNORE_CASE,
        )
        private val BARRELS = Regex(
            "\\b((?:(?:oloroso|pedro xim[eé]nez|px|fino|madeira|marsala|sauternes|virgin|new|first fill|ex-?bourbon|bourbon|sherry|port|rum|wine|cognac|" +
                "french|american|european|mizunara|oak)\\s+)+)(?:casks?|barrels?|butts?|hogsheads?|finish(?:ed)?)\\b",
            RegexOption.IGNORE_CASE,
        )
        private val DISTILLED_IN = Regex("\\bdistilled\\D{0,6}((?:19|20)\\d{2})\\b", RegexOption.IGNORE_CASE)
        private val BOTTLED_IN = Regex("\\bbottled\\D{0,6}((?:19|20)\\d{2})\\b", RegexOption.IGNORE_CASE)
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
            Hint("apricot brandy", Category.Liqueur, "Fruit"),
            Hint("cherry brandy", Category.Liqueur, "Fruit"),
            Hint("barley wine", Category.Malt, "Ale"),
            Hint("sweet vermouth", Category.Wine, "Fortified", "", "Sweet Vermouth"),
            Hint("vermouth rosso", Category.Wine, "Fortified", "", "Sweet Vermouth"),
            Hint("vermouth rouge", Category.Wine, "Fortified", "", "Sweet Vermouth"),
            Hint("dry vermouth", Category.Wine, "Fortified", "", "Dry Vermouth"),
            Hint("vermouth blanc", Category.Wine, "Fortified", "", "Blanc Vermouth"),
            Hint("vermouth bianco", Category.Wine, "Fortified", "", "Blanc Vermouth"),
            Hint("vermouth", Category.Wine, "Fortified"),
            Hint("liqueur", Category.Liqueur),
            Hint("bourbon", Category.Whiskey, "Bourbon", "United States"),
            Hint("rye whiskey", Category.Whiskey, "Rye"),
            Hint("rye whisky", Category.Whiskey, "Rye"),
            Hint("straight rye", Category.Whiskey, "Rye", "United States"),
            Hint("single malt scotch", Category.Whiskey, "Single Malt Scotch", "Scotland"),
            Hint("blended scotch", Category.Whiskey, "Blended Scotch", "Scotland"),
            Hint("scotch", Category.Whiskey, "", "Scotland"),
            Hint("irish whiskey", Category.Whiskey, "Irish Whiskey", "Ireland"),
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
            Hint("apple brandy", Category.Brandy, "Apple Brandy"),
            Hint("fino sherry", Category.Wine, "Fortified", "Spain", "Fino Sherry"),
            Hint("amontillado", Category.Wine, "Fortified", "Spain", "Amontillado Sherry"),
            Hint("oloroso sherry", Category.Wine, "Fortified", "Spain", "Oloroso Sherry"),
            Hint("sherry", Category.Wine, "Fortified", "Spain", "Sherry"),
            Hint("madeira", Category.Wine, "Fortified", "Portugal", "Madeira"),
            Hint("tawny port", Category.Wine, "Fortified", "Portugal", "Port"),
            Hint("ruby port", Category.Wine, "Fortified", "Portugal", "Port"),
            Hint("champagne", Category.Wine, "Sparkling", "France", "Champagne"),
            Hint("prosecco", Category.Wine, "Sparkling", "Italy", "Prosecco"),
            Hint("cava", Category.Wine, "Sparkling", "Spain", "Cava"),
            Hint("triple sec", Category.Liqueur, "Orange"),
            Hint("curacao", Category.Liqueur, "Orange"),
            Hint("amaro", Category.Liqueur, "Amaro", "Italy"),
            Hint("brandy", Category.Brandy),
            Hint("london dry gin", Category.Gin, "London Dry"),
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
            Hint("malt liquor", Category.Malt, "Malt Liquor"),
            Hint("ale", Category.Malt, "Ale"),
            Hint("beer", Category.Malt),
            Hint("wine", Category.Wine),
        )

        // Tequila and rum are told apart by color and aging, and "Bulleit Rye" doesn't say whiskey.
        private fun styleFrom(words: List<String>, category: Category?, country: String): String? = when (category) {
            Category.Whiskey -> when {
                "rye" in words && "bourbon" !in words -> "Rye"
                "single" in words && "malt" in words -> SINGLE_MALTS[country]
                else -> null
            }
            Category.Mezcal -> when {
                "mezcal" in words -> null
                "anejo" in words -> "Añejo Tequila"
                "reposado" in words -> "Reposado Tequila"
                words.any { it in setOf("blanco", "silver", "plata") } -> "Blanco Tequila"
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

        private val SINGLE_MALTS = mapOf(
            "Scotland" to "Single Malt Scotch", "United States" to "American Single Malt", "Ireland" to "Irish Whiskey", "Japan" to "Japanese",
        )

        // Words that describe a bottle more than they name it. Shops and databases add them freely.
        private val DESCRIBING = Fuzzy.tokens(
            "the year years yr yrs yo y o old aged whisky whiskey bourbon kentucky straight tennessee single malt scotch blended irish japanese " +
                "canadian islay speyside highland orkney skye scotland distillery distilled product of rum rhum ron gin vodka tequila mezcal " +
                "cognac brandy no liqueur amaro aperitivo aperitif vermouth italian french mexico de agave bitters handcrafted ml cl",
        ).toSet()
        private val COGNAC_AGE = Regex("\\b(?:v\\.\\s?s\\.\\s?o\\.\\s?p|v\\.\\s?s|x\\.\\s?o)\\b", RegexOption.IGNORE_CASE)
        private val SAME_WORD = mapOf("plata" to "blanco", "silver" to "blanco", "10" to "ten", "plantation" to "planteray", "bib" to "bonded")

        private fun telling(name: String): Set<String> {
            val words = Fuzzy.tokens(name.replace(Regex("bottled[- ]in[- ]bond", RegexOption.IGNORE_CASE), "bonded")
                .replace(Regex("london dry", RegexOption.IGNORE_CASE), " ")
                .replace(COGNAC_AGE) { it.value.replace(".", "") })
            return words.filterNot { it in DESCRIBING }.map { SAME_WORD[it] ?: it }.toSet()
        }

        // "8 ans" and "8 Jahre" are "8 Year Old".
        fun inEnglish(name: String): String = name.replace(FOREIGN_AGE, "$1 Year Old")

        // A percentage, or half of a proof. Everything we read a strength from goes through here.
        fun abvIn(text: String): String {
            PERCENT.find(text)?.let { return it.groupValues[1].replace(',', '.') }
            val proof = PROOF.find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: return ""
            return trimmed(proof / 2)
        }

        fun years(number: String): String = number.trimStart('0').let { if (it == "1") "1 year" else "$it years" }

        fun trimmed(value: Double): String =
            if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

        fun parse(producersCsv: String, bottlesCsv: String = "", labelsCsv: String = "") = BottleNames(
            Csv.table(producersCsv).mapNotNull { row ->
                val category = Category.parse(row["category"]) ?: return@mapNotNull null
                val name = row["producer"]?.trim().orEmpty().ifEmpty { return@mapNotNull null }
                val also = row["also"].orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() }
                Producer(
                    name, (listOf(name) + also).map(Fuzzy::tokens), category,
                    row["style"].orEmpty(), row["country"].orEmpty(), row["region"].orEmpty(), row["type"].orEmpty(),
                    alone = row["alone"] != "no",
                )
            },
            Csv.table(bottlesCsv).mapNotNull { row ->
                fun cell(name: String) = row[name]?.trim().orEmpty()
                val category = Category.parse(cell("category")) ?: return@mapNotNull null
                val also = cell("also").split(';').map { it.trim() }.filter { it.isNotEmpty() }
                Known(
                    Candidate(
                        cell("name"), category, cell("style"), cell("producer"), cell("country"), cell("region"),
                        abv = if (cell("abv").isEmpty()) "" else parseAbv(cell("abv")),
                        details = mapOf(
                            AGE to if (cell("age").isEmpty()) "" else years(cell("age")),
                            BARREL to cell("barrel"),
                            MASH_BILL to cell("mash bill"),
                            TYPE to cell("type"),
                            SERVE_AS to cell("serve as"),
                        ).filterValues { it.isNotEmpty() },
                    ),
                    (also + cell("name")).map(::telling).filter { it.isNotEmpty() },
                    also,
                )
            },
            Labels.parse(labelsCsv),
        )
    }
}

private val BOTTLE_OF = Regex("[\\s,]*\\b(?:bouteille|bottle|botella|bottiglia|flasche)(?:\\s+(?:de|of|di))?[\\s,]*$", RegexOption.IGNORE_CASE)
private val INITIALS = setOf("VS", "VSOP", "XO", "XXO", "IPA", "PX", "DOM", "USA")

// What shops and databases call it, the way it would be on the label: "LICOR 43 ORIGINAL" is
// "Licor 43 Original", and "Bénédictine Benedictine , Bouteille De" is "Bénédictine".
fun tidyShopName(name: String): String {
    val short = name.replace(BOTTLE_OF, "").replace(Regex("\\s+(?=,)"), "").ifBlank { name }
    val words = short.trim().split(Regex("\\s+"))
    // Walla Walla is a place, but the same word with and without its accents is a database being thorough.
    val once = words.filterIndexed { i, word -> i == 0 || word.none { it.isLetter() } || word == words[i - 1] || Fuzzy.plain(word) != Fuzzy.plain(words[i - 1]) }
    // One word in capitals could be how it's written, like FEW.
    val shouting = short.none { it.isLowerCase() } && once.count { w -> w.any { it.isLetter() } } > 1
    return once.joinToString(" ") { if (shouting && it.trim(',', '.') !in INITIALS) it.lowercase().replaceFirstChar(Char::uppercase) else it }
}

// "45%", "45 % vol" and "90 proof" are all 45.
fun parseAbv(text: String): String {
    val number = numberIn(text) ?: return text.trim()
    // Nothing is over 100%, so a bare 107 has to be a proof.
    return BottleNames.trimmed(if (text.contains("proof", ignoreCase = true) || number > 100) number / 2 else number)
}
