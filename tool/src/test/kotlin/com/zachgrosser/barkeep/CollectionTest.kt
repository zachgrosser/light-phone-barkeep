package com.zachgrosser.barkeep

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class CollectionTest {

    private val names = BottleNames.parse(File("src/main/assets/producers.csv").readText())

    // Reading names

    @Test
    fun readsEverythingInAName() {
        val found = names.read("Lagavulin 16 Year Old Single Malt Scotch Whisky 43% 750ml", code = "5000281005409")
        assertEquals("Lagavulin 16 Year Old Single Malt Scotch Whisky", found.name)
        assertEquals(Category.Whiskey, found.category)
        assertEquals("Single malt Scotch", found.style)
        assertEquals("Lagavulin", found.producer)
        assertEquals("Islay", found.region)
        assertEquals("Scotland", found.country)
        assertEquals("16 years", found.age)
        assertEquals("43", found.abv)
        assertEquals("750 ml", found.size)
    }

    @Test
    fun readsNamesFromTheDatabases() {
        fun read(text: String) = names.read(text).let { Triple(it.category, it.style, it.country) }
        assertEquals(Triple(Category.Whiskey, "Bourbon", "United States"), read("Buffalo Trace Kentucky Straight Bourbon Whiskey, 75CL"))
        assertEquals(Triple(Category.Whiskey, "Blended Scotch", "Scotland"), read("Famous Grouse Whisky 40º"))
        assertEquals(Triple(Category.Liqueur, "Amaro", "Italy"), read("Campari Bitter"))
        assertEquals(Triple(Category.Whiskey, "Rye", "United States"), read("Bulleit Rye"))
        assertEquals(Triple(Category.Whiskey, "Irish whiskey", "Ireland"), read("Redbreast 12"))
        assertEquals(Triple(Category.Whiskey, "Blended Scotch", "Scotland"), read("Monkey Shoulder"))
        assertEquals(Triple(Category.Mezcal, "Reposado tequila", "Mexico"), read("Fortaleza Reposado"))
        assertEquals(Triple(Category.Mezcal, "Mezcal", "Mexico"), read("Del Maguey Vida Mezcal"))
        assertEquals(Triple(Category.Bitters, "Aromatic", "Trinidad and Tobago"), read("Angostura Aromatic Bitters"))
        assertEquals(null, names.read("Mystery Bottle").category)
        assertEquals("50", names.read("Rittenhouse Rye 100 Proof").abv)
    }

    @Test
    fun fortifiedWinesKeepTheirType() {
        val carpano = names.read("Carpano Antica Formula")
        assertEquals(listOf(Category.Wine, "Fortified", "Sweet vermouth"), listOf(carpano.category, carpano.style, carpano.type))
        val dolin = names.read("Dolin Dry Vermouth")
        assertEquals(listOf("Fortified", "Dry vermouth"), listOf(dolin.style, dolin.type))
        assertEquals("Dry vermouth", dolin.toBottle("1", Category.Wine, true, 0).kind)
        assertEquals("Sparkling", names.read("Pol Roger Champagne").style)
    }

    // Everything producers.csv says has to be something the pickers offer.
    @Test
    fun producersUseKnownStyles() {
        val odd = Csv.table(File("src/main/assets/producers.csv").readText()).filter { row ->
            val category = Category.parse(row["category"])
            category == null || (row.getValue("type").isNotEmpty() && row["type"] !in WINE_TYPES)
        }
        assertEquals(emptyList(), odd)
    }

    // Quantities

    @Test
    fun openingAndFinishingMoveBottlesAlong() {
        val two = Bottle("1", "Campari", Category.Liqueur, sealed = 2)
        val opened = two.open(1000)
        assertEquals(Triple(1, 1, 1000L), Triple(opened.sealed, opened.opened, opened.openedAt))
        assertEquals("1 open, 1 unopened", stock(opened))
        val done = opened.finish().open(2000).finish()
        assertTrue(done.finished)
        assertTrue(BottleView.Finished.includes(done))
        assertTrue(!BottleView.All.includes(done))
        assertEquals(1, done.buy(3000).sealed)
    }

    @Test
    fun gettingAWishlistBottleStartsWithOne() {
        val wished = Bottle("1", "Pappy", Category.Whiskey, owned = false)
        assertTrue(BottleView.Wishlist.includes(wished))
        assertTrue(BottleView.All.includes(wished.buy(0)))
        assertEquals(1, wished.buy(0).sealed)
    }

    @Test
    fun whiskyCanBeSpelledAnyWay() {
        listOf("Whisky", "whiskey", "Whisk(e)y", "Whiskies").forEach { assertEquals(Category.Whiskey, Category.parse(it)) }
    }

    @Test
    fun aBottleShowsOnlyWhatIsFilledIn() {
        val day = 86_400_000L
        val plain = Bottle("1", "Campari", Category.Liqueur)
        assertEquals(listOf("Unopened" to "1", "Category" to "Liqueurs"), facts(plain, 0))
        val vermouth = Bottle(
            "2", "Punt e Mes", Category.Wine, "Fortified", country = "Italy", region = "Turin", abv = "16", rating = 4,
            details = mapOf(TYPE to "Sweet vermouth", SERVE_AS to "Aperitif"), sealed = 0, opened = 2, openedAt = day,
        )
        assertEquals(
            listOf("Open" to "2, 10 days", "Style" to "Sweet vermouth", "From" to "Turin, Italy", "ABV" to "16%", SERVE_AS to "Aperitif", "Rating" to "4 of 5"),
            facts(vermouth, 11 * day),
        )
        assertEquals("today", facts(vermouth.copy(opened = 1), day).first().second)
        assertEquals("On your wishlist", facts(plain.copy(owned = false), 0).first().first)
        assertEquals("Finished", facts(plain.copy(sealed = 0), 0).first().first)
    }

    // Sorting

    private val some = listOf(
        Bottle("1", "The Botanist", Category.Gin, addedAt = 3, abv = "46"),
        Bottle("2", "Lagavulin 16", Category.Whiskey, addedAt = 1, abv = "43", country = "Scotland", details = mapOf(AGE to "16 years"), sealed = 0, opened = 1, openedAt = 50),
        Bottle("3", "Ardbeg", Category.Whiskey, addedAt = 2, country = "Scotland", sealed = 0, opened = 1, openedAt = 90),
    )

    private fun order(sort: BottleSort) = sortBottles(some, sort, 1).flatMap { it.items }.map { it.id }

    @Test
    fun sorts() {
        assertEquals(listOf("Whisky", "Gin"), sortBottles(some, BottleSort.Category, 0).map { it.title })
        assertEquals(listOf("3", "2", "1"), order(BottleSort.Category))
        assertEquals(listOf("3", "1", "2"), order(BottleSort.Name))
        assertEquals(listOf("1", "3", "2"), order(BottleSort.Newest))
        assertEquals(listOf("2", "3", "1"), order(BottleSort.Oldest))
        assertEquals(listOf("2", "3", "1"), order(BottleSort.OpenLongest))
        assertEquals(listOf("3", "2", "1"), order(BottleSort.Opened))
        assertEquals(listOf("1", "2", "3"), order(BottleSort.Abv))
        assertEquals("2", order(BottleSort.Age).first())
        BottleSort.entries.forEach { assertEquals(3, order(it).toSet().size) }
    }

    @Test
    fun searchesNotesAndCategories() {
        val bottles = some + Bottle("4", "Mystery", Category.Rum, notes = "from Añejo Annie")
        assertEquals(listOf("4"), searchBottles("anejo", bottles).map { it.id })
        assertEquals(setOf("2", "3"), searchBottles("whiskey", bottles).map { it.id }.toSet())
        assertEquals(listOf("2"), searchBottles("lagavuln", bottles).map { it.id })
    }

    @Test
    fun aperitifsAreFoundAcrossCategories() {
        val bottles = some + listOf(
            Bottle("4", "Lillet", Category.Wine, details = mapOf(SERVE_AS to "Aperitif")),
            Bottle("5", "Campari", Category.Liqueur, details = mapOf(SERVE_AS to "Aperitif or digestif")),
        )
        assertEquals(setOf("4", "5"), searchBottles("aperitif", bottles).map { it.id }.toSet())
        assertEquals(listOf("5"), searchBottles("digestif", bottles).map { it.id })
    }

    // CSV

    @Test
    fun exportsAndImportsTheSameThing() {
        val bottles = some + listOf(
            Bottle(
                "4", "Odd, \"one\"", Category.Mezcal, notes = "two\nlines", owned = false,
                details = mapOf("Agave" to "Tobalá", "Gift from" to "Sam"),
            ),
            Bottle("5", "Punt e Mes", Category.Wine, "Fortified", details = mapOf(TYPE to "Sweet vermouth", SERVE_AS to "Aperitif")),
        )
        val result = Csv.merge(bottles, Csv.encode(bottles), { "new" }, 0)
        assertEquals(0, result.added)
        assertEquals(bottles.size, result.bottles.size)
        // openedAt is kept to the day.
        fun plain(b: List<Bottle>) = b.map { it.copy(openedAt = 0, addedAt = 0) }.sortedBy { it.id }
        assertEquals(plain(bottles), plain(Csv.merge(emptyList(), Csv.encode(bottles), { "new" }, 0).bottles))
    }

    @Test
    fun importsASpreadsheet() {
        val csv = "Bottle;Type;Distillery;Proof;Opened;Cask\nRittenhouse;Rye;Heaven Hill;100;1;New oak\n;;;;;\n"
        val rye = Csv.merge(emptyList(), csv, { "x" }, 5).bottles.single()
        assertEquals(Category.Whiskey, rye.category)
        assertEquals("50", rye.abv)
        assertEquals("Heaven Hill", rye.producer)
        assertEquals(mapOf("Cask" to "New oak"), rye.details)
        assertFailsWith<Csv.NoNameColumnException> { Csv.merge(emptyList(), "a,b\n1,2", { "x" }, 0) }
    }

    // Lookups

    @Test
    fun readsTheDatabases() {
        assertEquals(
            Product("Lagavulin 16 ans", "700 g"),
            BarcodeLookup.parseOpenFoodFacts("""{"product":{"product_name":"Lagavulin 16 ans","brands":"Lagavulin","quantity":"700 g"}}"""),
        )
        assertEquals("Greenall's London Dry Gin", BarcodeLookup.parseOpenFoodFacts("""{"product":{"product_name":"London Dry Gin","brands":"Greenall's, G&J"}}""")?.name)
        assertNull(BarcodeLookup.parseOpenFoodFacts("""{"status":0}"""))
        assertNull(BarcodeLookup.parseOpenFoodFacts("<html>"))
        assertEquals("Buffalo Trace", BarcodeLookup.parseUpcItemDb("""{"items":[{"title":"Buffalo Trace","size":"750 ml"}]}""")?.name)
        assertNull(BarcodeLookup.parseUpcItemDb("""{"items":[]}"""))
    }

    // Saving

    @Test
    fun savesAndKeepsAnUnreadableFile() = runBlocking {
        val dir = Files.createTempDirectory("barkeep").toFile()
        val store = BarStore(dir)
        val added = store.add(Candidate("Campari"), Category.Liqueur, owned = true)
        store.update { it.copy(bookmarks = setOf("negroni")) }
        assertEquals("Campari", BarStore(dir).bar().bottles.single().name)
        assertEquals(setOf("negroni"), BarStore(dir).bar().bookmarks)
        store.remove(added.id)
        assertTrue(store.bar().bottles.isEmpty())
        File(dir, "bar.json").writeText("{broken")
        assertEquals(Bar(), store.bar())
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("bar-unreadable") })
        dir.deleteRecursively()
        Unit
    }
}
