package com.khemsing.cutkaromobile

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class FolderVideo(val uri: Uri, val name: String)

/** List all videos inside a folder picked with the system folder picker (no extra permission needed). */
fun listFolderVideos(ctx: Context, tree: Uri): List<FolderVideo> {
    try { ctx.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { }
    val out = mutableListOf<FolderVideo>()
    try {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId)
        ctx.contentResolver.query(
            kids,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ), null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val nm = c.getString(1) ?: "video"
                val mime = c.getString(2) ?: ""
                if (mime.startsWith("video/")) {
                    out.add(FolderVideo(DocumentsContract.buildDocumentUriUsingTree(tree, id), nm))
                }
            }
        }
    } catch (e: Exception) { }
    return out.sortedWith { a, b -> natCompare(a.name, b.name) }
}

/** Dialog: all videos of the folder with checkboxes, Select all / Clear, Add. */
@Composable
fun FolderVideoDialog(items: List<FolderVideo>, onAdd: (List<FolderVideo>) -> Unit, onClose: () -> Unit) {
    val checked = remember { mutableStateListOf<Boolean>().also { l -> items.forEach { _ -> l.add(true) } } }
    val n = checked.count { it }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Videos in folder (${items.size})") },
        text = {
            Column {
                if (items.isEmpty()) {
                    Text("No videos found in this folder.")
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { for (i in checked.indices) checked[i] = true }) { Text("✔ Select all", fontSize = 12.sp) }
                        OutlinedButton(onClick = { for (i in checked.indices) checked[i] = false }) { Text("Clear", fontSize = 12.sp) }
                    }
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        itemsIndexed(items) { i, v ->
                            Row(
                                Modifier.fillMaxWidth().clickable { checked[i] = !checked[i] }.padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked[i], onCheckedChange = { checked[i] = it })
                                Text(v.name, fontSize = 13.sp, maxLines = 2)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = n > 0,
                onClick = { onAdd(items.filterIndexed { i, _ -> checked[i] }) }
            ) { Text("Add $n videos") }
        },
        dismissButton = { OutlinedButton(onClick = onClose) { Text("Cancel") } }
    )
}
