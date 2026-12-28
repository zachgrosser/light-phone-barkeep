package com.zachgrosser.barkeep

import com.thelightphone.sdk.LightFileShare

// The folders Barkeep shows in Light's Tool Manager.
class CollectionFiles(private val share: LightFileShare) {

    fun export(bottles: List<Bottle>) = share.writeBytes("$COLLECTION_DIR/collection.csv", Csv.encode(bottles).toByteArray())

    // Merges every uploaded CSV, deleting each one once it's in. Returns a line per file.
    suspend fun importUploads(store: BarStore): List<String> {
        val uploads = share.list(IMPORT_DIR)
            .filter { it.isFile && it.name.endsWith(".csv", ignoreCase = true) && NOT_IMPORTED !in it.name }
            .sortedBy { it.lastModified }
        return uploads.map { upload ->
            val path = "$IMPORT_DIR/${upload.name}"
            val text = share.read(path) { it.readText() } ?: return@map "Couldn't open ${upload.name}."
            try {
                val result = store.importCsv(text)
                share.delete(path)
                importSummary(upload.name, result)
            } catch (e: Csv.NoNameColumnException) {
                // Rename it so it isn't tried again on every launch.
                share.writeBytes("$IMPORT_DIR/${upload.name.dropLast(4)} $NOT_IMPORTED.csv", text.toByteArray())
                share.delete(path)
                "Couldn't import ${upload.name}: it needs a Name column."
            }
        }
    }

    companion object {
        const val COLLECTION_DIR = "collection"
        const val IMPORT_DIR = "import"
        private const val NOT_IMPORTED = "(not imported)"
    }
}

fun importSummary(name: String, result: Csv.ImportResult): String {
    val parts = listOfNotNull(
        "${result.added} new".takeIf { result.added > 0 },
        "${result.updated} updated".takeIf { result.updated > 0 },
        "${result.skipped} skipped without a name".takeIf { result.skipped > 0 },
    )
    return "Imported $name: " + parts.ifEmpty { listOf("nothing changed") }.joinToString(", ") + "."
}
