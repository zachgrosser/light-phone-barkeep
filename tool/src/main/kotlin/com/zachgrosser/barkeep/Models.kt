package com.zachgrosser.barkeep

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The sections of both the collection and the recipe list, in the order they're shown.
// [extras] are the details only some bottles have, and [styles] the ones offered in the picker.
enum class Category(val title: String, val extras: List<String>, val styles: List<String>, private vararg val also: String) {
    Whiskey(
        "Whisky",
        listOf(AGE, BARREL, MASH_BILL, DISTILLED, BOTTLED),
        listOf(
            "Bourbon", "Rye", "Tennessee", "American Single Malt", "Single Malt Scotch", "Blended Scotch",
            "Irish Whiskey", "Japanese", "Canadian",
        ),
        "whiskey", "whisk(e)y", "whiskies", "bourbon", "rye", "scotch",
    ),
    Rum(
        "Rum",
        listOf(AGE, BARREL, "Still", DISTILLED, BOTTLED),
        listOf(
            "White", "Gold", "Aged", "Dark", "Jamaican", "Demerara", "Overproof", "Agricole", "Spiced",
            "Cachaça",
        ),
        "rhum", "cachaca",
    ),
    Gin(
        "Gin",
        listOf("Botanicals", DISTILLED, BOTTLED),
        listOf("London Dry", "Old Tom", "Plymouth", "Navy Strength", "Contemporary", "Genever", "Sloe"),
    ),
    Vodka("Vodka", listOf("Made from", DISTILLED, BOTTLED), listOf("Potato", "Grain", "Fruit", "Other")),
    Mezcal(
        "Mezcal",
        listOf(AGE, BARREL, "Agave", "Village", DISTILLED, BOTTLED),
        listOf("Mezcal", "Blanco Tequila", "Reposado Tequila", "Añejo Tequila"),
        "tequila", "agave", "tequila & mezcal",
    ),
    Brandy(
        "Brandy",
        listOf(AGE, BARREL, "Grape or fruit", DISTILLED, BOTTLED),
        listOf("Cognac", "Armagnac", "Apple Brandy", "Calvados", "Pisco"),
        "cognac", "armagnac", "pisco",
    ),
    Wine(
        "Wine",
        listOf(TYPE, VINTAGE, "Grape", "Drink by"),
        listOf("Red", "White", "Orange", "Rosé", "Sparkling", "Dessert", "Fortified", "Aromatized"),
        "wines", "vermouth", "sherry", "port", "fortified", "fortified wine", "champagne",
    ),
    Malt("Malt", listOf("Brewed", "Drink by"), listOf("Lager", "Ale", "Stout", "Malt Liquor"), "beer", "malt liquor", "beers"),
    Liqueur(
        "Liqueurs",
        listOf("Flavor", "Base", BOTTLED),
        listOf(
            "Amaro", "Orange", "Maraschino", "Herbal", "Elderflower", "Coffee", "Amaretto", "Cream",
            "Fruit",
        ),
        "liqueur", "amaro", "amari",
    ),
    Bitters("Bitters", listOf("Flavor", BOTTLED), listOf("Aromatic", "Orange", "Creole", "Chocolate", "Celery")),
    Other("Other", listOf(DISTILLED, BOTTLED), listOf("Absinthe", "Pastis", "Aquavit", "Sake"), "absinthe", "pastis", "aquavit", "sake");

    // "Distiller" for spirits.
    val maker: String get() = when (this) {
        Wine -> "Winery"
        Malt -> "Brewery"
        Liqueur, Bitters, Other -> "Maker"
        else -> "Distiller"
    }

    // "single malt scotch" as the picker has it. Anything the owner made up stays as they wrote it.
    fun styled(text: String): String = styles.firstOrNull { it.equals(text.trim(), ignoreCase = true) } ?: text.trim()

    companion object {
        // Alphabetical, with Other at the end.
        val order: Comparator<String> = compareBy({ it == Other.title }, { it })
        val listed: List<Category> get() = entries.sortedWith(compareBy(order) { it.title })

        fun parse(text: String?): Category? {
            val wanted = text?.trim().orEmpty()
            if (wanted.isEmpty()) return null
            return entries.firstOrNull { c ->
                c.title.equals(wanted, ignoreCase = true) || c.name.equals(wanted, ignoreCase = true) ||
                    c.also.any { it.equals(wanted, ignoreCase = true) }
            }
        }
    }
}

const val AGE = "Age"
const val BARREL = "Barrel"
const val MASH_BILL = "Mash bill"
const val DISTILLED = "Distilling year"
const val BOTTLED = "Bottling year"
const val VINTAGE = "Vintage"

// Which fortified or sparkling wine it is, since recipes care: "Sweet Vermouth", "Fino Sherry".
const val TYPE = "Type"

// Any bottle can say when it's for, so a search for "aperitif" finds them across categories.
const val SERVE_AS = "Serve as"
val SERVINGS = listOf("Aperitif", "Digestif", "Aperitif or Digestif")

// The same for the details that have a list to pick from.
fun styledDetail(label: String, value: String): String {
    val known = when (label) {
        TYPE -> WINE_TYPES
        SERVE_AS -> SERVINGS
        else -> emptyList()
    }
    return known.firstOrNull { it.equals(value.trim(), ignoreCase = true) } ?: value.trim()
}

val WINE_TYPES = listOf(
    "Sweet Vermouth", "Dry Vermouth", "Blanc Vermouth", "Fino Sherry", "Amontillado Sherry", "Oloroso Sherry", "Sherry", "Port",
    "Madeira", "Marsala", "Champagne", "Prosecco", "Cava", "Crémant",
)

@Serializable
data class Bottle(
    val id: String,
    val name: String,
    val category: Category,
    val style: String = "",
    val producer: String = "",
    val country: String = "",
    val region: String = "",
    // Percent, without the sign.
    val abv: String = "",
    // Milliliters, without the unit.
    @SerialName("size") val volume: String = "",
    val code: String = "",
    val yearPurchased: String = "",
    // Without the currency, which is a setting.
    val price: String = "",
    val place: String = "",
    // 1 to 10, or 0 for none.
    val rating: Int = 0,
    val nose: String = "",
    val palate: String = "",
    val finish: String = "",
    val notes: String = "",
    // The category's extras and anything the owner adds, by label.
    val details: Map<String, String> = emptyMap(),
    // How many are unopened and how many are open. Both 0 means it's finished.
    val sealed: Int = 1,
    val opened: Int = 0,
    val openedAt: Long = 0,
    // How full the open one is, in percent. With several open it's the one opened last.
    val level: Int = 100,
    // When the last one was finished. 0 from before 0.4.1.
    val finishedAt: Long = 0,
    // The owner had it once and that was enough.
    val dontBuyAgain: Boolean = false,
    // false means it's on the wishlist.
    val owned: Boolean = true,
    val addedAt: Long = 0,
    val viewedAt: Long = 0,
) {
    // What to call it in a list: "Sweet vermouth" says more than "Fortified".
    val kind: String get() = details[TYPE] ?: style
    val inStock: Boolean get() = owned && sealed + opened > 0
    val finished: Boolean get() = owned && sealed + opened == 0
    val age: Double? get() = details[AGE]?.let(::numberIn)

    fun open(now: Long) = if (sealed == 0) this else copy(sealed = sealed - 1, opened = opened + 1, openedAt = now, level = 100)

    // Turning the dial, 5% at a time. The first turn down opens a bottle, and turning straight
    // back up closes it again, in case it was a bump.
    fun pour(steps: Int, now: Long): Bottle {
        if (!inStock) return this
        val open = if (opened == 0) (if (steps < 0) open(now) else return this) else this
        val level = (open.level + steps * LEVEL_STEP).coerceIn(0, 100)
        val closed = steps > 0 && level == 100 && open.level < 100 && opened == 1 && now - openedAt < JUST_OPENED
        return if (closed) copy(sealed = sealed + 1, opened = 0, openedAt = 0, level = 100) else open.copy(level = level)
    }

    fun finish() = when {
        opened > 1 -> copy(opened = opened - 1, level = 100)
        opened == 1 -> copy(opened = 0, openedAt = 0, level = 100)
        else -> this
    }

    fun buy(now: Long) = copy(
        owned = true,
        sealed = if (owned) sealed + 1 else 1,
        opened = if (owned) opened else 0,
        dontBuyAgain = false,
        yearPurchased = yearPurchased.ifEmpty { yearAt(now) },
    )
}

const val LEVEL_STEP = 5
private const val JUST_OPENED = 2 * 60_000L

fun yearAt(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).year.toString()

private val NUMBER = Regex("\\d+(?:[.,]\\d+)?")

fun numberIn(text: String): Double? = NUMBER.find(text)?.value?.replace(',', '.')?.toDoubleOrNull()

private val LEADING_ARTICLE = Regex("^(the|a|an)\\s+", RegexOption.IGNORE_CASE)

fun sortKey(name: String): String = Fuzzy.plain(name.trim().replace(LEADING_ARTICLE, ""))

fun bottles(n: Int) = if (n == 1) "1 bottle" else "$n bottles"

// "1 open, 2 unopened"
fun stock(bottle: Bottle): String = when {
    !bottle.owned -> "On your wishlist"
    bottle.finished -> "Finished"
    bottle.opened > 0 && bottle.sealed > 0 -> "${bottle.opened} open, ${bottle.sealed} unopened"
    else -> listOfNotNull(
        when (bottle.opened) { 0 -> null; 1 -> "Open"; else -> "${bottle.opened} open" },
        when (bottle.sealed) { 0 -> null; 1 -> "Unopened"; else -> "${bottle.sealed} unopened" },
    ).joinToString(", ")
}

fun openFor(openedAt: Long, now: Long): String {
    val days = ((now - openedAt) / 86_400_000L).toInt()
    return when {
        openedAt <= 0 -> ""
        days < 1 -> "opened today"
        days == 1 -> "open 1 day"
        days < 60 -> "open $days days"
        days < 730 -> "open ${days / 30} months"
        else -> "open ${days / 365} years"
    }
}

// The same thing already in the collection: the barcode, or the name in the same category.
fun findSame(bottles: List<Bottle>, name: String, category: Category?, code: String): Bottle? =
    bottles.firstOrNull { code.isNotEmpty() && it.code == code }
        ?: bottles.firstOrNull { sortKey(it.name) == sortKey(name) && (category == null || it.category == category) }

// Tasting notes as they're shown and saved: without the comma left ready for the next word.
fun tidyNotes(text: String): String = text.trimEnd { it == ',' || it.isWhitespace() }

// Brings what an older version saved up to date. 0.1.0 rated out of 5, kept volumes and prices as
// they were typed, wrote styles in lowercase and could name a bottle "Lagavulin 8 ans".
fun Bottle.updated(): Bottle {
    return copy(
        name = BottleNames.inEnglish(name),
        style = category.styled(style),
        rating = (rating * 2).coerceAtMost(10),
        volume = parseVolume(volume),
        price = parsePrice(price),
        details = details.mapValues { (label, value) -> styledDetail(label, value) },
    )
}
