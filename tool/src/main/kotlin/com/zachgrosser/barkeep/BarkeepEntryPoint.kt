package com.zachgrosser.barkeep

import com.thelightphone.sdk.EntryPoint
import com.thelightphone.sdk.LightEntryPoint
import com.thelightphone.toolmanager.ClientLeafNode
import com.thelightphone.toolmanager.ClientToolManifest
import com.thelightphone.toolmanager.FileBrowserSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@EntryPoint
object BarkeepEntryPoint : LightEntryPoint {

    private val uploadsFlow = MutableStateFlow(0L)

    // Changes when files arrive through the Tool Manager, so an open Barkeep imports them.
    val uploads: StateFlow<Long> = uploadsFlow

    override fun getToolManagerManifest() = ClientToolManifest(
        title = "Barkeep",
        roots = listOf(
            ClientLeafNode(
                FileBrowserSpec(
                    label = "Collection",
                    path = CollectionFiles.COLLECTION_DIR,
                    headerText = "Your collection as a CSV, wishlist and finished bottles included. It updates whenever you change something.",
                ),
                readOnly = true,
                canBeBackedUp = true,
            ),
            ClientLeafNode(
                FileBrowserSpec(
                    label = "Import",
                    path = CollectionFiles.IMPORT_DIR,
                    headerText = "Upload a CSV with a Name column. Barkeep adds what's in it next time it opens, " +
                        "updating what it already has, then deletes the file. Columns it doesn't know are kept as details.",
                ),
            ),
        ),
    )

    override suspend fun onToolManagerDataUpdate() {
        uploadsFlow.value = System.currentTimeMillis()
    }
}
