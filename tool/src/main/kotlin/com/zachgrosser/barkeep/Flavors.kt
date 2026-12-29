package com.zachgrosser.barkeep

// Words to start a tasting note with, the likeliest for each kind of bottle first.
object Flavors {

    private val COMMON = listOf(
        "caramel", "vanilla", "smoke", "stone fruit", "honey", "citrus", "oak", "spice", "dried fruit", "chocolate", "floral", "herbal",
        "nuts", "pepper", "berries", "tropical fruit",
    )

    private val BY_CATEGORY = mapOf(
        Category.Whiskey to listOf("caramel", "vanilla", "smoke", "peat", "oak", "honey", "stone fruit", "dried fruit", "cherry", "orange peel", "apple", "toffee", "malt", "cinnamon", "leather", "tobacco", "dark chocolate", "sea salt", "rye spice", "nuts"),
        Category.Rum to listOf("molasses", "brown sugar", "banana", "pineapple", "vanilla", "caramel", "tropical fruit", "coconut", "baking spice", "grass", "raisin", "oak", "toffee", "orange peel", "funk", "coffee"),
        Category.Gin to listOf("juniper", "lemon", "orange peel", "coriander", "pine", "floral", "cucumber", "rose", "pepper", "cardamom", "lavender", "anise", "herbal", "grapefruit"),
        Category.Vodka to listOf("clean", "creamy", "bread", "pepper", "citrus", "vanilla", "mineral", "grain", "sweet", "earthy"),
        Category.Mezcal to listOf("cooked agave", "smoke", "pepper", "citrus", "grass", "mint", "olive", "earth", "tropical fruit", "vanilla", "caramel", "oak", "floral", "mineral", "honey"),
        Category.Brandy to listOf("grape", "apple", "pear", "apricot", "raisin", "fig", "vanilla", "oak", "orange peel", "floral", "cinnamon", "caramel", "leather", "honey"),
        Category.Wine to listOf("cherry", "blackberry", "plum", "strawberry", "apple", "pear", "lemon", "stone fruit", "floral", "herbal", "vanilla", "oak", "bread", "mineral", "almond", "bitter orange", "wormwood", "raisin"),
        Category.Malt to listOf("malt", "bread", "hops", "citrus", "pine", "caramel", "coffee", "chocolate", "banana", "clove", "tropical fruit", "honey"),
        Category.Liqueur to listOf("bitter orange", "herbal", "gentian", "rhubarb", "mint", "cola", "orange peel", "cherry", "almond", "vanilla", "honey", "floral", "coffee", "chocolate", "anise", "spice"),
        Category.Bitters to listOf("clove", "cinnamon", "gentian", "orange peel", "anise", "cherry", "cardamom", "chocolate", "herbal", "spice"),
        Category.Other to listOf("anise", "fennel", "caraway", "wormwood", "mint", "licorice", "dill", "citrus", "rice", "melon", "herbal"),
    )

    private val FINISH = listOf(
        "long", "medium", "short", "warm", "dry", "sweet", "smooth", "smoky", "spicy", "bitter", "oily", "salty", "tannic", "lingering",
    )

    fun words(field: BottleField, category: Category): List<String> {
        val own = BY_CATEGORY[category].orEmpty()
        return if (field == BottleField.Finish) (FINISH + own.take(8)).distinct() else (own + COMMON).distinct()
    }

    // Puts [word] in at the cursor with a comma and a space after it, and a comma before it when
    // it follows another word. Returns the text and where the cursor goes.
    fun insert(text: String, cursor: Int, word: String): Pair<String, Int> {
        val at = cursor.coerceIn(0, text.length)
        val before = text.take(at)
        val after = text.drop(at).trimStart(' ', ',')
        val gap = when {
            before.isBlank() || before.endsWith("\n") || before.endsWith(", ") -> ""
            before.last() == ',' || before.last() == '.' -> " "
            before.last() == ' ' -> ""
            else -> ", "
        }
        val added = before + gap + (if (before.isBlank()) capitalized(word) else word) + ", "
        return added + after to added.length
    }
}
