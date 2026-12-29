package com.zachgrosser.barkeep

import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class CollectionTest {

    private val names = BottleNames.parse(File("src/main/assets/producers.csv").readText(), File("src/main/assets/bottles.csv").readText(), File("src/main/assets/labels.csv").readText())

    // Reading names

    @Test
    fun readsEverythingInAName() {
        val found = names.read("Lagavulin 16 Year Old Single Malt Scotch Whisky 43% 750ml", code = "5000281005409")
        assertEquals("Lagavulin 16 Year Old", found.name)
        assertEquals(Category.Whiskey, found.category)
        assertEquals("Single Malt Scotch", found.style)
        assertEquals("Lagavulin", found.producer)
        assertEquals("Islay", found.region)
        assertEquals("Scotland", found.country)
        assertEquals("16 years", found.details[AGE])
        assertEquals("43", found.abv)
        assertEquals("750", found.volume)
    }

    @Test
    fun readsNamesFromTheDatabases() {
        fun read(text: String) = names.read(text).let { Triple(it.category, it.style, it.country) }
        assertEquals(Triple(Category.Whiskey, "Bourbon", "United States"), read("Buffalo Trace Kentucky Straight Bourbon Whiskey, 75CL"))
        assertEquals(Triple(Category.Whiskey, "Blended Scotch", "Scotland"), read("Famous Grouse Whisky 40º"))
        assertEquals(Triple(Category.Liqueur, "Amaro", "Italy"), read("Campari Bitter"))
        assertEquals(Triple(Category.Whiskey, "Rye", "United States"), read("Bulleit Rye"))
        assertEquals(Triple(Category.Whiskey, "Irish Whiskey", "Ireland"), read("Redbreast 12"))
        assertEquals(Triple(Category.Whiskey, "Blended Scotch", "Scotland"), read("Monkey Shoulder"))
        assertEquals(Triple(Category.Mezcal, "Reposado Tequila", "Mexico"), read("Fortaleza Reposado"))
        assertEquals(Triple(Category.Mezcal, "Mezcal", "Mexico"), read("Del Maguey Vida Mezcal"))
        assertEquals(Triple(Category.Bitters, "Aromatic", "Trinidad and Tobago"), read("Angostura Aromatic Bitters"))
        assertEquals(null, names.read("Mystery Bottle").category)
        assertEquals("50", names.read("Rittenhouse Rye 100 Proof").abv)
    }

    @Test
    fun fortifiedWinesKeepTheirType() {
        val carpano = names.read("Carpano Antica Formula")
        assertEquals(listOf(Category.Wine, "Fortified", "Sweet Vermouth"), listOf(carpano.category, carpano.style, carpano.details[TYPE]))
        val dolin = names.read("Dolin Dry Vermouth")
        assertEquals(listOf("Fortified", "Dry Vermouth"), listOf(dolin.style, dolin.details[TYPE]))
        assertEquals("Dry Vermouth", dolin.toBottle("1", Category.Wine, true, 0).kind)
        assertEquals("Sparkling", names.read("Pol Roger Champagne").style)
    }

    // Name to what it should say: category, style, made of, region, country, vintage.
    private fun facts(name: String) = names.read(name).let { c ->
        listOf(c.category?.title.orEmpty(), c.style, Labels.madeOfLabel(c.category)?.let { c.details[it] }.orEmpty(), c.region, c.country, c.details[VINTAGE].orEmpty())
            .joinToString("|")
    }

    @Test
    fun readsWineLabels() {
        mapOf(
            "Ridge Lytton Springs Zinfandel 2021" to "Wine|Red|Zinfandel|California|United States|2021",
            "Domaine Tempier Bandol Rosé 2022" to "Wine|Rosé||Provence|France|2022",
            "William Fèvre Chablis 2020" to "Wine|White|Chardonnay|Burgundy|France|2020",
            "Sancerre Rouge 2019" to "Wine|Red||Loire|France|2019",
            "Cloudy Bay Sauvignon Blanc" to "Wine|White|Sauvignon Blanc|Marlborough|New Zealand|",
            "Marques de Riscal Rioja Reserva 2017" to "Wine|Red|Tempranillo|Rioja|Spain|2017",
            "Veuve Clicquot Brut Rosé" to "Wine|Sparkling||Champagne|France|",
            "Vietti Barolo Castiglione 2018" to "Wine|Red|Nebbiolo|Piedmont|Italy|2018",
            "Gravner Ribolla Gialla Orange Wine" to "Wine|Orange|Ribolla Gialla|||",
            "Chateau Montelena Cabernet Sauvignon 2016" to "Wine|Red|Cabernet Sauvignon|Napa Valley|United States|2016",
            "White Zinfandel" to "Wine|Rosé|Zinfandel|||",
            "Cotes du Rhone Blanc" to "Wine|White||Rhône|France|",
            "Bourgogne Pinot Noir, since 1859" to "Wine|Red|Pinot Noir|Burgundy|France|",
            "Graham's 20 Year Old Tawny Port" to "Wine|Fortified||Douro|Portugal|",
        ).let { all -> assertEquals(all.values.joinToString("\n"), all.keys.joinToString("\n", transform = ::facts)) }
        assertEquals("Port", names.read("Graham's 20 Year Old Tawny Port").details[TYPE])
        assertEquals("Champagne", names.read("Veuve Clicquot").details[TYPE])
    }

    @Test
    fun readsEverythingElsesLabels() {
        mapOf(
            "Islay Mist 10" to "Whisky|Single Malt Scotch||Islay|Scotland|",
            "Unknown Speyside Blended Malt" to "Whisky|Blended Scotch||Speyside|Scotland|",
            "Mystery Highland Single Malt Scotch Whisky" to "Whisky|Single Malt Scotch||Highlands|Scotland|",
            "Benromach Mystery Cask" to "Whisky|Single Malt Scotch||Speyside|Scotland|",
            "Bourbon Barrel Aged Imperial Stout" to "Malt|Stout||||",
            "Rey Campero Tepextate" to "Mezcal|Mezcal|Tepeztate|Oaxaca|Mexico|",
            "Village Espadín from Oaxaca" to "Mezcal||Espadín|Oaxaca|Mexico|",
            "Small Farm Potato Vodka" to "Vodka|Potato|Potato|||",
            "Barbados Pot Still Rum 2009" to "Rum||Pot still||Barbados|",
            "Local Hazy IPA" to "Malt|Ale||||",
            "Orval" to "Malt|Ale|||Belgium|",
            "Crème de Cassis de Dijon" to "Liqueurs|Fruit|Blackcurrant||France|",
            "Some Coffee Liqueur" to "Liqueurs|Coffee|Coffee|||",
            "Black Walnut Bitters" to "Bitters||Walnut|||",
            "Dassai 45 Junmai Daiginjo" to "Other|Sake||Yamaguchi|Japan|",
            "Nardini Grappa" to "Brandy|Grappa|Grape pomace|Veneto|Italy|",
            "Navy Strength Gin" to "Gin|Navy Strength||||",
            "Four Roses" to "Whisky|Bourbon||Kentucky|United States|",
        ).let { all -> assertEquals(all.values.joinToString("\n"), all.keys.joinToString("\n", transform = ::facts)) }
    }

    // A name that only sounds like a wine, or a place.
    @Test
    fun ordinaryWordsDoNotCount() {
        listOf("Mystery Bottle", "Orange Ridge", "Highland Red", "Uncle Zebulon's Moonlight", "Grandma's Port").forEach { assertEquals("", names.read(it).category?.title.orEmpty(), it) }
        assertEquals("Gin", names.read("Domaine Gin aged in Bordeaux casks").category?.title)
        assertEquals("Ginger", names.read("Domaine de Canton").style)
        assertEquals("Whisky", names.read("Macallan 25 Year Old Sherry Oak").category?.title)
        assertEquals("Bitters", names.read("Angostura Cocoa Bitters").category?.title)
        assertEquals("Sangiovese", names.read("Antinori Tignanello 2019").details["Grape"])
    }

    // As the barcode databases have them.
    @Test
    fun tidiesWhatShopsCallThings() {
        fun scanned(name: String) = names.read(names.corrected(tidyShopName(name)))
        mapOf(
            "LICOR 43 ORIGINAL" to "Licor 43", "DOM Bénédictine Benedictine , Bouteille De" to "Bénédictine",
            "Ardberg Wee Beastie" to "Ardbeg Wee Beastie", "Basil Hayden's - Kentucky Straight Bourbon Whiskey" to "Basil Hayden",
            "Cutty Sark Blended Scotch Whisky" to "Cutty Sark", "HENNESSY VSOP COGNAC" to "Hennessy V.S.O.P",
            "FEW Immortal Rye" to "FEW Immortal Rye", "SOME UNKNOWN GIN" to "Some Unknown Gin", "Walla Walla Gin" to "Walla Walla Gin",
        ).forEach { (shop, label) -> assertEquals(label, scanned(shop).name, shop) }
        assertEquals("5 years", scanned("Ardberg Wee Beastie").details[AGE])
        assertEquals("Islay", names.read("Big Peat 15th Anniversary").region)
        assertEquals("Whisky|Rye", names.read("Little Farm Rye").let { "${it.category?.title}|${it.style}" })
        assertEquals("Gin", names.read("Little Farm Rye Gin").category?.title)
    }

    @Test
    fun spellsLabelsRight() {
        assertEquals("Ridge Zinfandel 2021", names.corrected("Ridge Zinfendel 2021"))
        assertEquals("Trimbach Riesling", names.corrected("Trimbach Reisling"))
        // What's right already stays the way it is.
        val right = Csv.table(File("src/main/assets/bottles.csv").readText()).map { it.getValue("name") } +
            Csv.table(File("src/main/assets/producers.csv").readText()).map { it.getValue("producer") } + "Santa Barbara Gin" + "Chianti Classico"
        assertEquals(right, right.map(names::corrected))
    }

    // Everything producers.csv says has to be something the pickers offer.
    @Test
    fun producersUseKnownStyles() {
        val odd = Csv.table(File("src/main/assets/producers.csv").readText()).filter { row ->
            val category = Category.parse(row["category"])
            category == null || (row.getValue("type").isNotEmpty() && row["type"] !in WINE_TYPES)
        }
        assertEquals(emptyList(), odd)
        Csv.table(File("src/main/assets/labels.csv").readText()).forEach { row ->
            assertTrue(Category.parse(row["category"]) != null && row.getValue("type").let { it.isEmpty() || it in WINE_TYPES }, "$row")
            if (row["category"] == "Wine") assertTrue(row.getValue("style").let { it.isEmpty() || it in Category.Wine.styles }, "$row")
        }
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
        assertEquals(emptyList(), facts(plain))
        assertEquals(listOf("Unopened"), stockLines(plain, 0))
        val vermouth = Bottle(
            "2", "Punt e Mes", Category.Wine, "Fortified", country = "Italy", region = "Turin", abv = "16", rating = 8, volume = "750", price = "25",
            details = mapOf(TYPE to "Sweet Vermouth", SERVE_AS to "Aperitif"), sealed = 1, opened = 1, openedAt = day,
        )
        assertEquals(
            listOf("Rating" to "8 of 10", "From" to "Turin, Italy", "ABV" to "16%", SERVE_AS to "Aperitif", "Volume" to "750 ml", "Price" to "$25"),
            facts(vermouth, "USD"),
        )
        assertEquals(listOf("Open 10 days", "1 unopened"), stockLines(vermouth, 11 * day))
        assertEquals(listOf("Opened today", "1 unopened", "Empty"), stockLines(vermouth.copy(level = 0), day))
        assertEquals(listOf("On your wishlist"), stockLines(plain.copy(owned = false), 0))
        assertEquals(listOf("Finished"), stockLines(plain.copy(sealed = 0), 0))
    }

    @Test
    fun theDialPoursAndOpens() {
        val sealed = Bottle("1", "Campari", Category.Liqueur, sealed = 2)
        assertEquals(sealed, sealed.pour(1, 0))
        val poured = sealed.pour(-1, 1000)
        assertEquals(listOf(1, 1, 95), listOf(poured.sealed, poured.opened, poured.level))
        // A bump, turned straight back.
        assertEquals(sealed, poured.pour(1, 2000))
        // Much later that's just a correction.
        assertEquals(1, poured.pour(1, 86_400_000).opened)
        assertEquals(0, poured.pour(-30, 2000).level)
        assertEquals(100, poured.pour(-30, 2000).finish().open(3000).level)
        val wished = sealed.copy(owned = false)
        assertEquals(wished, wished.pour(-1, 0))
    }

    // Numbers

    @Test
    fun readsVolumesAndPrices() {
        mapOf("750 ml" to "750", "75cl" to "750", "0.75 L" to "750", "1.75L" to "1750", "1" to "1000", "700 g" to "700", "25.4 fl oz" to "750", "" to "", "magnum" to "magnum")
            .forEach { (text, ml) -> assertEquals(ml, parseVolume(text), text) }
        mapOf("$89.99" to "89.99", "90" to "90", "90.00" to "90", "1,234.50" to "1234.50", "1.234,5 €" to "1234.50", "CA$ 45" to "45", "90 EUR" to "90", "" to "", "a gift" to "a gift", "about $90, on sale" to "about $90, on sale")
            .forEach { (text, price) -> assertEquals(price, parsePrice(text), text) }
        assertEquals("$1,234.50", showPrice("1234.50", "USD"))
        assertEquals("a gift", showPrice("a gift", "USD"))
        assertEquals("GBP", phoneCurrency(Locale.UK))
        assertEquals("USD", phoneCurrency(Locale.ENGLISH))
    }

    @Test
    fun numberKeys() {
        fun type(entry: NumberEntry, keys: String) = keys.fold("") { text, key -> entry.press(text, key.toString()) }
        assertEquals("43.5", type(NumberEntry.abv(), "43.5"))
        assertEquals("100", type(NumberEntry.abv(), "1000"))
        assertEquals("57.15", type(NumberEntry.abv(), "57.15.9"))
        assertEquals("0.5", type(NumberEntry.abv(), ".5"))
        assertEquals("2024", type(NumberEntry.year("Year"), "20.249"))
        assertEquals("4", NumberEntry.abv().press("43", NumberEntry.DELETE))
        assertEquals("42.2", NumberEntry.abv().turn("43.2", -1))
        assertEquals("750", NumberEntry.volume().turn("", 1))
        assertEquals("700", NumberEntry.volume().turn("750", -1))
        assertEquals("0", NumberEntry.volume().turn("20", -1))
    }

    @Test
    fun tastingWordsGoInAtTheCursor() {
        assertEquals("Caramel, " to 9, Flavors.insert("", 0, "caramel"))
        assertEquals("Caramel, smoke, ", Flavors.insert("Caramel, ", 9, "smoke").first)
        assertEquals("Burnt toast, smoke, ", Flavors.insert("Burnt toast", 11, "smoke").first)
        assertEquals("Caramel, oak, smoke" to 14, Flavors.insert("Caramel, smoke", 9, "oak"))
        assertEquals("Caramel, oak, smoke", Flavors.insert("Caramel, smoke", 7, "oak").first)
        assertEquals("Caramel, smoke", tidyNotes("Caramel, smoke, "))
    }

    // The bottles we know

    @Test
    fun fillsInWhatWeKnow() {
        val eight = names.read("Lagavulin 8 ans", volume = "700 g")
        assertEquals(listOf("Lagavulin 8 Year Old", "48", "700", "8 years"), listOf(eight.name, eight.abv, eight.volume, eight.details[AGE]))
        val trace = names.read("Buffalo Trace Kentucky Straight Bourbon Whiskey, 75CL")
        assertEquals(listOf("Buffalo Trace", "45", "750"), listOf(trace.name, trace.abv, trace.volume))
        assertEquals("70% corn, 16% wheat, 14% malted barley", names.read("Makers Mark").details[MASH_BILL])
        assertEquals("50", names.read("Rittenhouse Straight Rye Whisky Bottled in Bond 100 Proof").abv)
        // What's on the label wins.
        assertEquals("40", names.read("Beefeater London Dry Gin 40% 70cl").abv)
        assertEquals("40", names.read("Beefeater", abv = "40").abv)
    }

    @Test
    fun aDifferentBottleIsNotFilledIn() {
        val twelve = names.read("Lagavulin 12 Year Old")
        assertEquals(listOf("Lagavulin 12 Year Old", "", "Islay"), listOf(twelve.name, twelve.abv, twelve.region))
        assertEquals("", names.read("Woodford Reserve Master's Collection").abv)
        assertEquals("Woodford Reserve Double Oaked", names.read("Woodford Reserve Double Oaked Bourbon").name)
        assertEquals("Rye", names.read("Woodford Reserve Rye Whiskey").style)
    }

    @Test
    fun readsWhatElseIsInAName() {
        val cask = names.read("Glenallachie Oloroso Sherry Cask Finish, distilled 2008, bottled in 2021, 58.5%")
        assertEquals(mapOf(BARREL to "Oloroso sherry", DISTILLED to "2008", BOTTLED to "2021"), cask.details)
        assertEquals("58.5", cask.abv)
        listOf("Glen 10 ans d'âge", "Glen 10 Jahre", "Glen 10 años", "Glen 10 jaar oud").forEach { assertEquals("Glen 10 Year Old", BottleNames.inEnglish(it)) }
    }

    @Test
    fun proofBecomesAbv() {
        assertEquals("50", BottleNames.abvIn("Old Forester 100 Proof"))
        assertEquals("45.2", BottleNames.abvIn("90.4 proof"))
        assertEquals("53.5", parseAbv("107"))
        assertEquals("43", parseAbv("43%"))
        assertEquals("45", BarcodeLookup.parseUpcItemDb("""{"items":[{"title":"Some Bourbon","description":"Rich, at 90 proof"}]}""")?.abv)
        assertEquals("45", BarcodeLookup.parseOpenFoodFacts("""{"product":{"product_name":"X","nutriments":{"alcohol":90,"alcohol_unit":"proof"}}}""")?.abv)
    }

    @Test
    fun suggestsWhateverTheSpelling() {
        fun first(text: String) = names.suggest(text).firstOrNull()?.name
        assertEquals("Lagavulin 8 Year Old", first("lagavuln 8"))
        assertEquals("Buffalo Trace", first("bufalo trace"))
        assertEquals("Fernet-Branca", first("fernet brnca"))
        assertTrue(names.suggest("woodford").map { it.name }.containsAll(listOf("Woodford Reserve", "Woodford Reserve Rye")))
        assertEquals(emptyList(), names.suggest("Uncle Zebulon's Moonshine"))
        assertEquals("Lagavulin 12", names.corrected("Lagavuln 12"))
        assertEquals("Uncle Zebulon", names.corrected("Uncle Zebulon"))
    }

    @Test
    fun theBottleListIsTidy() {
        val rows = Csv.table(File("src/main/assets/bottles.csv").readText())
        assertEquals(rows.size, rows.distinctBy { it["name"] }.size)
        rows.forEach { row ->
            val name = row.getValue("name")
            val abv = row.getValue("abv")
            assertTrue(Category.parse(row["category"]) != null, name)
            assertTrue(abv.isEmpty() || abv.toDouble() in 10.0..80.0, name)
            assertTrue(row.getValue("type").let { it.isEmpty() || it in WINE_TYPES }, name)
            assertTrue(row.getValue("serve as").let { it.isEmpty() || it in SERVINGS }, name)
            // Reading a name from the list finds that row and not a neighbor.
            assertEquals(name, names.read(name).name)
        }
    }

    // Sorting

    private val some = listOf(
        Bottle("1", "The Botanist", Category.Gin, addedAt = 3, abv = "46"),
        Bottle("2", "Lagavulin 16", Category.Whiskey, addedAt = 1, abv = "43", country = "Scotland", details = mapOf(AGE to "16 years"), sealed = 0, opened = 1, openedAt = 50),
        Bottle("3", "Ardbeg", Category.Whiskey, addedAt = 2, country = "Scotland", sealed = 0, opened = 1, openedAt = 90),
    )

    private fun order(sort: BottleSort) = sortBottles(some, sort, 1).flatMap { it.items }.map { it.id }

    @Test
    fun almostOutStartsWithWhatToBuy() {
        fun open(id: String, level: Int, sealed: Int = 0) = Bottle(id, id, Category.Gin, sealed = sealed, opened = 1, openedAt = 1, level = level)
        val shelf = listOf(open("half", 50), open("spare", 5, sealed = 1), open("low", 10), Bottle("new", "new", Category.Gin), open("full", 100))
        val sections = sortBottles(shelf, BottleSort.AlmostOut, 1).map { s -> s.title to s.items.map { it.id } }
        assertEquals(listOf(null to listOf("low", "half", "full"), "You have another" to listOf("spare"), "Not open" to listOf("new")), sections)
    }

    @Test
    fun almostOutHasWhatIsFinishedOnTop() {
        fun gone(id: String, at: Long, name: String = id) = Bottle(id, name, Category.Gin, sealed = 0, finishedAt = at)
        val all = listOf(gone("before", 1), gone("lately", 9), gone("replaced", 5, "Fords"), Bottle("2", "Fords", Category.Gin), Bottle("1", "Low", Category.Gin, sealed = 0, opened = 1, level = 5))
        fun shown(view: BottleView, sort: BottleSort) = CollectionState(view, true, all, sort).shown.map { s -> s.title to s.items.map { it.id } }
        assertEquals(listOf("Finished" to listOf("lately", "before"), "Open" to listOf("1"), "You have another" to listOf("replaced"), "Not open" to listOf("2")), shown(BottleView.All, BottleSort.AlmostOut))
        assertEquals(listOf(null to listOf("2", "1")), shown(BottleView.All, BottleSort.Name))
        assertEquals(listOf(null to listOf("1")), shown(BottleView.Open, BottleSort.AlmostOut))
    }

    @Test
    fun dontBuyAgainStaysOnTheList() {
        val had = Bottle("1", "Malort", Category.Liqueur, sealed = 0, dontBuyAgain = true)
        val all = listOf(had, Bottle("2", "Campari", Category.Liqueur, sealed = 0))
        val shown = CollectionState(BottleView.All, true, all, BottleSort.AlmostOut).shown
        assertEquals(listOf("Finished" to "Campari", DONT_BUY to "Malort"), shown.map { it.title to it.items.single().name })
        assertEquals(2, CollectionState(BottleView.Finished, true, all).shown.sumOf { it.items.size })
        // Buying it anyway is a change of mind.
        assertEquals(false, had.buy(0).dontBuyAgain)
        val back = Csv.merge(emptyList(), Csv.encode(all), { "x" }, 0).bottles.associate { it.name to it.dontBuyAgain }
        assertEquals(mapOf("Malort" to true, "Campari" to false), back)
        // A file without the column leaves it alone.
        assertTrue(Csv.merge(listOf(had), "id,name\n1,Malort", { "x" }, 0).bottles.single().dontBuyAgain)
    }

    @Test
    fun remembersWhenABottleWasFinished() = runBlocking {
        val dir = Files.createTempDirectory("barkeep").toFile()
        val store = BarStore(dir)
        val id = store.add(Candidate("Campari"), Category.Liqueur, owned = true).id
        store.edit(id) { it.open(5) }
        assertEquals(0, store.bar().bottles.single().finishedAt)
        store.edit(id) { it.finish() }
        val bottle = store.bar().bottles.single()
        assertTrue(bottle.finishedAt > 0)
        // And through a CSV, to the day.
        val back = Csv.merge(emptyList(), Csv.encode(listOf(bottle)), { "x" }, 0).bottles.single()
        assertTrue(back.finished && bottle.finishedAt - back.finishedAt in 0..90_000_000L)
        dir.deleteRecursively()
        Unit
    }

    @Test
    fun sorts() {
        assertEquals(listOf("Gin", "Whisky"), sortBottles(some, BottleSort.Category, 0).map { it.title })
        assertEquals(listOf("1", "3", "2"), order(BottleSort.Category))
        val every = Category.entries.map { Bottle(it.name, it.name, it) }
        val titles = "Bitters, Brandy, Gin, Liqueurs, Malt, Mezcal, Rum, Vodka, Whisky, Wine, Other"
        assertEquals(titles, sortBottles(every, BottleSort.Category, 0).joinToString { it.title.orEmpty() })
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
            Bottle("5", "Campari", Category.Liqueur, details = mapOf(SERVE_AS to "Aperitif or Digestif")),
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
            Bottle("5", "Punt e Mes", Category.Wine, "Fortified", details = mapOf(TYPE to "Sweet Vermouth", SERVE_AS to "Aperitif")),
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

    @Test
    fun importsRatingsAndLevels() {
        fun one(csv: String) = Csv.merge(emptyList(), csv, { "x" }, 5).bottles.single()
        assertEquals(8, one("Name,Rating\nA,4/5").rating)
        assertEquals(7, one("Name,Rating\nA,7").rating)
        assertEquals("Single Malt Scotch", one("Name,Category,Style\nA,Whisky,single malt scotch").style)
        val open = one("Name,Unopened,Open,Left,Size\nA,0,1,40%,75cl")
        assertEquals(listOf("40", "750"), listOf(open.level.toString(), open.volume))
    }

    // Lookups

    @Test
    fun readsTheDatabases() {
        assertEquals(
            Product("Lagavulin 16 ans", "700 g", "43"),
            BarcodeLookup.parseOpenFoodFacts("""{"product":{"product_name":"Lagavulin 16 ans","brands":"Lagavulin","quantity":"700 g","nutriments":{"alcohol":43,"alcohol_unit":"% vol"}}}"""),
        )
        assertEquals("Greenall's London Dry Gin", BarcodeLookup.parseOpenFoodFacts("""{"product":{"product_name":"London Dry Gin","brands":"Greenall's, G&J"}}""")?.name)
        // Worked out from a photo, and wrong.
        assertEquals("", BarcodeLookup.parseOpenFoodFacts("""{"product":{"product_name":"Buffalo Trace","nutriments":{"alcohol":33.4172661870504}}}""")?.abv)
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
        assertEquals(emptyList(), store.bar().bottles)
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("bar-unreadable") })
        dir.deleteRecursively()
        Unit
    }

    @Test
    fun bringsWhat010SavedUpToDate() = runBlocking {
        val dir = Files.createTempDirectory("barkeep").toFile()
        File(dir, "bar.json").writeText(
            """{"bottles":[{"id":"1","name":"Lagavulin 8 ans","category":"Whiskey","style":"Single malt Scotch","abv":"48","size":"70 cl",
            "price":"$75","rating":4,"nose":"Smoke","details":{"Age":"8 years","Cask strength":"No"},"sealed":0,"opened":1,"openedAt":5}],
            "bookmarks":["negroni"]}""",
        )
        val store = BarStore(dir)
        val bottle = store.bar().bottles.single()
        assertEquals(listOf("Lagavulin 8 Year Old", "Single Malt Scotch", "700", "75"), listOf(bottle.name, bottle.style, bottle.volume, bottle.price))
        assertEquals(8, bottle.rating)
        assertEquals("No", bottle.details["Cask strength"])
        // Only once.
        store.edit("1") { it.copy(nose = "Peat") }
        assertEquals(8, BarStore(dir).bar().bottles.single().rating)
        assertEquals(setOf("negroni"), store.bar().bookmarks)
        dir.deleteRecursively()
        Unit
    }

    @Test
    fun recipesStayOutOfTheCsv() = runBlocking {
        val dir = Files.createTempDirectory("barkeep").toFile()
        val exported = mutableListOf<List<Bottle>>()
        val store = BarStore(dir) { exported += it }
        val own = OwnRecipe("1", "House Sour", ingredients = "60 ml bourbon")
        store.update { it.copy(ownRecipes = listOf(own), bookmarks = setOf(own.key), recipeNotes = mapOf(own.key to "Less sugar")) }
        assertEquals(emptyList(), exported)
        store.update { it.copy(bottles = listOf(Bottle("1", "Campari", Category.Liqueur))) }
        val csv = Csv.encode(exported.single())
        assertTrue("Campari" in csv && "House Sour" !in csv)

        store.editRecipe(own.key) { it.copy(name = "Barn Sour") }
        assertEquals("Barn Sour", BarStore(dir).bar().ownRecipes.single().name)
        store.removeRecipe(own.key)
        val bar = store.bar()
        assertTrue(bar.ownRecipes.isEmpty() && bar.bookmarks.isEmpty() && bar.recipeNotes.isEmpty())
        dir.deleteRecursively()
        Unit
    }
}
