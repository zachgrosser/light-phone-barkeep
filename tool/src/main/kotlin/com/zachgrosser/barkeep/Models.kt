package com.zachgrosser.barkeep

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

// The sections of both the collection and the recipe list, in the order they're shown.
// [extras] are the details only some bottles have, and [styles] the ones offered in the picker.
enum class Category(val title: String, val extras: List<String>, val styles: List<String>, private vararg val also: String) {
    Whiskey(
        "Whisky",
        listOf(AGE, BARREL, "Mash bill", "Cask strength"),
        listOf(
            "Bourbon", "Rye", "Tennessee", "American single malt", "Single malt Scotch", "Blended Scotch",
            "Irish whiskey", "Japanese", "Canadian",
        ),
        "whiskey", "whisk(e)y", "whiskies", "bourbon", "rye", "scotch",
    ),
    Rum(
        "Rum",
        listOf(AGE, BARREL, "Still"),
        listOf(
            "White", "Gold", "Aged", "Dark", "Jamaican", "Demerara", "Overproof", "Agricole", "Spiced",
            "Cachaça",
        ),
        "rhum", "cachaca",
    ),
    Gin("Gin", listOf("Botanicals"), listOf("London dry", "Old Tom", "Plymouth", "Navy strength", "Contemporary", "Genever", "Sloe")),
    Vodka("Vodka", listOf("Made from"), listOf("Potato", "Grain", "Fruit", "Other")),
    Mezcal(
        "Mezcal",
        listOf(AGE, BARREL, "Agave", "Village"),
        listOf("Mezcal", "Blanco tequila", "Reposado tequila", "Añejo tequila"),
        "tequila", "agave", "tequila & mezcal",
    ),
    Brandy(
        "Brandy",
        listOf(AGE, BARREL, "Grape or fruit"),
        listOf("Cognac", "Armagnac", "Apple brandy", "Calvados", "Pisco"),
        "cognac", "armagnac", "pisco",
    ),
    Wine(
        "Wine",
        listOf(TYPE, "Vintage", "Grape", "Drink by"),
        listOf("Red", "White", "Orange", "Rosé", "Sparkling", "Dessert", "Fortified", "Aromatized"),
        "wines", "vermouth", "sherry", "port", "fortified", "fortified wine", "champagne",
    ),
    Malt("Malt", listOf("Brewed", "Drink by"), listOf("Lager", "Ale", "Stout", "Malt liquor"), "beer", "malt liquor", "beers"),
    Liqueur(
        "Liqueurs",
        listOf("Flavor", "Base"),
        listOf(
            "Amaro", "Orange", "Maraschino", "Herbal", "Elderflower", "Coffee", "Amaretto", "Cream",
            "Fruit",
        ),
        "liqueur", "amaro", "amari",
    ),
    Bitters("Bitters", listOf("Flavor"), listOf("Aromatic", "Orange", "Creole", "Chocolate", "Celery")),
    Other("Other", emptyList(), listOf("Absinthe", "Pastis", "Aquavit", "Sake"), "absinthe", "pastis", "aquavit", "sake");

    // "Distiller" for spirits.
    val maker: String get() = when (this) {
        Wine -> "Winery"
        Malt -> "Brewery"
        Liqueur, Bitters, Other -> "Maker"
        else -> "Distiller"
    }

    companion object {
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

// Which fortified or sparkling wine it is, since recipes care: "Sweet vermouth", "Fino sherry".
const val TYPE = "Type"

// Any bottle can say when it's for, so a search for "aperitif" finds them across categories.
const val SERVE_AS = "Serve as"
val SERVINGS = listOf("Aperitif", "Digestif", "Aperitif or digestif")

val WINE_TYPES = listOf(
    "Sweet vermouth", "Dry vermouth", "Blanc vermouth", "Fino sherry", "Amontillado sherry", "Oloroso sherry", "Port",
    "Madeira", "Champagne", "Prosecco", "Cava", "Crémant",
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
    val size: String = "",
    val code: String = "",
    val yearPurchased: String = "",
    val price: String = "",
    val place: String = "",
    // 1 to 5, or 0 for none.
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

    fun open(now: Long) = if (sealed == 0) this else copy(sealed = sealed - 1, opened = opened + 1, openedAt = now)

    fun finish() = when {
        opened > 1 -> copy(opened = opened - 1)
        opened == 1 -> copy(opened = 0, openedAt = 0)
        else -> this
    }

    fun buy(now: Long) = copy(
        owned = true,
        sealed = if (owned) sealed + 1 else 1,
        opened = if (owned) opened else 0,
        yearPurchased = yearPurchased.ifEmpty { yearAt(now) },
    )
}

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
