package com.zachgrosser.barkeep

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecipesTest {

    private val recipes = File("src/main/assets/recipes.csv").readText()
    private val ingredients = File("src/main/assets/ingredients.csv").readText()
    private val kinds = RecipeBook.parseKinds(ingredients)
    private val real = RecipeBook.parse(recipes, ingredients)

    private fun book(vararg rows: Pair<String, String>) = RecipeBook(
        rows.map { (name, lines) -> Recipe(name, Category.Other, mapOf(Units.Imperial to lines.split('|'))) },
        kinds,
    )

    private fun bottle(name: String, category: Category, style: String = "", type: String = "", sealed: Int = 1) =
        Bottle(name, name, category, style, sealed = sealed, details = if (type.isEmpty()) emptyMap() else mapOf(TYPE to type))

    // What ships with the app

    @Test
    fun everyRowOfTheRecipesIsRead() {
        val rows = Csv.table(recipes)
        assertEquals(rows.map { it["name"] }, real.recipes.map { it.name })
        rows.forEach { assertTrue(Regex("\\d{4}-\\d{2}-\\d{2}").matches(it.getValue("added")), "${it["name"]} needs an Added date") }
    }

    @Test
    fun everyIngredientInTheRecipesIsKnown() {
        val unknown = real.recipes.flatMap { r -> r.ingredients.filter { real.kindsOf(it).isEmpty() }.map { "${r.name}: ${it.name}" } }
        assertEquals(emptyList(), unknown, "Add these to ingredients.csv")
    }

    @Test
    fun everyBottleColumnIsACategory() {
        Csv.table(ingredients).forEach { row ->
            val named = row.getValue("bottle").split(';').map { it.trim() }.filter { it.isNotEmpty() }
            named.forEach { assertNotNull(Category.parse(it), "${row["ingredient"]}: $it") }
        }
    }

    // The owner's own

    @Test
    fun readsARecipeSomebodyTyped() {
        val own = OwnRecipe("1", "Negroni", ingredients = "- 1 oz gin\n\n• 1 oz Campari\n1 oz sweet vermouth", instructions = "Stir")
        val recipe = real.read(own)
        assertEquals("Gin", recipe.section)
        assertEquals(listOf("1 oz gin", "1 oz Campari", "1 oz sweet vermouth"), recipe.written[Units.Imperial])
        assertEquals("30 ml gin", recipe.lines(Units.Metric).first().second)
        assertEquals("Sparkling" to Category.Wine, real.read(own.copy(heading = "Sparkling")).let { it.section to it.category })
        assertEquals(listOf("60 ml rum", "22.5 ml lime juice"), ingredientLines("60 ml rum, 22,5 ml lime juice"))
    }

    @Test
    fun ownRecipesSitNextToTheOnesInTheApp() {
        val own = OwnRecipe("1", "Negroni", ingredients = "60 ml gin")
        val both = real.with(listOf(own, OwnRecipe("2", "Only a name")))
        assertEquals(real.recipes.size + 2, both.recipes.size)
        assertEquals(2, both.recipes.filter { it.name == "Negroni" }.map { it.key }.distinct().size)
        assertEquals(listOf("Negroni", "Only a name"), both.view(RecipeView.Own, emptyList(), emptySet()).map { it.name })
        // Nothing to make yet.
        assertFalse(both.view(RecipeView.CanMake, emptyList(), emptySet()).any { it.name == "Only a name" })
        assertEquals("Other", both.recipes.last().section)
        assertTrue(both.recipes.last().lines(Units.Imperial).isEmpty())
    }

    // Reading ingredient lines

    @Test
    fun readsAmounts() {
        assertEquals(Ingredient(0.75, null, Pour.Oz, "lime juice", "", false), Ingredient.parse("3/4 oz lime juice"))
        assertEquals(Ingredient(1.5, null, Pour.Oz, "gin", "", false), Ingredient.parse("1 1/2 oz. gin"))
        assertEquals(Ingredient(1.5, null, Pour.Oz, "gin", "", false), Ingredient.parse("1½ oz gin"))
        assertEquals(Ingredient(22.5, null, Pour.Ml, "gin", "", false), Ingredient.parse("22.5ml gin".replace("ml", " ml")))
        assertEquals(Ingredient(2.0, 3.0, null, "dashes orange bitters", "", false), Ingredient.parse("2-3 dashes orange bitters"))
        assertEquals(Ingredient(1.0, null, null, "barspoon water", "", true), Ingredient.parse("1 barspoon water (optional)"))
        assertEquals(Ingredient(null, null, null, "soda water", "to top", false), Ingredient.parse("soda water (to top)"))
    }

    @Test
    fun readsAmountsWithoutASpace() {
        assertEquals(Ingredient(30.0, null, Pour.Ml, "gin", "", false), Ingredient.parse("30ml gin"))
        assertEquals(Ingredient(2.0, null, Pour.Oz, "gin", "", false), Ingredient.parse("2oz gin"))
    }

    @Test
    fun namesLeaveOutCountingWords() {
        assertEquals("Angostura bitters", Ingredient.parse("2 dashes Angostura bitters").name)
        assertEquals("sugar cube", Ingredient.parse("1 sugar cube").name)
        assertEquals(listOf("bourbon", "rye"), Ingredient.parse("2 oz bourbon or rye").choices)
    }

    // Units

    private fun shown(units: Units, vararg lines: String): List<String> {
        val parsed = lines.map(Ingredient::parse)
        return parsed.map { it.show(units, partSize(parsed)) }
    }

    @Test
    fun convertsUnits() {
        val daiquiri = arrayOf("2 oz white rum", "1 oz lime juice", "3/4 oz simple syrup")
        assertEquals(listOf("60 ml white rum", "30 ml lime juice", "22.5 ml simple syrup"), shown(Units.Metric, *daiquiri))
        assertEquals(listOf("2 oz white rum", "1 oz lime juice", "¾ oz simple syrup"), shown(Units.Imperial, *daiquiri))
        assertEquals(listOf("2 parts white rum", "1 part lime juice", "¾ part simple syrup"), shown(Units.Parts, *daiquiri))
    }

    @Test
    fun showsWhatWasWrittenAndConvertsTheRest() {
        val recipe = Recipe(
            "Daiquiri", Category.Rum,
            mapOf(Units.Parts to listOf("8 parts white rum", "3 parts lime juice"), Units.Metric to listOf("60 ml white rum", "22 ml lime juice")),
        )
        fun lines(units: Units) = recipe.lines(units).map { it.second }
        assertEquals(listOf("60 ml white rum", "22 ml lime juice"), lines(Units.Metric))
        assertEquals(listOf("8 parts white rum", "3 parts lime juice"), lines(Units.Parts))
        assertEquals(listOf("2 oz white rum", "¾ oz lime juice"), lines(Units.Imperial))
    }

    // The three lists have to be the same drink.
    @Test
    fun everyColumnOfARecipeHasTheSameIngredients() {
        real.recipes.forEach { r ->
            val names = r.written.values.map { lines -> lines.map { Ingredient.parse(it).name.lowercase() } }.distinct()
            assertEquals(1, names.size, "${r.name}: $names")
        }
    }

    @Test
    fun partsUseTheSimplestRatio() {
        assertEquals(listOf("1 part gin", "1 part Campari"), shown(Units.Parts, "3/4 oz gin", "3/4 oz Campari"))
        assertEquals(listOf("5 parts gin", "1 part dry vermouth"), shown(Units.Parts, "2 1/2 oz gin", "1/2 oz dry vermouth"))
        assertEquals(listOf("2 parts gin", "1 part lemon juice"), shown(Units.Parts, "50 ml gin", "25 ml lemon juice"))
    }

    @Test
    fun leavesCountsAlone() {
        assertEquals(
            listOf("60 ml rye", "1 dash Angostura bitters", "1 sugar cube", "8 mint leaves", "soda water"),
            shown(Units.Metric, "2 oz rye", "1 dash Angostura bitters", "1 sugar cube", "8 mint leaves", "soda water"),
        )
    }

    @Test
    fun splitsLinesIntoIngredientAndAmount() {
        mapOf(
            "60 ml white rum" to ("white rum" to "60 ml"),
            "22.5ml lime juice" to ("lime juice" to "22.5 ml"),
            "1 1/2 oz. gin" to ("gin" to "1 1/2 oz."),
            "¾ oz simple syrup" to ("simple syrup" to "¾ oz"),
            "3 parts white rum" to ("white rum" to "3"),
            "2 dashes Angostura bitters" to ("Angostura bitters" to "2 dashes"),
            "2–3 dashes orange bitters" to ("orange bitters" to "2–3 dashes"),
            "2 to 3 dashes orange bitters" to ("orange bitters" to "2 to 3 dashes"),
            "1 slice of orange" to ("orange" to "1 slice"),
            "1 sugar cube" to ("sugar cube" to "1"),
            "8 mint leaves" to ("mint leaves" to "8"),
            "1 barspoon water (optional)" to ("water (optional)" to "1 barspoon"),
            "soda water (to top)" to ("soda water" to "to top"),
            "tonic" to ("tonic" to ""),
        ).forEach { (line, sides) -> assertEquals(sides, columns(line), line) }
    }

    // Matching bottles

    @Test
    fun theMostSpecificKindWins() {
        val book = book()
        assertEquals("orange bitters", book.kindOf("orange bitters")?.name)
        assertEquals("orange", book.kindOf("fresh orange juice")?.name)
        assertEquals("ginger beer", book.kindOf("ginger beer")?.name)
        assertEquals("sweet vermouth", book.kindOf("sweet vermouth")?.name)
        assertEquals("peychauds bitters", book.kindOf("Peychaud’s bitters")?.name)
        assertNull(book.kindOf("unobtainium"))
    }

    @Test
    fun bottlesFitWhatTheyShould() {
        fun fits(line: String, bottle: Bottle) = book().bottlesFor(Ingredient.parse(line), listOf(bottle)).isNotEmpty()
        val sweet = bottle("Carpano Antica Formula", Category.Wine, "Fortified", "Sweet Vermouth")
        assertTrue(fits("1 oz sweet vermouth", sweet))
        assertFalse(fits("1 oz dry vermouth", sweet))
        assertFalse(fits("5 oz red wine", sweet))
        assertTrue(fits("1 oz fino sherry", bottle("Tio Pepe", Category.Wine, "Fortified", "Fino sherry")))
        assertTrue(fits("top champagne", bottle("Pol Roger", Category.Wine, "Sparkling", "Champagne")))
        val tequila = bottle("Fortaleza", Category.Mezcal, "Blanco tequila")
        val mezcal = bottle("Del Maguey Vida", Category.Mezcal, "Mezcal")
        assertTrue(fits("2 oz tequila", tequila))
        assertFalse(fits("2 oz mezcal", tequila))
        assertTrue(fits("2 oz mezcal", mezcal))
        assertFalse(fits("2 oz tequila", mezcal))
        assertTrue(fits("2 oz bourbon or rye", bottle("Rittenhouse", Category.Whiskey, "Rye")))
        assertFalse(fits("2 oz bourbon", bottle("Lagavulin 16", Category.Whiskey, "Single malt Scotch")))
        assertTrue(fits("2 oz gin", bottle("Beefeater", Category.Gin, "London Dry")))
        assertFalse(fits("2 oz gin", bottle("Plymouth Sloe", Category.Gin, "Sloe")))
        assertTrue(fits("1 oz Campari", bottle("Campari", Category.Liqueur, "Amaro")))
    }

    @Test
    fun canMakeNeedsEveryBottleInStock() {
        val gin = bottle("Beefeater", Category.Gin)
        val campari = bottle("Campari", Category.Liqueur)
        val vermouth = bottle("Punt e Mes", Category.Wine, "Fortified", "Sweet Vermouth")
        fun names(view: RecipeView, vararg bottles: Bottle) = real.view(view, bottles.toList(), emptySet()).map { it.name }
        assertTrue("Negroni" in names(RecipeView.CanMake, gin, campari, vermouth))
        assertTrue("Negroni" in names(RecipeView.OneShort, gin, campari))
        assertTrue("Negroni" in names(RecipeView.OneShort, gin, campari, vermouth.copy(sealed = 0)))
        assertTrue("Negroni" in names(RecipeView.OneShort, gin, campari, vermouth.copy(owned = false)))
    }

    @Test
    fun aBottleListsItsCocktails() {
        assertEquals(listOf("Boulevardier", "Negroni"), real.recipesWith(bottle("Campari", Category.Liqueur, "Amaro")).map { it.name })
    }

    // Searching

    @Test
    fun citrusFindsEveryCitrusFruitAndNothingElse() {
        val book = book(
            "A" to "1 oz lemon juice", "B" to "1 oz lime juice", "C" to "1 oz grapefruit juice", "D" to "1 oz orange juice",
            "E" to "2 dashes orange bitters", "F" to "1 oz Cointreau", "G" to "1 oz grenadine",
        )
        assertEquals(listOf("A", "B", "C", "D"), book.search("citrus").map { it.name })
        assertEquals(listOf("A", "B", "C", "D"), book.search("Citris").map { it.name })
    }

    @Test
    fun aStyleOfWineGetsItsOwnHeading() {
        val recipes = RecipeBook.parseRecipes("Name,Category,Imperial\nKir,Wine,5 oz white wine\nBellini,Sparkling,5 oz prosecco\nMartini,Gin,2 oz gin\nPimm's Cup,Other,2 oz Pimm's")
        assertEquals(Category.Wine, recipes.first { it.name == "Bellini" }.category)
        assertEquals(listOf("Gin", "Sparkling", "Wine", "Other"), sortRecipes(recipes, RecipeSort.Category, emptySet(), emptyMap(), 1).map { it.title })
    }

    @Test
    fun recipesHaveHeadingsOfTheirOwn() {
        val titles = sortRecipes(real.recipes, RecipeSort.Category, emptySet(), emptyMap(), 1).map { it.title }
        assertEquals(listOf("Cachaça", "Cognac", "Gin", "Liqueur", "Rum", "Shot", "Sparkling", "Tequila", "Vodka", "Whisky"), titles)
        assertTrue(real.recipes.all { it.section in RECIPE_HEADINGS || it.section in Category.Wine.styles })
        // One the owner writes ends up next to those.
        fun section(line: String) = real.read(OwnRecipe("1", "Mine", ingredients = line)).section
        assertEquals(listOf("Tequila", "Mezcal", "Cognac", "Cachaça", "Liqueur"), listOf("2 oz reposado tequila", "2 oz mezcal", "2 oz cognac", "60 ml cachaca", "1 oz amaretto").map(::section))
    }

    @Test
    fun namedBottlesAreNotJustAnyBottle() {
        fun fits(line: String, bottle: Bottle) = real.bottlesFor(Ingredient.parse(line), listOf(bottle)).isNotEmpty()
        assertFalse(fits("22.5 ml Amaro Nonino", bottle("Campari", Category.Liqueur, "Amaro")))
        assertTrue(fits("22.5 ml Amaro Nonino", bottle("Averna", Category.Liqueur, "Amaro")))
        assertFalse(fits("7.5 ml Lagavulin 16y whisky", bottle("Buffalo Trace", Category.Whiskey, "Bourbon")))
        assertTrue(fits("7.5 ml Lagavulin 16y whisky", bottle("Ardbeg 10", Category.Whiskey, "Single Malt Scotch").copy(region = "Islay")))
        assertFalse(fits("60 ml bourbon", bottle("Glenfiddich 14 Bourbon Barrel Reserve", Category.Whiskey, "Single Malt Scotch")))
        assertFalse(fits("2 dashes Angostura bitters", bottle("Angostura Orange Bitters", Category.Bitters, "Orange")))
        assertTrue(fits("60 ml cachaça", bottle("Leblon", Category.Rum, "Cachaça")))
        assertTrue(fits("7.5 ml crème de framboise", bottle("Chambord", Category.Liqueur, "Fruit")))
    }

    @Test
    fun searchGetsToTheInstructionsLast() {
        assertTrue(real.search("Orange").map { it.name }.containsAll(listOf("Negroni", "Old Fashioned: Classic")))
        val csv = "Name,Category,Imperial,Instructions\nA,Gin,1 oz gin,Garnish with an orange peel\nB,Gin,\"1 oz gin\n1 oz orange juice\",Shake\n"
        assertEquals(listOf("B", "A"), RecipeBook.parse(csv, File("src/main/assets/ingredients.csv").readText()).search("orange").map { it.name })
    }

    @Test
    fun searchesByNameSpiritAndSeveralWords() {
        val book = book("Mule" to "2 oz vodka|4 oz ginger beer", "Martini" to "2 oz gin|1/2 oz dry vermouth", "Gin Gin Mule" to "2 oz gin|1 oz ginger beer|1 oz lime juice")
        assertEquals(setOf("Martini", "Gin Gin Mule"), book.search("gin").map { it.name }.toSet())
        assertEquals(listOf("Gin Gin Mule"), book.search("gin citrus").map { it.name })
        assertTrue(real.search("whiskey").any { it.name.startsWith("Old Fashioned") })
        assertEquals("Negroni", real.search("negrni").first().name)
    }

    @Test
    fun bookmarksAreOnTopAndInTheirUsualPlace() {
        RecipeSort.entries.forEach { sort ->
            val sections = sortRecipes(real.recipes, sort, setOf("negroni"), emptyMap(), 1)
            assertEquals("Bookmarked", sections.first().title)
            assertEquals(listOf("Negroni"), sections.first().items.map { it.name })
            assertEquals(real.recipes.map { it.name }.toSet(), sections.drop(1).flatMap { it.items }.map { it.name }.toSet())
            assertEquals(real.recipes.size + 1, sections.sumOf { it.items.size })
        }
    }

    @Test
    fun badRowsAreLeftOut() {
        val csv = "Name,Category,Imperial\nGood,Gin,1 oz gin\n,Gin,1 oz gin\nNo category,Soup,1 oz gin\nEmpty,Gin,\n"
        assertEquals(listOf("Good"), RecipeBook.parseRecipes(csv).map { it.name })
    }
}
