@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package be.canonhub

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.FlipToBack
import androidx.compose.material.icons.filled.FlipToFront
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.Input
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------- Panneaux ----------

/** Couleurs proposées : thème, accents, fonds, noir et blanc, transparent éventuel. */
@Composable
private fun ColorRow(sel: Long, pal: Int, none: Boolean = false, onPick: (Long) -> Unit) {
    val p = CAL_PALS[pal.coerceIn(0, CAL_PALS.lastIndex)]
    val l = { c: Int -> c.toLong() and 0xFFFFFFFFL }
    val cols = (listOfNotNull(if (none) 0L else null, 0xFFFFFFFF, 0xFF000000, l(p.ink), l(p.accent), l(p.bg)) + CAL_ACCENTS + CAL_BGS).distinct()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        cols.forEach { c ->
            val on = c == sel
            Box(
                Modifier.size(30.dp).clip(CircleShape)
                    .background(if (c == 0L) Color.Transparent else Color(c.toInt()))
                    .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable { onPick(c) },
                contentAlignment = Alignment.Center,
            ) { if (c == 0L) Text("∅", style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@Composable
private fun SliderRow(label: String, v: Float, range: ClosedFloatingPointRange<Float>, fmt: (Float) -> String, onChange: (Float) -> Unit) {
    Column {
        Text("$label : ${fmt(v)}", style = MaterialTheme.typography.labelLarge)
        Slider(value = v.coerceIn(range), onValueChange = onChange, valueRange = range, onValueChangeFinished = { StudioStore.end() })
    }
}

@Composable
internal fun LayerPanel(l: SLayer, d: SDoc, tab: String, onReplace: () -> Unit, onText: () -> Unit, onSticker: () -> Unit) {
    val s = StudioStore
    val mm = { v: Float -> "%.1f mm".format(v) }
    when (tab) {
        "Position" -> PositionPanel(l, d)
        // ---- Texte ----
        "Texte" -> {
            Surface(onClick = onText, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(l.text.ifBlank { "(vide)" }, Modifier.weight(1f), maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Filled.Edit, "Modifier", tint = MaterialTheme.colorScheme.primary)
                }
            }
            Hint("Touchez le texte (ou double-touchez-le sur la création) pour l'écrire.")
            SliderRow("Taille", l.size, 1f..max(40f, min(d.w, d.h) * 0.4f), mm) { v ->
                s.editLive { it.copy(size = v, w = max(it.w, 5f), h = v * 1.35f * (it.text.count { c -> c == '\n' } + 1) + 1f) }
            }
            Segmented(listOf(0, 1, 2), l.align, { listOf("Gauche", "Centre", "Droite")[it] }) { a -> s.edit { it.copy(align = a) } }
        }
        "Style" -> {
            Label("Police")
            Chips(CalFont.entries, l.font, { it.label }) { fnt -> s.edit { it.copy(font = fnt) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(l.bold, { s.edit { it.copy(bold = !it.bold) } }, { Text("Gras", fontWeight = FontWeight.Bold) })
                FilterChip(l.italic, { s.edit { it.copy(italic = !it.italic) } }, { Text("Italique") })
                FilterChip(l.shadow, { s.edit { it.copy(shadow = !it.shadow) } }, { Text("Ombre") })
            }
            SliderRow("Largeur du bloc", l.w, 5f..d.w * 1.5f, mm) { v -> s.editLive { it.copy(w = v) } }
            SliderRow("Espacement", l.spacing, 0f..0.6f, { "%.2f".format(it) }) { v -> s.editLive { it.copy(spacing = v) } }
        }
        "Couleur" -> if (l.kind == LKind.Text) {
            Label("Couleur du texte")
            ColorRow(l.color, d.pal) { c -> s.edit { it.copy(color = c, role = Role.NONE) } }
            SliderRow("Contour", l.outline, 0f..1.5f, mm) { v -> s.editLive { it.copy(outline = v) } }
            if (l.outline > 0f) ColorRow(l.outlineColor, d.pal) { c -> s.edit { it.copy(outlineColor = c) } }
        } else {
            Label(if (l.shape == LShape.Frame) "Couleur du cadre" else "Remplissage")
            ColorRow(l.fill, d.pal, none = l.shape != LShape.Frame) { c -> s.edit { it.copy(fill = c, role = Role.NONE) } }
            SliderRow(if (l.shape == LShape.Frame) "Épaisseur" else "Contour", l.strokeW, 0f..6f, mm) { v -> s.editLive { it.copy(strokeW = v) } }
            if (l.strokeW > 0f && l.shape != LShape.Frame) ColorRow(l.stroke, d.pal) { c -> s.edit { it.copy(stroke = c, strokeRole = Role.NONE) } }
            Toggle("Ombre", l.shadow) { b -> s.edit { it.copy(shadow = b) } }
        }
        "Effets" -> {
            SliderRow("Courbure", l.arc, -270f..270f, { if (abs(it) < 5) "droit" else "${it.roundToInt()}°" }) { v ->
                s.editLive { it.copy(arc = if (abs(v) < 5f) 0f else v) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Droit" to 0f, "Arc ⌒" to 120f, "Arc ⌣" to -120f, "Cercle" to 270f).forEach { (n, v) ->
                    FilterChip(abs(l.arc - v) < 1f, { s.edit { it.copy(arc = v) } }, { Text(n) })
                }
            }
            SliderRow("Opacité", l.alpha, 0.1f..1f, { "${(it * 100).roundToInt()} %" }) { v -> s.editLive { it.copy(alpha = v) } }
        }
        // ---- Photo ----
        "Photo" -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onReplace, modifier = Modifier.weight(1f)) { Text(if (l.uri == null) "Choisir" else "Remplacer") }
                if (l.uri != null) OutlinedButton(onClick = { s.crop = !s.crop }, modifier = Modifier.weight(1f)) { Text(if (s.crop) "Fin recadrage" else "Recadrer") }
            }
            Label("Filtre")
            Chips(CalFilter.entries, l.filter, { it.label }) { flt -> s.edit { it.copy(filter = flt) } }
            SliderRow("Zoom", l.zoom, 1f..6f, { "×%.1f".format(it) }) { v -> s.editLive { it.copy(zoom = v) } }
        }
        "Cadre" -> {
            Toggle("Ovale / rond", l.oval) { b -> s.edit { it.copy(oval = b) } }
            if (!l.oval) SliderRow("Coins arrondis", l.corner, 0f..min(l.w, l.h) / 2, mm) { v -> s.editLive { it.copy(corner = v) } }
            SliderRow("Bordure", l.border, 0f..8f, mm) { v -> s.editLive { it.copy(border = v) } }
            if (l.border > 0f) ColorRow(l.borderColor, d.pal) { c -> s.edit { it.copy(borderColor = c, strokeRole = Role.NONE) } }
            Toggle("Ombre", l.shadow) { b -> s.edit { it.copy(shadow = b) } }
        }
        // ---- Forme ----
        "Forme" -> {
            ShapeGrid(l.shape) { sh -> s.edit { it.copy(shape = sh, h = if (sh == LShape.Line) min(it.h, 1f) else if (it.shape == LShape.Line) it.w else it.h) } }
            if (l.shape == LShape.Round) SliderRow("Arrondi", l.corner, 0f..min(l.w, l.h) / 2, mm) { v -> s.editLive { it.copy(corner = v) } }
            SliderRow("Largeur", l.w, 1f..d.w * 1.5f, mm) { v -> s.editLive { it.copy(w = v) } }
            SliderRow("Hauteur", l.h, 0.2f..d.h * 1.5f, mm) { v -> s.editLive { it.copy(h = v) } }
        }
        // ---- Sticker ----
        "Motif" -> {
            OutlinedButton(onClick = onSticker, modifier = Modifier.fillMaxWidth()) { Text("Tous les motifs…") }
            EmojiGrid(l.text) { e -> s.edit { it.copy(text = e) } }
        }
        "QR code" -> QrPanel(l, d)
    }
}

/** Position, taille, rotation, ordre : boutons précis en plus des gestes. */
@Composable
private fun PositionPanel(l: SLayer, d: SDoc) {
    val s = StudioStore
    @Composable
    fun Btn(icon: ImageVector, label: String, onClick: () -> Unit) =
        FilledTonalIconButton(onClick = onClick, enabled = !l.locked) { Icon(icon, label) }
    if (l.locked) Hint("Élément verrouillé : touchez le cadenas pour le modifier.")
    Label("Déplacer (1 mm)")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Gauche") { s.edit { it.copy(cx = it.cx - 1f) } }
        Btn(Icons.Filled.KeyboardArrowUp, "Haut") { s.edit { it.copy(cy = it.cy - 1f) } }
        Btn(Icons.Filled.KeyboardArrowDown, "Bas") { s.edit { it.copy(cy = it.cy + 1f) } }
        Btn(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Droite") { s.edit { it.copy(cx = it.cx + 1f) } }
        Spacer(Modifier.width(8.dp))
        Btn(Icons.Filled.ZoomOut, "Réduire") { s.edit { it.scaled(0.9f, d.w * 3) } }
        Btn(Icons.Filled.ZoomIn, "Agrandir") { s.edit { it.scaled(1.1f, d.w * 3) } }
    }
    Label("Aligner sur la page")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val hw = l.w / 2; val hh = l.h / 2
        listOf<Pair<String, (SLayer) -> SLayer>>(
            "Centrer" to { x: SLayer -> x.copy(cx = d.w / 2, cy = d.h / 2) },
            "Centre ↔" to { x: SLayer -> x.copy(cx = d.w / 2) },
            "Centre ↕" to { x: SLayer -> x.copy(cy = d.h / 2) },
            "Gauche" to { x: SLayer -> x.copy(cx = hw) },
            "Droite" to { x: SLayer -> x.copy(cx = d.w - hw) },
            "Haut" to { x: SLayer -> x.copy(cy = hh) },
            "Bas" to { x: SLayer -> x.copy(cy = d.h - hh) },
            "Pleine page" to { x: SLayer -> if (x.kind == LKind.Photo || x.kind == LKind.Shape) x.copy(cx = d.w / 2, cy = d.h / 2, w = d.w, h = d.h, rot = 0f) else x.copy(cx = d.w / 2, rot = 0f) },
        ).forEach { (n, f) -> AssistChip(onClick = { if (!l.locked) s.edit(f) }, label = { Text(n) }) }
    }
    Label("Rotation")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn(Icons.Filled.Rotate90DegreesCcw, "−90°") { s.edit { it.copy(rot = ((it.rot - 90f + 540f) % 360f) - 180f) } }
        Btn(Icons.Filled.Rotate90DegreesCw, "+90°") { s.edit { it.copy(rot = ((it.rot + 90f + 540f) % 360f) - 180f) } }
        TextButton(onClick = { s.edit { it.copy(rot = 0f) } }, enabled = !l.locked) { Text("Droit") }
    }
    SliderRow("Angle", ((l.rot % 360f) + 540f) % 360f - 180f, -180f..180f, { "${it.roundToInt()}°" }) { v ->
        if (!l.locked) s.editLive { it.copy(rot = if (abs(v) < 2f) 0f else v) }
    }
    SliderRow("Opacité", l.alpha, 0.1f..1f, { "${(it * 100).roundToInt()} %" }) { v -> s.editLive { it.copy(alpha = v) } }
    Label("Ordre")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AssistChip(onClick = { s.order(99) }, label = { Text("Tout devant") }, leadingIcon = { Icon(Icons.Filled.FlipToFront, null, Modifier.size(18.dp)) })
        AssistChip(onClick = { s.order(1) }, label = { Text("Avancer") })
        AssistChip(onClick = { s.order(-1) }, label = { Text("Reculer") })
        AssistChip(onClick = { s.order(-99) }, label = { Text("Tout derrière") }, leadingIcon = { Icon(Icons.Filled.FlipToBack, null, Modifier.size(18.dp)) })
    }
}

@Composable
private fun ShapeGrid(sel: LShape?, onPick: (LShape) -> Unit) {
    LShape.entries.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { sh ->
                FilterChip(sh == sel, { onPick(sh) }, { Text(sh.label, maxLines = 1) }, Modifier.weight(1f))
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private val EMOJI_GROUPS = listOf(
    "Amour" to listOf("❤️", "💕", "💖", "💘", "💝", "💌", "😍", "🥰", "😘", "💋", "🌹", "💍"),
    "Fête" to listOf("🎉", "🎊", "🥳", "🎂", "🍰", "🎁", "🎈", "🥂", "🍾", "🎆", "✨", "⭐"),
    "Saisons" to listOf("🎄", "🎅", "❄️", "☃️", "🐣", "🌷", "☀️", "🏖️", "🍂", "🎃", "🌙", "🌈"),
    "Nature" to listOf("🌸", "🌻", "🌼", "🍀", "🌿", "🌳", "🦋", "🐝", "🐞", "🌊", "⛰️", "🔥"),
    "Animaux" to listOf("🐶", "🐱", "🐾", "🐰", "🦊", "🐻", "🐼", "🦁", "🐴", "🐦", "🐠", "🦄"),
    "Famille" to listOf("👶", "🍼", "👪", "💒", "🎓", "🏠", "👋", "👍", "🙏", "😊", "😂", "😎"),
    "Loisirs" to listOf("📸", "✈️", "🚗", "🚲", "⚽", "🎵", "🎸", "📚", "☕", "🍷", "🍕", "🎮"),
    "Symboles" to listOf("✔️", "❌", "❗", "❓", "➡️", "⬅️", "⬆️", "⬇️", "♻️", "☮️", "☯️", "💯"),
)

@Composable
private fun EmojiGrid(sel: String, onPick: (String) -> Unit) {
    EMOJI_GROUPS.forEach { (name, list) ->
        Label(name)
        list.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { e ->
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (e == sel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .clickable { onPick(e) }, contentAlignment = Alignment.Center) { Text(e, style = MaterialTheme.typography.headlineSmall) }
                }
            }
        }
    }
}

@Composable
internal fun StickerDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choisir un sticker") },
        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { EmojiGrid("", onPick) } },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
internal fun TextDialog(init: String, onDone: (String?) -> Unit) {
    var v by remember { mutableStateOf(TextFieldValue(init, TextRange(0, init.length))) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); runCatching { fr.requestFocus() } }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text("Texte") },
        text = {
            OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth().focusRequester(fr), minLines = 2, maxLines = 8,
                supportingText = { Text("Retour à la ligne : touche Entrée") })
        },
        confirmButton = { TextButton(onClick = { onDone(v.text) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Annuler") } },
    )
}

/** Liste des calques de la face : choisir, ordonner, verrouiller, supprimer. */
@Composable
internal fun LayersSheet(d: SDoc, onClose: () -> Unit) {
    val s = StudioStore
    val sd = d.side(s.side)
    Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Calques", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Hint("Du premier plan (en haut) au fond. Touchez un calque pour le modifier.")
        if (sd.layers.isEmpty()) Hint("Aucun élément : ajoutez photo, texte, forme…")
        val n = sd.layers.size
        sd.layers.asReversed().forEachIndexed { i, l ->
            val on = l.id == s.sel
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { s.end(); s.sel = l.id; s.crop = false; onClose() }
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(kindIcon(l), null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(layerName(l), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(enabled = i > 0, onClick = { s.sel = l.id; s.order(1) }) { Icon(Icons.Filled.KeyboardArrowUp, "Monter") }
                IconButton(enabled = i < n - 1, onClick = { s.sel = l.id; s.order(-1) }) { Icon(Icons.Filled.KeyboardArrowDown, "Descendre") }
                IconButton(onClick = { s.sel = l.id; s.edit { it.copy(locked = !it.locked) } }) {
                    Icon(if (l.locked) Icons.Filled.Lock else Icons.Filled.LockOpen, if (l.locked) "Déverrouiller" else "Verrouiller")
                }
                IconButton(onClick = { s.sel = l.id; s.delete() }) { Icon(Icons.Filled.Delete, "Supprimer") }
            }
        }
        Spacer(Modifier.size(16.dp))
    }
}

@Composable
private fun QrPanel(l: SLayer, d: SDoc) {
    val s = StudioStore
    var kind by remember(l.id) { mutableStateOf(0) }
    var a by remember(l.id) { mutableStateOf("") }
    var b by remember(l.id) { mutableStateOf("") }
    var c by remember(l.id) { mutableStateOf("") }
    fun esc(v: String) = v.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:")
    Segmented(listOf(0, 1, 2, 3), kind, { listOf("Lien", "Wi-Fi", "Contact", "Texte")[it] }) { kind = it; a = ""; b = ""; c = "" }
    when (kind) {
        0 -> OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text("Adresse (https://…)") }, singleLine = true)
        1 -> {
            OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text("Nom du réseau") }, singleLine = true)
            OutlinedTextField(b, { b = it }, Modifier.fillMaxWidth(), label = { Text("Mot de passe") }, singleLine = true)
        }
        2 -> {
            OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text("Prénom Nom") }, singleLine = true)
            OutlinedTextField(b, { b = it }, Modifier.fillMaxWidth(), label = { Text("Téléphone") }, singleLine = true)
            OutlinedTextField(c, { c = it }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true)
        }
        else -> OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text("Texte") }, minLines = 2)
    }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        val t = when (kind) {
            0 -> a.trim().let { if (it.isNotEmpty() && !it.contains("://")) "https://$it" else it }
            1 -> "WIFI:T:WPA;S:${esc(a)};P:${esc(b)};;"
            2 -> {
                val parts = a.trim().split(Regex("\\s+"), limit = 2)
                "BEGIN:VCARD\nVERSION:3.0\nN:${parts.getOrElse(1) { "" }};${parts.getOrElse(0) { "" }}\nFN:${a.trim()}\nTEL:${b.trim()}\nEMAIL:${c.trim()}\nEND:VCARD"
            }
            else -> a
        }
        if (t.isNotBlank()) s.edit { it.copy(text = t) }
    }) { Text("Créer le QR code") }
    Hint("Contenu : " + l.text.take(80).replace('\n', ' ') + if (StudioDraw.qr(l.text) == null) " (vide ou trop long)" else "")
    Label("Couleur")
    ColorRow(l.color, d.pal) { col -> s.edit { it.copy(color = col, role = Role.NONE) } }
    Hint("Gardez un QR code foncé, d'au moins 2 cm, pour une lecture fiable.")
}

@Composable
internal fun PagePanel(d: SDoc, onBg: () -> Unit, onShape: (LShape) -> Unit) {
    val s = StudioStore
    val sd = d.side(s.side)
    Label("Thème")
    Chips(CAL_PALS.indices.toList(), d.pal, { CAL_PALS[it].name }) { p -> s.set(d.themed(p)) }
    Label("Couleur de fond")
    ColorRow(sd.bg, d.pal) { c -> s.editSide { it.copy(bg = c, bgRole = Role.NONE) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onBg, modifier = Modifier.weight(1f)) { Text(if (sd.bgUri == null) "Photo de fond" else "Changer la photo") }
        if (sd.bgUri != null) OutlinedButton(onClick = { s.editSide { it.copy(bgUri = null) } }, modifier = Modifier.weight(1f)) { Text("Retirer") }
    }
    if (sd.bgUri != null) Toggle("Fond flouté", sd.bgBlur) { b -> s.editSide { it.copy(bgBlur = b) } }
    Label("Ajouter une forme")
    ShapeGrid(null) { onShape(it) }
}

@Composable
internal fun PrintPanel(
    d: SDoc, drv: DriverState, dx: Float, dy: Float, two: Boolean,
    onDx: (Float) -> Unit, onDy: (Float) -> Unit, onTest: () -> Unit,
    onSavePdf: () -> Unit, onShare: () -> Unit, onJpeg: () -> Unit,
) {
    val s = StudioStore
    val f = d.format
    val sc = StudioPrint.scaleOf(f)
    Section("Mise en feuille", Icons.Filled.Collections, sub = f.sub + if (sc < 0.995f) " · ${(sc * 100).roundToInt()} %" else " · taille réelle") {
        if (f.cells > 1) Segmented(listOf(true, false), s.fill, { if (it) "Remplir (${f.cells})" else "1 exemplaire" }) { s.fill = it }
        if (f.grid == null && !f.tiled) Toggle("Traits de coupe et fond perdu", s.marks) { s.marks = it }
        Counter("Feuilles", s.sheets, 1..30) { s.sheets = it }
        Hint(paperHint(f))
    }
    if (drv.choices.isNotEmpty()) Section("Pilote", Icons.Filled.Tune) {
        DriverPicker(drv, "MediaType", "Type de papier", Icons.Filled.Style)
        DriverPicker(drv, "Resolution", "Qualité", Icons.Filled.Tune)
        DriverPicker(drv, "InputSlot", "Alimentation", Icons.AutoMirrored.Filled.Input)
    }
    if (two) Section("Recto-verso", Icons.Filled.Bookmark, sub = "Retournement guidé, feuille par feuille") {
        Hint("Faites une fois le test : il imprime des croix au recto puis au verso. Ajustez le décalage si elles ne se superposent pas.")
        OutlinedButton(onClick = onTest, modifier = Modifier.fillMaxWidth()) { Text("Test d'alignement recto-verso") }
        SliderRow("Décalage horizontal du verso", dx, -5f..5f, { "%+.1f mm".format(it) }) { onDx((it * 2).roundToInt() / 2f) }
        SliderRow("Décalage vertical du verso", dy, -5f..5f, { "%+.1f mm".format(it) }) { onDy((it * 2).roundToInt() / 2f) }
    }
    Section("Exporter", Icons.Filled.Share) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSavePdf, modifier = Modifier.weight(1f)) { Text("PDF") }
            OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) { Text("Partager") }
            OutlinedButton(onClick = onJpeg, modifier = Modifier.weight(1f)) { Text("Image") }
        }
        Hint("PDF : feuilles A4 prêtes à imprimer (verso placé pour un retournement gauche ↔ droite). Image : face affichée, 300 ppp.")
    }
}
