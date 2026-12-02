@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package be.canonhub

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.automirrored.filled.MergeType

/** Fichiers créés par l'appli (Téléchargements/Canon et Images/Canon). */
data class Saved(val uri: Uri, val name: String, val mime: String, val size: Long, val date: Long)

object SavedFiles {
    private fun query(ctx: Context, base: Uri, path: String): List<Saved> {
        val cols = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED,
        )
        val out = mutableListOf<Saved>()
        runCatching {
            ctx.contentResolver.query(
                base, cols, "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("$path%"),
                "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    out += Saved(
                        ContentUris.withAppendedId(base, c.getLong(0)), c.getString(1) ?: "?", c.getString(2) ?: "",
                        c.getLong(3), c.getLong(4) * 1000,
                    )
                }
            }
        }
        return out
    }

    fun list(ctx: Context): List<Saved> =
        (query(ctx, MediaStore.Downloads.EXTERNAL_CONTENT_URI, "Download/Canon") +
            query(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Pictures/Canon")).sortedByDescending { it.date }

    fun rename(ctx: Context, s: Saved, name: String): Boolean = runCatching {
        val ext = s.name.substringAfterLast('.', "")
        val n = if (ext.isNotEmpty() && !name.endsWith(".$ext")) "$name.$ext" else name
        ctx.contentResolver.update(s.uri, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, n) }, null, null) > 0
    }.getOrDefault(false)

    fun delete(ctx: Context, s: Saved): Boolean = runCatching { ctx.contentResolver.delete(s.uri, null, null) > 0 }.getOrDefault(false)

    fun open(ctx: Context, s: Saved) {
        runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(s.uri, s.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
        }
    }
}

@Composable
fun HistoryScreen(m: Modifier) {
    val ctx = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf<List<Saved>?>(null) }
    var renaming by remember { mutableStateOf<Saved?>(null) }
    val snack = LocalSnack.current
    val appScope = LocalAppScope.current
    var query by remember { mutableStateOf("") }
    // Sélection multiple (appui long) : partager, fusionner, supprimer.
    var picked by remember { mutableStateOf(setOf<Uri>()) }
    var merging by remember { mutableStateOf(false) }
    LaunchedEffect(reload) { files = withContext(Dispatchers.IO) { SavedFiles.list(ctx) } }

    val all = files
    val q = query.trim()
    val list = if (q.isEmpty()) all else all?.filter { f ->
        f.name.contains(q, true) || OcrIndex.get(ctx, f.uri).contains(q, true)
    }
    val sel = all.orEmpty().filter { it.uri in picked }
    fun toggle(f: Saved) { picked = if (f.uri in picked) picked - f.uri else picked + f.uri }

    if (all != null && all.isEmpty()) {
        EmptyState(m, Icons.Filled.FolderOpen, "Aucun document", "Les scans et copies enregistrés apparaîtront ici.")
    } else Column(m.fillMaxSize()) {
        if (picked.isNotEmpty()) Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { picked = emptySet() }) { Icon(Icons.Filled.Close, "Annuler la sélection") }
            Text("${sel.size} sélectionné(s)", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            IconButton(onClick = {
                val mimes = sel.map { it.mime }.distinct()
                Output.shareAll(ctx, sel.map { it.uri }, if (mimes.size == 1) mimes[0] else "*/*")
            }) { Icon(Icons.Filled.Share, "Partager la sélection") }
            IconButton(enabled = sel.isNotEmpty() && !merging, onClick = {
                merging = true
                appScope.launch {
                    val r = try {
                        withContext(Dispatchers.IO) {
                            Output.save(ctx, OutType.PDF, null, "Fusion-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.FRANCE).format(java.util.Date())) { o ->
                                mergePdf(ctx, sel, o)
                            }
                        }
                        picked = emptySet(); reload++
                        "PDF fusionné : ${sel.size} document(s)."
                    } catch (e: Exception) { "Fusion impossible : ${e.message}" }
                    merging = false
                    snack.showSnackbar(r)
                }
            }) {
                if (merging) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.AutoMirrored.Filled.MergeType, "Fusionner en un PDF")
            }
            IconButton(onClick = {
                val gone = sel
                files = files?.filter { it !in gone }
                picked = emptySet()
                undoable(appScope, snack, "${gone.size} document(s) supprimé(s)", onUndo = { reload++ }) {
                    gone.forEach { f -> SavedFiles.delete(ctx, f); OcrIndex.remove(ctx, f.uri) }
                }
            }) { Icon(Icons.Filled.Delete, "Supprimer la sélection") }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Rechercher (nom ou texte des PDF cherchables)") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                )
            }
            if (all == null) item { SkeletonRows(6) }
            if (list != null && list.isEmpty()) item {
                Text("Aucun résultat.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (all != null && all.size > 1 && picked.isEmpty()) item { Hint("Appui long : sélectionner plusieurs documents (partager, fusionner, supprimer).") }
            items(list ?: emptyList(), key = { it.uri.toString() }) { f ->
                val on = f.uri in picked
                ElevatedCard(
                    Modifier.fillMaxWidth().clip(CardDefaults.elevatedShape).combinedClickable(
                        onClick = { if (picked.isNotEmpty()) toggle(f) else SavedFiles.open(ctx, f) },
                        onLongClick = { toggle(f) },
                        onLongClickLabel = "Sélectionner",
                    ),
                    colors = if (on) CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.elevatedCardColors(),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (picked.isNotEmpty()) Checkbox(on, { toggle(f) })
                        else Icon(
                            if (f.mime == "application/pdf") Icons.Filled.PictureAsPdf else Icons.Filled.Image, null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp),
                        )
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(f.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                DateUtils.getRelativeTimeSpanString(f.date).toString() + " · " + Formatter.formatShortFileSize(ctx, f.size),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (picked.isEmpty()) {
                            IconButton(onClick = { share(ctx, f.uri, f.mime) }) { Icon(Icons.Filled.Share, "Partager ${f.name}") }
                            IconButton(onClick = { renaming = f }) { Icon(Icons.Filled.Edit, "Renommer ${f.name}") }
                            IconButton(onClick = {
                                // Masqué tout de suite ; supprimé si « Annuler » n'est pas touché.
                                files = files?.filter { it != f }
                                undoable(appScope, snack, "« ${f.name} » supprimé", onUndo = { reload++ }) {
                                    SavedFiles.delete(ctx, f); OcrIndex.remove(ctx, f.uri)
                                }
                            }) { Icon(Icons.Filled.Delete, "Supprimer ${f.name}") }
                        }
                    }
                }
            }
        }
    }

    renaming?.let { f ->
        var name by remember(f) { mutableStateOf(f.name.substringBeforeLast('.')) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Renommer") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { SavedFiles.rename(ctx, f, name.trim()); renaming = null; reload++ }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Annuler") } },
        )
    }
}

/** État vide illustré (grande icône, titre, explication). */
@Composable
fun EmptyState(m: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String) {
    Column(
        m.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(72.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        Text(
            text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
        )
    }
}
