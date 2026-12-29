package com.zachgrosser.barkeep

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

// Light Phone III is 1080x1240, Light Flip is 480x640 (dp size is a rough guess).

@Preview(name = "Light Phone III", widthDp = 360, heightDp = 413, showBackground = true, backgroundColor = 0xFF000000)
@Preview(name = "Light Flip", widthDp = 274, heightDp = 366, showBackground = true, backgroundColor = 0xFF000000)
annotation class LightDevicePreviews

private val BOTTLES = listOf(
    Bottle(
        "1", "Lagavulin 16", Category.Whiskey, "Single Malt Scotch", "Lagavulin", "Scotland", "Islay", abv = "43", volume = "750",
        yearPurchased = "2024", rating = 9, nose = "Peat smoke, iodine", details = mapOf(AGE to "16 years"), opened = 1, openedAt = System.currentTimeMillis() - 100 * 86_400_000L, level = 65,
    ),
    Bottle("2", "Buffalo Trace", Category.Whiskey, "Bourbon", "Buffalo Trace", sealed = 2),
    Bottle("3", "Beefeater", Category.Gin, "London Dry"),
    Bottle("4", "Campari", Category.Liqueur, "Amaro"),
    Bottle("5", "Carpano Antica Formula", Category.Wine, "Fortified", details = mapOf(TYPE to "Sweet Vermouth")),
)

private val BOOK = RecipeBook.parse(
    "Name,Category,Metric,Instructions,Glass\n" +
        "Negroni,Gin,\"30 ml gin\n30 ml Campari\n30 ml sweet vermouth\",Stir with ice and strain.,Rocks\n" +
        "Daiquiri,Rum,\"60 ml white rum\n30 ml lime juice\n22.5 ml simple syrup\",Shake and strain.,Coupe\n",
    "Ingredient,Also,Bottle,Matches,Groups\ngin,,Gin,,\ncampari,,Liqueurs,campari,\nsweet vermouth,,Wine,vermouth sweet,\n" +
        "white rum,,Rum,white,\nlime,,,,citrus\n",
)

private val BAR = Bar(BOTTLES, bookmarks = setOf("negroni"))

@LightDevicePreviews
@Composable
private fun HomePreview() = BarTheme { HomeContent(HomeState(24, 61), {}, {}, {}) }

@LightDevicePreviews
@Composable
private fun CollectionPreview() = BarTheme {
    CollectionContent(CollectionState(BottleView.All, loaded = true, bottles = BOTTLES), {}, {}, {}, {}, {}, {})
}

@LightDevicePreviews
@Composable
private fun EmptyCollectionPreview() = BarTheme {
    CollectionContent(CollectionState(BottleView.All, loaded = true), {}, {}, {}, {}, {}, {})
}

@LightDevicePreviews
@Composable
private fun BottlePreview() = BarTheme {
    BottleContent(BOTTLES[0], BOOK.recipes.take(1), {}, {}, {}, {})
}

@LightDevicePreviews
@Composable
private fun EditBottlePreview() = BarTheme {
    EditBottleContent(EditBottleState(true, BOTTLES[0], BOTTLES), BOTTLES[0], {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
}

@LightDevicePreviews
@Composable
private fun AddPreview() = BarTheme { AddContent(false, null, {}, {}, {}, {}) }

@LightDevicePreviews
@Composable
private fun FoundPreview() = BarTheme {
    PreviewContent(
        PreviewState.Ready(Candidate("Lagavulin 16", Category.Whiskey, "Single Malt Scotch", "Lagavulin", "Scotland", "Islay", details = mapOf(AGE to "16 years", BARREL to "Bourbon"))),
        wishlistFirst = false, {}, {}, {}, {}, {}, {},
    )
}

@LightDevicePreviews
@Composable
private fun RecipesPreview() = BarTheme { RecipesContent(RecipesState(RecipeView.All, bar = BAR, book = BOOK), {}, {}, {}, {}, {}) }

@LightDevicePreviews
@Composable
private fun RecipePreview() = BarTheme {
    RecipeContent(BOOK.recipes[0], BOOK, BAR, Units.Metric, {}, {}, {}, {}, {})
}

@LightDevicePreviews
@Composable
private fun SettingsPreview() = BarTheme { SettingsContent(BAR, {}, {}, {}) }

@LightDevicePreviews
@Composable
private fun NumberPreview() = BarTheme { NumberContent(NumberEntry.abv(), "43", {}, {}, {}) }

@LightDevicePreviews
@Composable
private fun RatingPreview() = BarTheme { RatingContent(8, {}, {}, {}, {}) }

@LightDevicePreviews
@Composable
private fun TastingPreview() = BarTheme {
    val words = Flavors.words(BottleField.Nose, Category.Whiskey)
    TastingContent("Nose", "Peat, smoke, ", 13, "", words, {}, {}, {}, {}, {})
}
