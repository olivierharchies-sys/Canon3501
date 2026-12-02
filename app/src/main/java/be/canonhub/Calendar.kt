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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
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
    var name by mutableStateOf("")
    var dpi by mutableIntStateOf(300)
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
    val scope = keepScope("Calendar")
    val s = CalStore
    val p = s.proj
    val photos = s.photos
    var busy by keep("Calendar.busy") { mutableStateOf(false) }
    var msg by keep("Calendar.msg") { mutableStateOf("") }
    val slots = remember(p.format, p.year, p.start, p.cover) { CalEngine.slots(p) }
    val sel = s.sel.coerceIn(0, slots.lastIndex)
    val n = slots.size

    fun assist(suggest: Boolean) {
        var np = CalAssist.compose(s.proj, s.photos)
        if (suggest && s.photos.isNotEmpty()) {
            val (i, why) = CalAssist.suggest(s.photos)
            np = np.copy(st = CAL_PRESETS[i].st.keep(np.st), preset = i)
            s.why = why
        }
        s.proj = np
    }
    /** Changement de format ou de dates : répartition refaite. */
    fun setRecompose(np: CalProj) { s.proj = np; if (s.photos.isNotEmpty()) assist(false); s.sel = 0 }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        uris.forEach { CalProjects.persist(ctx, it) }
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
    val pv by produceState<Pair<Bitmap, List<CalHit>>?>(null, p, photos, sel) {
        value = withContext(Dispatchers.Default) { CalEngine.previewHits(ctx, p, photos, sel, 1000) }
    }
    val preview = pv?.first
    val hitsNow by rememberUpdatedState(pv?.second.orEmpty())
    var drag by remember { mutableStateOf(false) }
    var boxW by remember { mutableIntStateOf(1) }
    var saved by remember { mutableStateOf(CalProjects.list(ctx)) }
    var confirmDel by remember { mutableStateOf<String?>(null) }

    fun projName() = s.name.trim().ifBlank { p.title.trim().ifBlank { "Calendrier ${p.year}" } }

    fun saveProj() {
        scope.launch {
            busy = true; msg = "Enregistrement du projet…"
            msg = try {
                val nm = projName()
                s.photos = withContext(Dispatchers.IO) { CalProjects.save(ctx, nm, s.proj, s.photos) }
                s.name = nm
                saved = withContext(Dispatchers.IO) { CalProjects.list(ctx) }
                "Projet « $nm » enregistré."
            } catch (e: Throwable) { "Échec : ${e.message ?: e.javaClass.simpleName}" }
            busy = false
        }
    }

    fun openProj(sv: CalSaved) {
        scope.launch {
            busy = true; msg = "Ouverture…"
            msg = try {
                val (nm, np, ph) = withContext(Dispatchers.IO) { CalProjects.load(sv) }
                val lost = withContext(Dispatchers.IO) {
                    ph.count { x -> runCatching { ctx.contentResolver.openInputStream(x.uri)?.close() != null }.getOrDefault(false).not() }
                }
                s.photos = ph; s.proj = np; s.name = nm; s.composed = true; s.sel = 0; s.why = null
                if (lost > 0) "« $nm » ouvert : $lost photo(s) introuvable(s), remplacez-les." else "« $nm » ouvert."
            } catch (e: Throwable) { "Échec : ${e.message ?: e.javaClass.simpleName}" }
            busy = false
        }
    }

    /** Vacances officielles téléchargées ; repli sur le calcul hors ligne. */
    fun fetchVac(kind: Int) {
        scope.launch {
            busy = true; msg = "Téléchargement des vacances officielles…"
            val pp = s.proj
            msg = try {
                val (txt, nb) = withContext(Dispatchers.IO) { CalVac.fetch(kind, pp.year, pp.start) }
                s.proj = s.proj.copy(vac = txt)
                "$nb période(s) officielle(s) ${if (kind == 1) "FWB" else "flamandes"} mises à jour" +
                    (if (txt.contains("(estimé)")) " ; années non publiées : estimées." else ".")
            } catch (e: Throwable) {
                s.proj = s.proj.copy(vac = CalVac.preset(kind, pp.year, pp.start))
                "Hors ligne ou indisponible (${e.message ?: e.javaClass.simpleName}) : dates calculées, à vérifier."
            }
            busy = false
        }
    }

    fun exportJpeg() {
        scope.launch {
            busy = true; msg = "Export des images…"
            msg = try {
                val folder = "Calendriers/" + projName().replace(Regex("""[\\/:*?"<>|]"""), "_")
                var k = 0
                withContext(Dispatchers.IO) {
                    CalEngine.jpegs(ctx, s.proj, s.photos, s.dpi, { t -> scope.launch { msg = t } }) { nm, bytes ->
                        Output.save(ctx, OutType.JPEG, folder, nm) { it.write(bytes) }; k++
                    }
                }
                "$k image(s) JPEG ${s.dpi} ppp : Images/Canon/$folder"
            } catch (e: OutOfMemoryError) { "Mémoire insuffisante : essayez 200 ppp." }
            catch (e: Throwable) { "Échec : ${e.message ?: e.javaClass.simpleName}" }
            busy = false
        }
    }
    val thumbSlot = slots.indexOfFirst { it is CalSlot.Month || it is CalSlot.YearPage || it is CalSlot.Week || it is CalSlot.Card }.coerceAtLeast(0)
    val presetThumbs by produceState<List<Bitmap?>>(emptyList(), p.format, p.year, p.start, p.cover, p.holidays, p.page(thumbSlot).copy(focus = emptyMap(), caption = ""), photos.size, CalStyle().keep(p.st)) {
        value = withContext(Dispatchers.Default) {
            CAL_PRESETS.map { pr -> runCatching { CalEngine.preview(ctx, p.copy(st = pr.st.keep(p.st)), photos, thumbSlot, 260) }.getOrNull() }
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
                        s.proj = p.copy(pages = p.pages.map { pg -> pg.dropGlobal(i) })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pick() }, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.AddPhotoAlternate, null); Spacer(Modifier.width(6.dp)); Text("Ajouter")
                }
                if (photos.isNotEmpty()) OutlinedButton(onClick = {
                    s.photos = emptyList(); s.proj = p.copy(pages = emptyList()); s.composed = false; s.why = null; s.name = ""; msg = ""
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
                    val on = p.preset == i && p.st == pr.st.keep(p.st)
                    Column(Modifier.width(96.dp).clickable { s.proj = p.copy(st = pr.st.keep(p.st), preset = i) },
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
                Label("Couleur d'accent")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val themeAcc = CAL_PALS[p.st.pal].accent
                    (listOf<Long?>(null) + CAL_ACCENTS).forEach { a ->
                        val on = p.st.accent == a
                        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(a?.toInt() ?: themeAcc))
                            .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable { s.proj = p.copy(st = p.st.copy(accent = a), preset = -1) },
                            contentAlignment = Alignment.Center) {
                            if (a == null) Text("T", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Hint("« T » : couleur du thème. Mois, jours et titres prennent l'accent.")
                Label("Fond")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val th = CAL_PALS[p.st.pal]
                    (listOf<Long?>(null) + CAL_BGS).forEach { b ->
                        val on = p.st.bg == b
                        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(b?.toInt() ?: th.bg))
                            .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable { s.proj = p.copy(st = p.st.copy(bg = b), preset = -1) },
                            contentAlignment = Alignment.Center) {
                            if (b == null) Text("T", color = Color(th.ink), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Chips(CalPattern.entries, p.st.pattern, { it.label }) { s.proj = p.copy(st = p.st.copy(pattern = it), preset = -1) }
                Toggle("Photo de la page floutée en fond", p.st.blurBg) { s.proj = p.copy(st = p.st.copy(blurBg = it), preset = -1) }
                Label("Police")
                Chips(CalFont.entries, p.st.font, { it.label }) { s.proj = p.copy(st = p.st.copy(font = it), preset = -1) }
                Label("Taille des titres")
                Segmented(listOf(0, 1, 2), p.st.titleSize, { listOf("Petit", "Normal", "Grand")[it] }) { s.proj = p.copy(st = p.st.copy(titleSize = it)) }
                Label("Filtre photo (toutes les pages)")
                Chips(CalFilter.entries, p.st.filter, { it.label }) { s.proj = p.copy(st = p.st.copy(filter = it), preset = -1) }
                Label("Semaine")
                Segmented(listOf(false, true), p.st.sunday, { if (it) "Dimanche → samedi" else "Lundi → dimanche" }) { s.proj = p.copy(st = p.st.copy(sunday = it)) }
                Toggle("Cases pour écrire", p.st.boxes) { s.proj = p.copy(st = p.st.copy(boxes = it)) }
                Toggle("Numéros de semaine", p.st.weekNums) { s.proj = p.copy(st = p.st.copy(weekNums = it)) }
                Toggle("Phases de lune", p.st.moon) { s.proj = p.copy(st = p.st.copy(moon = it)) }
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
                Toggle("Fêtes et repères (mères, pères, Saint-Valentin, heure d'été…)", p.feasts) { s.proj = p.copy(feasts = it) }
                Label("Vacances scolaires (bandeau)")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { fetchVac(1) }) {
                        Icon(Icons.Filled.CloudDownload, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Officiel FWB")
                    }
                    OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { fetchVac(2) }) { Text("Officiel Flandre") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { s.proj = p.copy(vac = CalVac.preset(1, p.year, p.start)); msg = "Vacances FWB calculées (hors ligne) : à vérifier." }) {
                        Icon(Icons.Filled.BeachAccess, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Calcul FWB")
                    }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { s.proj = p.copy(vac = CalVac.preset(2, p.year, p.start)); msg = "Vacances flamandes calculées (hors ligne) : à vérifier." }) { Text("Calcul Fl.") }
                    OutlinedButton(enabled = p.vac.isNotBlank(), modifier = Modifier.weight(1f), onClick = { s.proj = p.copy(vac = "") }) { Text("Effacer") }
                }
                OutlinedTextField(p.vac, { s.proj = p.copy(vac = it) }, Modifier.fillMaxWidth(), minLines = 2,
                    label = { Text("Périodes de vacances") }, placeholder = { Text("20/10/2025-02/11/2025 Congé d'automne") })
                Hint("« Officiel » : dates publiées par la Communauté (via OpenHolidays API, Internet requis). « Calcul » : règles du calendrier, hors ligne, à vérifier. France : saisie manuelle. Sans année = chaque année.")
                if (p.format.kind == CalKind.Month) Toggle("Page de couverture", p.cover) { setRecompose(p.copy(cover = it)) }
                OutlinedTextField(p.title, { s.proj = p.copy(title = it) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Titre (couverture, annuel)") }, placeholder = { Text("Famille Dupont") })
                OutlinedTextField(p.events, { s.proj = p.copy(events = it) }, Modifier.fillMaxWidth(), minLines = 3,
                    label = { Text("Anniversaires et dates") }, placeholder = { Text("14/02 Fête de Léa\n14/02/1990 Léa\n03/06/2027 Mariage") })
                Hint("Une ligne par date. jj/mm : chaque année. jj/mm/aaaa passée : chaque année avec l'âge. Année du calendrier ou future : une seule fois.")
        }

        // ----- 6. Aperçu et retouche -----
        Section("Aperçu et retouche", Icons.Filled.Visibility, sub = "Page ${sel + 1}/$n · ${CalEngine.label(slots[sel])}") {
            Chips(slots.indices.toList(), sel, { CalEngine.label(slots[it]) }) { s.sel = it }
            if (photos.isNotEmpty() && slots[sel] != CalSlot.Back) Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = drag, onClick = { drag = !drag }, label = { Text("Cadrer au doigt") },
                    leadingIcon = { Icon(Icons.Filled.PanTool, null, Modifier.size(18.dp)) })
                Spacer(Modifier.weight(1f))
                if (p.page(sel).focus.isNotEmpty()) TextButton(onClick = { s.proj = p.withPage(sel, n) { it.copy(focus = emptyMap()) } }) { Text("Recentrer") }
            }
            if (drag) Hint(if (p.page(sel).fit) "« Photo entière » active : choisissez « Remplir » pour cadrer." else "Glissez une photo pour la déplacer, pincez pour zoomer.")
            Box(
                Modifier.fillMaxWidth().aspectRatio(p.format.w / p.format.h).clip(RoundedCornerShape(6.dp))
                    .border(BorderStroke(if (drag) 2.dp else 1.dp, if (drag) CalBrand[0] else MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .onSizeChanged { boxW = it.width }
                    .then(if (!drag) Modifier else Modifier.pointerInput(sel, n) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val k = s.proj.format.w / boxW.coerceAtLeast(1)
                            val h = hitsNow.lastOrNull { it.r.contains(down.position.x * k, down.position.y * k) } ?: return@awaitEachGesture
                            down.consume()
                            val pg0 = s.proj.page(sel)
                            var fo = pg0.focus[h.idx] ?: CalFocus(0.5f, pg0.align.coerceIn(0, 2) / 2f, 1f)
                            val z0 = fo.zoom
                            do {
                                val ev = awaitPointerEvent()
                                val pan = ev.calculatePan(); val zm = ev.calculateZoom()
                                val zr = fo.zoom / z0
                                val slx = h.dw * zr - h.r.width(); val sly = h.dh * zr - h.r.height()
                                fo = CalFocus(
                                    if (slx > 0.01f) (fo.x - pan.x * k / slx).coerceIn(0f, 1f) else fo.x,
                                    if (sly > 0.01f) (fo.y - pan.y * k / sly).coerceIn(0f, 1f) else fo.y,
                                    (fo.zoom * zm).coerceIn(1f, 4f),
                                )
                                val f2 = fo
                                s.proj = s.proj.withPage(sel, n) { it.copy(focus = it.focus + (h.idx to f2)) }
                                ev.changes.forEach { it.consume() }
                            } while (ev.changes.any { it.pressed })
                        }
                    }),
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
                Label("Filtre de cette page")
                Chips(listOf<CalFilter?>(null) + CalFilter.entries, cfg.filter, { it?.label ?: "Comme le thème" }) { v ->
                    s.proj = p.withPage(sel, n) { it.copy(filter = v) }
                }
                OutlinedTextField(cfg.caption, { v -> s.proj = p.withPage(sel, n) { it.copy(caption = v) } }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Légende sur la photo (vide = aucune)") }, placeholder = { Text("Vacances à la mer") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = sel > 0, modifier = Modifier.weight(1f), onClick = {
                        val a = p.page(sel - 1); val b = p.page(sel)
                        s.proj = p.withPage(sel - 1, n) { b }.withPage(sel, n) { a }; s.sel = sel - 1
                    }) { Text("◀ Échanger") }
                    OutlinedButton(enabled = sel < n - 1, modifier = Modifier.weight(1f), onClick = {
                        val a = p.page(sel + 1); val b = p.page(sel)
                        s.proj = p.withPage(sel + 1, n) { b }.withPage(sel, n) { a }; s.sel = sel + 1
                    }) { Text("Échanger ▶") }
                }
                OutlinedButton(onClick = {
                    s.proj = p.copy(pages = List(n) { k -> p.page(k).copy(layout = cfg.layout, fit = cfg.fit, align = cfg.align, filter = cfg.filter) })
                    msg = "Cadrage et filtre appliqués à toutes les pages."
                }) { Text("Appliquer cadrage et filtre à toutes les pages") }
            }
        }
        // ----- 7. Projets -----
        Fold("Projets enregistrés", Icons.Filled.FolderOpen, sub = (if (s.name.isNotBlank()) "${s.name} · " else "") + "${saved.size} projet(s)") {
            OutlinedTextField(s.name, { s.name = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Nom du projet") }, placeholder = { Text(projName()) })
            OutlinedButton(enabled = photos.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth(), onClick = { saveProj() }) {
                Icon(Icons.Filled.Save, null); Spacer(Modifier.width(6.dp)); Text("Enregistrer le projet")
            }
            Hint("Même nom = projet remplacé. Photos sans accès durable : copie dans l'appli.")
            saved.forEach { sv ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable(enabled = !busy) { openProj(sv) }) {
                        Text(sv.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Hint("${sv.photos} photo(s) · " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(sv.date)))
                    }
                    IconButton(enabled = !busy, onClick = { openProj(sv) }) { Icon(Icons.Filled.FolderOpen, "Ouvrir") }
                    if (confirmDel == sv.dir.name) TextButton(onClick = {
                        CalProjects.delete(sv); confirmDel = null; saved = CalProjects.list(ctx); msg = "Projet supprimé."
                    }) { Text("Supprimer ?", color = MaterialTheme.colorScheme.error) }
                    else IconButton(onClick = { confirmDel = sv.dir.name }) { Icon(Icons.Filled.Delete, "Supprimer") }
                }
            }
        }

        // ----- 8. Export imprimeur -----
        Fold("Export pour un imprimeur", Icons.Filled.PhotoLibrary, sub = "JPEG ${s.dpi} ppp · ${p.format.w.toInt()}×${p.format.h.toInt()} mm") {
            Segmented(listOf(200, 300), s.dpi, { "$it ppp" }) { s.dpi = it }
            OutlinedButton(enabled = photos.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth(), onClick = { exportJpeg() }) {
                Icon(Icons.Filled.PhotoLibrary, null); Spacer(Modifier.width(6.dp)); Text("Exporter les pages en JPEG")
            }
            Hint("Une image par page au format réel (sans planche ni réduction), résolution inscrite dans le fichier. Dossier : Images/Canon/Calendriers.")
        }
        Spacer(Modifier.height(4.dp))
    }
}
