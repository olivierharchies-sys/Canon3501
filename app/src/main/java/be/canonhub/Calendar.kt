@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package be.canonhub

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** État conservé pendant la navigation (photos et projet en cours). */
object CalStore {
    var photos by mutableStateOf<List<CalPhoto>>(emptyList())
    var proj by mutableStateOf(CalProj())
    var sel by mutableIntStateOf(0)
    var why by mutableStateOf<String?>(null)
    var composed by mutableStateOf(false)
    var sheets by mutableStateOf(true)
}

private val CalBrand = Brand.Calendar

fun calFormatIcon(f: CalFormat): ImageVector = when (f) {
    CalFormat.WallA4, CalFormat.WallA3 -> Icons.Filled.CalendarMonth
    CalFormat.WallA4L -> Icons.Filled.Wallpaper
    CalFormat.Desk -> Icons.Filled.CalendarToday
    CalFormat.Year -> Icons.Filled.ViewModule
    CalFormat.Postcard -> Icons.Filled.Mail
    CalFormat.Weekly -> Icons.Filled.ViewDay
    CalFormat.Pocket -> Icons.Filled.CreditCard
}

/** Vignette d'une photo (chargement asynchrone). */
@Composable
fun CalThumb(ph: CalPhoto, size: Int, selected: Boolean = false, badge: ImageVector? = null, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val b by produceState<Bitmap?>(null, ph.uri) { value = withContext(Dispatchers.IO) { CalImg.load(ctx, ph.uri, 240) } }
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(10.dp))
            .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick),
    ) {
        b?.let { Image(it.asImageBitmap(), null, Modifier.size(size.dp), contentScale = ContentScale.Crop) }
        if (badge != null) Box(
            Modifier.align(Alignment.TopEnd).padding(3.dp).size(20.dp).background(Color(0xCC000000), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(badge, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
    }
}

@Composable
fun CalendarScreen(m: Modifier, onPrint: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = CalStore
    val p = s.proj
    val photos = s.photos
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val slots = remember(p.format, p.year, p.start, p.cover) { CalEngine.slots(p) }
    val sel = s.sel.coerceIn(0, slots.lastIndex)
    val n = slots.size

    fun assist(suggest: Boolean) {
        var np = CalAssist.compose(s.proj, s.photos)
        if (suggest && s.photos.isNotEmpty()) {
            val (i, why) = CalAssist.suggest(s.photos)
            np = np.copy(st = CAL_PRESETS[i].st.copy(weekNums = np.st.weekNums), preset = i)
            s.why = why
        }
        s.proj = np
    }
    /** Changement de format ou de dates : répartition refaite. */
    fun setRecompose(np: CalProj) { s.proj = np; if (s.photos.isNotEmpty()) assist(false); s.sel = 0 }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; msg = "Analyse de ${uris.size} photo(s)…"
            val known = s.photos.map { it.uri }.toSet()
            val add = withContext(Dispatchers.IO) { uris.filter { it !in known }.mapNotNull { CalEngine.analyze(ctx, it) } }
            s.photos = s.photos + add
            msg = if (!s.composed) {
                s.composed = true; assist(true)
                "Calendrier composé automatiquement. Retouchez chaque page dans l'aperçu."
            } else "${add.size} photo(s) ajoutée(s). « Recomposer » pour les répartir."
            busy = false
        }
    }
    fun pick() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    fun build(sheets: Boolean, then: suspend (java.io.File) -> String) {
        scope.launch {
            busy = true; msg = "Création du calendrier…"
            msg = try {
                val f = withContext(Dispatchers.IO) { CalEngine.pdf(ctx, s.proj, s.photos, sheets) { t -> scope.launch { msg = t } } }
                then(f)
            } catch (e: Throwable) { "Échec : ${e.message ?: e.javaClass.simpleName}" }
            busy = false
        }
    }

    val tips = remember(p, photos) { CalAssist.tips(p, photos) }
    val preview by produceState<Bitmap?>(null, p, photos, sel) {
        value = withContext(Dispatchers.Default) { CalEngine.preview(ctx, p, photos, sel, 1000) }
    }
    val thumbSlot = slots.indexOfFirst { it is CalSlot.Month || it is CalSlot.YearPage || it is CalSlot.Week || it is CalSlot.Card }.coerceAtLeast(0)
    val presetThumbs by produceState<List<Bitmap?>>(emptyList(), p.format, p.year, p.start, p.cover, p.holidays, p.page(thumbSlot), photos.size) {
        value = withContext(Dispatchers.Default) {
            CAL_PRESETS.map { pr -> runCatching { CalEngine.preview(ctx, p.copy(st = pr.st), photos, thumbSlot, 260) }.getOrNull() }
        }
    }

    ActionScreen(m, bottom = {
        StatusMsg(msg, busy)
        if (p.format.imposed || p.format == CalFormat.WallA3) Segmented(
            listOf(true, false), s.sheets,
            { if (it) (if (p.format.imposed) "Planches A4 à découper" else "Réduit en A4") else "Format réel" },
        ) { s.sheets = it }
        BigButton("Imprimer le calendrier", Icons.Filled.Print, CalBrand, enabled = photos.isNotEmpty(), busy = busy) {
            build(true) { f -> withContext(Dispatchers.Main) { onPrint(Uri.fromFile(f)) }; "PDF prêt : réglez papier et qualité, puis imprimez." }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = photos.isNotEmpty() && !busy, modifier = Modifier.weight(1f), onClick = {
                build(s.sheets) { f ->
                    withContext(Dispatchers.IO) {
                        Output.save(ctx, OutType.PDF, "Calendriers", f.nameWithoutExtension) { out -> f.inputStream().use { it.copyTo(out) } }
                    }
                    "Enregistré : Téléchargements/Canon/Calendriers/${f.name}"
                }
            }) { Icon(Icons.Filled.Save, null); Spacer(Modifier.width(6.dp)); Text("Enregistrer") }
            OutlinedButton(enabled = photos.isNotEmpty() && !busy, modifier = Modifier.weight(1f), onClick = {
                build(s.sheets) { f ->
                    val u = androidx.core.content.FileProvider.getUriForFile(ctx, "be.canonhub.files", f)
                    withContext(Dispatchers.Main) {
                        ctx.startActivity(Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Partager le calendrier",
                        ))
                    }
                    "PDF partagé."
                }
            }) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Partager") }
        }
    }) {
        Hero("Calendrier photo", "${photos.size} photo(s) · ${p.format.label} · ${p.year}", Icons.Filled.CalendarMonth, CalBrand)

        // ----- 1. Photos -----
        Section("Photos", Icons.Filled.AddPhotoAlternate, sub = if (photos.isEmpty()) "Choisissez vos photos (jusqu'à 50 par ajout)" else "Touchez une photo pour la retirer") {
            if (photos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                photos.forEachIndexed { i, ph ->
                    CalThumb(ph, 64, badge = Icons.Filled.Close) {
                        // Retrait : indices des pages décalés.
                        s.photos = photos.filterIndexed { k, _ -> k != i }
                        s.proj = p.copy(pages = p.pages.map { pg -> pg.copy(photos = pg.photos.filter { it != i }.map { if (it > i) it - 1 else it }) })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pick() }, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.AddPhotoAlternate, null); Spacer(Modifier.width(6.dp)); Text("Ajouter")
                }
                if (photos.isNotEmpty()) OutlinedButton(onClick = {
                    s.photos = emptyList(); s.proj = p.copy(pages = emptyList()); s.composed = false; s.why = null; msg = ""
                }, modifier = Modifier.weight(1f)) { Text("Tout retirer") }
            }
        }

        // ----- 2. Format -----
        Section("Format", Icons.Filled.DateRange, sub = p.format.sub) {
            ChoiceGrid(CalFormat.entries, p.format, 2, { it.label }, { it.sub }, ::calFormatIcon, accent = CalBrand[0]) {
                setRecompose(p.copy(format = it))
            }
        }

        // ----- 3. Assistant -----
        Section("Assistant de présentation", Icons.Filled.AutoAwesome, sub = s.why ?: "Répartit les photos par mois de prise de vue et propose un thème", accent = CalBrand[0]) {
            tips.forEach { (ok, t) ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Info, null,
                        tint = if (ok) Color(0xFF12B76A) else Color(0xFFF79009), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = photos.isNotEmpty(), modifier = Modifier.weight(1f), onClick = { assist(false); msg = "Photos réparties." }) { Text("Recomposer") }
                OutlinedButton(enabled = photos.isNotEmpty(), modifier = Modifier.weight(1f), onClick = { assist(true); msg = s.why ?: "" }) { Text("Thème conseillé") }
            }
        }

        // ----- 4. Présentations prédéfinies -----
        Section("Présentations", Icons.Filled.Palette, sub = "${CAL_PRESETS.size} modèles · ${CAL_PRESETS.getOrNull(p.preset)?.name ?: "Personnalisé"}") {
            val ar = p.format.w / p.format.h
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CAL_PRESETS.forEachIndexed { i, pr ->
                    val on = p.preset == i && p.st.copy(weekNums = false) == pr.st.copy(weekNums = false)
                    Column(Modifier.width(96.dp).clickable { s.proj = p.copy(st = pr.st.copy(weekNums = p.st.weekNums), preset = i) },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.width(96.dp).aspectRatio(ar).clip(RoundedCornerShape(8.dp))
                                .border(if (on) 3.dp else 1.dp, if (on) CalBrand[0] else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                .background(Color(CAL_PALS[pr.st.pal].bg)),
                        ) { presetThumbs.getOrNull(i)?.let { Image(it.asImageBitmap(), pr.name, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) } }
                        Text(pr.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }

        Fold("Personnaliser le thème", Icons.Filled.Tune, sub = "${p.st.layout.label} · ${CAL_PALS[p.st.pal].name} · ${p.st.font.label}") {
                Label("Mise en page")
                Chips(CalLayout.entries, p.st.layout, { it.label }) { s.proj = p.copy(st = p.st.copy(layout = it), preset = -1) }
                Label("Couleurs")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CAL_PALS.forEachIndexed { i, pal ->
                        val on = p.st.pal == i
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)
                            .clickable { s.proj = p.copy(st = p.st.copy(pal = i), preset = -1) }) {
                            Box(Modifier.size(40.dp).clip(CircleShape).background(Color(pal.bg))
                                .border(if (on) 3.dp else 1.dp, if (on) Color(pal.accent) else MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Box(Modifier.size(18.dp).clip(CircleShape).background(Color(pal.accent)))
                            }
                            Text(pal.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Label("Police")
                Chips(CalFont.entries, p.st.font, { it.label }) { s.proj = p.copy(st = p.st.copy(font = it), preset = -1) }
                Toggle("Cases pour écrire", p.st.boxes) { s.proj = p.copy(st = p.st.copy(boxes = it)) }
                Toggle("Numéros de semaine", p.st.weekNums) { s.proj = p.copy(st = p.st.copy(weekNums = it)) }
                Toggle("Ajustement auto (collages, photos verticales)", p.smart) { s.proj = p.copy(smart = it) }
        }

        // ----- 5. Dates et textes -----
        Fold("Dates, fêtes et textes", Icons.Filled.Event, sub = "${p.year}${if (p.start != 1) " · début ${CalDates.MONTHS[p.start - 1]}" else ""}") {
                Stepper("Année", p.year, 2000..2100) { setRecompose(p.copy(year = it)) }
                if (p.format.kind != CalKind.Pocket) {
                    Label("Premier mois")
                    Chips((1..12).toList(), p.start, { CalDates.cap(CalDates.MONTHS[it - 1]) }) { setRecompose(p.copy(start = it)) }
                }
                Label("Jours fériés")
                Segmented(listOf(0, 1, 2), p.holidays, { listOf("Aucun", "Belgique", "France")[it] }) { s.proj = p.copy(holidays = it) }
                if (p.format.kind == CalKind.Month) Toggle("Page de couverture", p.cover) { setRecompose(p.copy(cover = it)) }
                OutlinedTextField(p.title, { s.proj = p.copy(title = it) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Titre (couverture, annuel)") }, placeholder = { Text("Famille Dupont") })
                OutlinedTextField(p.events, { s.proj = p.copy(events = it) }, Modifier.fillMaxWidth(), minLines = 3,
                    label = { Text("Anniversaires et dates") }, placeholder = { Text("14/02 Anniversaire Léa\n03/06 Mariage") })
                Hint("Une ligne par date (jj/mm texte), répétée chaque année.")
        }

        // ----- 6. Aperçu et retouche -----
        Section("Aperçu et retouche", Icons.Filled.Visibility, sub = "Page ${sel + 1}/$n · ${CalEngine.label(slots[sel])}") {
            Chips(slots.indices.toList(), sel, { CalEngine.label(slots[it]) }) { s.sel = it }
            Box(
                Modifier.fillMaxWidth().aspectRatio(p.format.w / p.format.h).clip(RoundedCornerShape(6.dp))
                    .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                preview?.let { Image(it.asImageBitmap(), "Aperçu", Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) }
                    ?: androidx.compose.material3.CircularProgressIndicator()
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = sel > 0, onClick = { s.sel = sel - 1 }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Précédente") }
                Text(CalEngine.label(slots[sel]), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                IconButton(enabled = sel < n - 1, onClick = { s.sel = sel + 1 }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Suivante") }
            }
            val cfg = p.page(sel)
            if (slots[sel] != CalSlot.Back && photos.isNotEmpty()) {
                if (cfg.photos.isNotEmpty()) {
                    Label("Photos de la page (touchez pour retirer)")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        cfg.photos.forEach { i ->
                            photos.getOrNull(i)?.let { ph -> CalThumb(ph, 72, selected = true, badge = Icons.Filled.Close) {
                                s.proj = p.withPage(sel, n) { it.copy(photos = it.photos - i) }
                            } }
                        }
                    }
                }
                Label("Ajouter à la page (6 max)")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    photos.forEachIndexed { i, ph ->
                        if (i !in cfg.photos) CalThumb(ph, 56) {
                            s.proj = p.withPage(sel, n) { pg -> pg.copy(photos = (pg.photos + i).takeLast(6)) }
                        }
                    }
                }
                Hint("Une seule photo voulue ? Retirez les autres puis ajoutez-la.")
                Label("Mise en page de cette page")
                Chips(listOf<CalLayout?>(null) + CalLayout.entries, cfg.layout, { it?.label ?: "Comme le thème" }) { l ->
                    s.proj = p.withPage(sel, n) { it.copy(layout = l) }
                }
                Segmented(listOf(false, true), cfg.fit, { if (it) "Photo entière" else "Remplir" }) { v -> s.proj = p.withPage(sel, n) { it.copy(fit = v) } }
                if (!cfg.fit) Segmented(listOf(0, 1, 2), cfg.align, { listOf("Haut", "Centre", "Bas")[it] }) { v -> s.proj = p.withPage(sel, n) { it.copy(align = v) } }
                OutlinedButton(onClick = {
                    s.proj = p.copy(pages = List(n) { k -> p.page(k).copy(layout = cfg.layout, fit = cfg.fit, align = cfg.align) })
                    msg = "Réglages de cadrage appliqués à toutes les pages."
                }) { Text("Appliquer ce cadrage à toutes les pages") }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
