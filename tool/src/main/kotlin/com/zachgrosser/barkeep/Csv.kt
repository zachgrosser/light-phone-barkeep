package com.zachgrosser.barkeep

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

// The collection as one CSV, and reading CSVs: uploaded ones, the recipes and the ingredients.
object Csv {

    private enum class Column(val header: String, vararg val also: String) {
        Id("id"),
        Name("name", "bottle", "title"),
        Category("category", "type"),
        Style("style", "subcategory", "sub-category"),
        Producer("producer", "distiller", "distillery", "winery", "brewery", "maker", "brand"),
        Country("country"),
        Region("region"),
        Abv("abv", "alcohol", "strength", "proof"),
        Volume("volume (ml)", "volume", "size"),
        Unopened("unopened", "sealed"),
        Open("open", "opened"),
        OpenedOn("opened on", "date opened"),
        FinishedOn("finished on", "date finished"),
        BuyAgain("would buy again", "buy again"),
        Left("left", "level", "remaining"),
        Wishlist("wishlist"),
        Bought("year purchased", "purchased", "year bought", "date purchased"),
        Price("price", "cost"),
        Place("place", "location", "where"),
        Rating("rating"),
        Nose("nose"),
        Palate("palate", "taste"),
        Finish("finish"),
        Notes("notes", "note"),
        Barcode("barcode", "upc", "ean"),
        ;

        companion object {
            fun of(header: String) = entries.firstOrNull { header == it.header || header in it.also }
        }
    }

    // Details such as Age and Barrel, and ones the owner made up, get a column each at the end.
    fun encode(bottles: List<Bottle>): String = buildString {
        val labels = bottles.flatMap { it.details.keys }.distinct().sorted()
        appendRow(Column.entries.map { it.header } + labels)
        sortBottles(bottles, BottleSort.Category, 0).flatMap { it.items }.forEach { b ->
            appendRow(
                listOf(
                    b.id, b.name, b.category.title, b.style, b.producer, b.country, b.region, b.abv, b.volume,
                    if (b.owned) b.sealed.toString() else "", if (b.owned) b.opened.toString() else "",
                    if (b.openedAt > 0) isoDate(b.openedAt) else "",
                    if (b.finished && b.finishedAt > 0) isoDate(b.finishedAt) else "", if (b.dontBuyAgain) "no" else "",
                    if (b.owned && b.opened > 0) "${b.level}%" else "", if (b.owned) "no" else "yes",
                    b.yearPurchased, b.price, b.place, if (b.rating > 0) b.rating.toString() else "",
                    b.nose, b.palate, b.finish, b.notes, b.code,
                ) + labels.map { b.details[it].orEmpty() },
            )
        }
    }

    private fun StringBuilder.appendRow(cells: List<String>) {
        cells.joinTo(this, ",") { cell ->
            if (cell.any { it in ",;\"\n\r" } || cell != cell.trim()) "\"" + cell.replace("\"", "\"\"") + "\"" else cell
        }
        append("\r\n")
    }

    // RFC 4180, plus a byte-order mark, semicolons and bare line feeds from spreadsheet apps.
    fun parse(text: String): List<List<String>> {
        val body = text.removePrefix("\uFEFF")
        val firstLine = body.lineSequence().firstOrNull().orEmpty()
        val separator = if (firstLine.count { it == ';' } > firstLine.count { it == ',' }) ';' else ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < body.length) {
            val c = body[i]
            when {
                quoted && c == '"' && body.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                c == '"' && cell.isEmpty() -> quoted = true
                c == separator -> { row.add(cell.toString()); cell.clear() }
                c == '\r' || c == '\n' -> {
                    if (c == '\r' && body.getOrNull(i + 1) == '\n') i++
                    row.add(cell.toString()); cell.clear()
                    if (row.any { it.isNotBlank() }) rows.add(row)
                    row = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        row.add(cell.toString())
        if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }

    // Each row as header to cell, with the headers in lowercase.
    fun table(text: String): List<Map<String, String>> {
        val rows = parse(text)
        val header = rows.firstOrNull()?.map { it.trim().lowercase() } ?: return emptyList()
        return rows.drop(1).map { row -> header.mapIndexed { i, name -> name to row.getOrElse(i) { "" } }.toMap() }
    }

    data class ImportResult(val bottles: List<Bottle>, val added: Int, val updated: Int, val skipped: Int)

    class NoNameColumnException : Exception("The file has no Name column")

    // Rows update the bottle with the same id, barcode, or name and category; others are added.
    // Only columns in the file change, columns we don't know become details, and nothing is removed.
    fun merge(existing: List<Bottle>, text: String, newId: () -> String, now: Long): ImportResult {
        val rows = parse(text)
        val header = rows.firstOrNull()?.map { it.trim() } ?: throw NoNameColumnException()
        val columns = mutableMapOf<Column, Int>()
        val details = mutableMapOf<String, Int>()
        val exact = header.map { it.lowercase() }.toSet()
        header.forEachIndexed { index, name ->
            // "Type" is the category in most spreadsheets, but in ours, next to a Category column,
            // it's a wine's type. So another name only counts when the real one isn't there.
            val column = Column.of(name.lowercase())?.takeIf { it.header == name.lowercase() || it.header !in exact }
            when {
                column != null -> columns.putIfAbsent(column, index)
                name.isNotEmpty() -> details[name.replaceFirstChar { it.uppercase() }] = index
            }
        }
        if (Column.Name !in columns) throw NoNameColumnException()
        val inProof = columns[Column.Abv]?.let { header[it].equals("proof", ignoreCase = true) } == true

        val bottles = existing.toMutableList()
        var added = 0
        var updated = 0
        var skipped = 0
        for (row in rows.drop(1)) {
            fun cell(column: Column): String? = columns[column]?.let { row.getOrNull(it)?.trim().orEmpty() }

            val name = cell(Column.Name).orEmpty()
            if (name.isEmpty()) {
                skipped++
                continue
            }
            val category = Category.parse(cell(Column.Category))
            val code = cell(Column.Barcode)?.let { Barcode.normalize(it) ?: it }
            val id = cell(Column.Id).orEmpty()
            val match = bottles.firstOrNull { id.isNotEmpty() && it.id == id } ?: findSame(bottles, name, category, code.orEmpty())

            // Keep the file's id when it's new to us, so a restored file still matches later.
            val base = match ?: Bottle(id.ifEmpty { newId() }, name, category ?: Category.Other, addedAt = now)
            val owned = when (cell(Column.Wishlist)?.lowercase()) {
                "yes", "y", "true", "1", "x" -> false
                null -> base.owned
                else -> true
            }
            val opened = cell(Column.Open)?.let(::count) ?: base.opened
            val openedOn = cell(Column.OpenedOn)?.let(::dateMillis) ?: base.openedAt
            val bottle = base.copy(
                name = name,
                category = category ?: base.category,
                style = cell(Column.Style)?.let { (category ?: base.category).styled(it) } ?: base.style,
                producer = cell(Column.Producer) ?: base.producer,
                country = cell(Column.Country) ?: base.country,
                region = cell(Column.Region) ?: base.region,
                abv = cell(Column.Abv)?.let { parseAbv(if (inProof) "$it proof" else it) } ?: base.abv,
                volume = cell(Column.Volume)?.let(::parseVolume) ?: base.volume,
                sealed = cell(Column.Unopened)?.let(::count) ?: base.sealed,
                opened = opened,
                openedAt = if (opened > 0) openedOn else 0,
                finishedAt = cell(Column.FinishedOn)?.let(::dateMillis) ?: base.finishedAt,
                dontBuyAgain = cell(Column.BuyAgain)?.let { it.lowercase() in NO } ?: base.dontBuyAgain,
                level = if (opened > 0) cell(Column.Left)?.let(::numberIn)?.toInt()?.coerceIn(0, 100) ?: base.level else 100,
                owned = owned,
                yearPurchased = cell(Column.Bought)?.let(::year) ?: base.yearPurchased,
                price = cell(Column.Price)?.let(::parsePrice) ?: base.price,
                place = cell(Column.Place) ?: base.place,
                rating = cell(Column.Rating)?.let(::rating) ?: base.rating,
                nose = cell(Column.Nose) ?: base.nose,
                palate = cell(Column.Palate) ?: base.palate,
                finish = cell(Column.Finish) ?: base.finish,
                notes = cell(Column.Notes) ?: base.notes,
                code = code ?: base.code,
                details = base.details + details.mapNotNull { (label, i) ->
                    row.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() }?.let { label to styledDetail(label, it) }
                },
            )
            if (match == null) {
                bottles.add(bottle)
                added++
            } else {
                if (bottle != match) updated++
                bottles[bottles.indexOf(match)] = bottle
            }
        }
        return ImportResult(bottles, added, updated, skipped)
    }

    // "2", but also "yes" for one. An empty cell leaves things as they are.
    private fun count(text: String): Int? = when (text.lowercase()) {
        "" -> null
        "yes", "y", "true", "x" -> 1
        in NO -> 0
        else -> numberIn(text)?.toInt()?.coerceIn(0, 999)
    }

    private val NO = setOf("no", "n", "false")

    // Out of 10, so "4/5" and "4 of 5" are 8.
    private fun rating(text: String): Int {
        val (score, outOf) = OUT_OF.find(text)?.destructured ?: return (numberIn(text) ?: 0.0).roundToInt().coerceIn(0, 10)
        val most = outOf.toInt().takeIf { it > 0 } ?: return 0
        return (score.replace(',', '.').toDouble() * 10 / most).roundToInt().coerceIn(0, 10)
    }

    private val OUT_OF = Regex("(\\d+(?:[.,]\\d+)?)\\s*(?:/|of|out of)\\s*(\\d+)")
    private val YEAR = Regex("\\b(?:19|20)\\d{2}\\b")

    fun year(text: String): String = YEAR.find(text)?.value ?: text

    private fun isoDate(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    private fun dateMillis(text: String): Long? =
        runCatching { LocalDate.parse(text).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
}
