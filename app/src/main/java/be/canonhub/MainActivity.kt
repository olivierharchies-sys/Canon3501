@file:OptIn(ExperimentalMaterial3Api::class)

package be.canonhub

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.print.PrintManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.print.PrintHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class MainActivity : ComponentActivity() {
    private val incoming = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ErrLog.init(this)
        val prefs = PrinterPrefs(this)
        prefs.loadHints()
        UiPrefs.load(prefs)
        Calib.load(this)
        if (savedInstanceState == null) incoming.value = intent
        runCatching { WatchWorker.schedule(this) }
        // Ancienne mise à jour GitHub retirée : annule la tâche planifiée des installations existantes.
        runCatching { androidx.work.WorkManager.getInstance(this).cancelUniqueWork("update") }
        runCatching { Updater.daily(this) }
        setContent {
            AppTheme {
                App(prefs, incoming.value) { incoming.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming.value = intent
    }
}

enum class Screen(val title: String) {
    Home("Imprimo"), Print("Imprimer"), Scan("Numériser"), Copy("Copier"),
    Ink("Encre et état"), Maintenance("Entretien"), Queue("File d'attente"),
    Info("Infos imprimante"), Settings("Réglages"), History("Documents"), Calib("Étalonnage"),
    GpTune("Réglage du pilote"), Calendar("Calendrier photo"), Studio("Créations"),
    Stationery("Papeterie"), Mail("Enveloppes et étiquettes"), PdfFill("Remplir un PDF"), Stats("Statistiques"),
    Search("Rechercher"), Diag("Diagnostic"), Journal("Journal d'impression")
}

fun sharedUri(i: Intent): Uri? = when (i.action) {
    Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
    Intent.ACTION_VIEW -> i.data
    else -> null
}

/** Écrans qui ont un état « busy » conservé (tâche en cours visible ailleurs). */
val JOB_SCREENS = listOf(Screen.Print, Screen.Copy, Screen.Scan, Screen.Calendar, Screen.Studio, Screen.PdfFill, Screen.Mail)
private val TABS = setOf(Screen.Home, Screen.Print, Screen.Copy, Screen.Scan, Screen.History)
private val EDITORS = setOf(Screen.Studio, Screen.Calendar, Screen.PdfFill, Screen.Stationery, Screen.Mail)

@Composable
fun App(prefs: PrinterPrefs, incoming: Intent?, consumed: () -> Unit) {
    // Pile de navigation : retour vers l'écran précédent (et non toujours l'accueil).
    var stack by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(listOf(Screen.Home)) }
    val screen = stack.last()
    val ctx0 = LocalContext.current
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    fun push(s: Screen) { stack = stack.filter { it != s } + s }
    /** Onglet : pile remise à zéro ; autre écran : empilé. */
    fun go(s: Screen) {
        Shortcuts.used(ctx0, s)
        stack = when {
            s == Screen.Home -> listOf(Screen.Home)
            s in TABS -> listOf(Screen.Home, s)
            else -> stack.filter { it != s } + s
        }
    }
    var ip by remember { mutableStateOf(prefs.ip) }
    var shared by remember { mutableStateOf<Uri?>(null) }
    var quick by remember { mutableIntStateOf(0) }
    val store = remember { ScreenStore() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { store.dispose() } }
    val appScope = rememberCoroutineScope()

    // Retour prédictif (Android 14+) : l'écran rétrécit en suivant le geste.
    var backP by remember { mutableFloatStateOf(0f) }
    androidx.activity.compose.PredictiveBackHandler(enabled = stack.size > 1) { progress ->
        try {
            progress.collect { backP = it.progress }
            pop()
        } finally { backP = 0f }
    }

    // Rappel d'entretien actif par défaut : demande l'autorisation des notifications une fois.
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !prefs.askedNotif && (prefs.clogReminder || prefs.inkAlert || UiPrefs.doneNotif) &&
            androidx.core.content.ContextCompat.checkSelfPermission(ctx0, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            prefs.askedNotif = true
            notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        Shortcuts.update(ctx0)
        ActionsWidget.update(ctx0)
        withContext(Dispatchers.IO) { Later.list(ctx0) }
    }

    LaunchedEffect(incoming) {
        val i = incoming ?: return@LaunchedEffect
        sharedUri(i)?.let { shared = it; go(Screen.Print) }
        i.getStringExtra("screen")?.let { s -> runCatching { Screen.valueOf(s) }.getOrNull()?.let { go(it) } }
        // Booléen (tuile, widget) ou texte « true » (raccourci XML).
        if (i.getBooleanExtra("quick", false) || i.getStringExtra("quick") == "true") quick++
        // Widget, raccourci : dernier document imprimé.
        if (i.getBooleanExtra("reprint", false)) {
            val u = LastFile.uri(ctx0)
            if (u != null) { shared = u; go(Screen.Print) } else go(Screen.Print)
        }
        // Journal : réimpression d'une entrée.
        if (i.hasExtra("reprintId")) {
            val id = i.getLongExtra("reprintId", 0L)
            Journal.list(ctx0).firstOrNull { it.id == id }?.let { Journal.uri(ctx0, it) }?.let { shared = it; go(Screen.Print) }
        }
        // « Copier avec la Canon » (partage) : impression directe en copie A4.
        if (i.component?.className?.endsWith("CopyShare") == true) sharedUri(i)?.let { PendingPrint.copy = true }
        // Raccourci de préréglage.
        i.getStringExtra("preset")?.let { j ->
            runCatching { PrintPreset.of(org.json.JSONObject(j)) }.getOrNull()?.let { PendingPrint.preset = it; go(Screen.Print) }
        }
        consumed()
    }

    // Navigation demandée par un écran (diagnostic, recherche…).
    val navReq = Nav.request
    LaunchedEffect(navReq) { navReq?.let { Nav.request = null; go(it) } }

    val snack = remember { androidx.compose.material3.SnackbarHostState() }
    // Scan « 1 clic » (tuile, raccourci, widget) : profil des réglages, enregistré dans Documents.
    LaunchedEffect(quick) {
        if (quick == 0) return@LaunchedEffect
        go(Screen.Home)
        val r = try {
            val (u, mime, f) = QuickScan.run(ctx0)
            go(Screen.History)
            if (f.share) share(ctx0, u, mime)
            "Scan enregistré (${f.type.label}, ${f.dpi} dpi)."
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { "Scan 1 clic : échec (${e.message})" }
        snack.showSnackbar(r)
    }

    // État de l'imprimante partagé, rafraîchi chaque minute quand l'appli est visible.
    val live = remember { PrinterLive() }
    LaunchedEffect(ip, live.tick) {
        live.status = null
        if (ip.isBlank()) return@LaunchedEffect
        val act = ctx0 as? ComponentActivity
        while (true) {
            if (act == null || act.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                val st = runCatching { homeStatus(ip) }.getOrNull()
                live.status = st
                if (st != null) ActionsWidget.update(ctx0, st)
                // Impressions en attente : envoyées dès que l'imprimante répond.
                if (st?.online == true && withContext(Dispatchers.IO) { Later.list(ctx0) }.isNotEmpty()) Later.kick(ctx0)
            }
            kotlinx.coroutines.delay(60_000)
        }
    }

    // Traitements en cours (tous écrans) : écran allumé, notification, fin signalée.
    store.version
    val running = JOB_SCREENS.mapNotNull { sc ->
        if (store.state<Boolean>("${sc.name}.busy")?.value == true) sc to (store.state<String>("${sc.name}.msg")?.value.orEmpty()) else null
    }
    KeepAwake(running.isNotEmpty())
    JobWatch(store, running, screen, snack) { go(it) }

    val clog = prefs.clogReminder && (daysSince(prefs.lastPrint) ?: 0L) >= prefs.clogDays
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val navItems = listOf(
        Triple(Screen.Home, "Accueil", Icons.Filled.Home),
        Triple(Screen.Print, "Imprimer", Icons.Filled.Print),
        Triple(Screen.Copy, "Copier", Icons.Filled.ContentCopy),
        Triple(Screen.Scan, "Numériser", Icons.Filled.DocumentScanner),
        Triple(Screen.History, "Documents", Icons.Filled.Folder),
    )
    androidx.compose.runtime.CompositionLocalProvider(
        LocalSnack provides snack, LocalStore provides store, LocalAppScope provides appScope, LocalPrinter provides live,
    ) {
    Scaffold(snackbarHost = { androidx.compose.material3.SnackbarHost(snack) }, topBar = {
        // Accueil : rien (sinon le contenu passerait sous la barre d'état).
        if (screen != Screen.Home) Column {
            // Écrans principaux : en-tête graphique propre, sans barre de titre.
            if (screen !in TABS) TopAppBar(
                title = { Text(screen.title, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = { pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
                },
            )
            if (screen != Screen.Home) StatusStrip(
                if (screen in TABS) Modifier.statusBarsPadding() else Modifier,
                ip, if (clog) daysSince(prefs.lastPrint) else null,
                running.filter { it.first != screen },
                onMaint = { push(Screen.Maintenance) }, onJob = { go(it) },
            )
        }
    }, bottomBar = {
        if (!wide) androidx.compose.material3.NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
            navItems.forEach { (sc, label, icon) ->
                NavigationBarItem(
                    selected = screen == sc,
                    onClick = { go(sc) },
                    icon = { NavIcon(icon, running.any { it.first == sc }) },
                    label = { Text(label, maxLines = 1) },
                )
            }
        }
    }) { pad ->
        Row(Modifier.fillMaxSize().padding(pad)) {
            // Tablette, paysage : barre latérale.
            if (wide) androidx.compose.material3.NavigationRail(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            ) {
                navItems.forEach { (sc, label, icon) ->
                    androidx.compose.material3.NavigationRailItem(
                        selected = screen == sc, onClick = { go(sc) },
                        icon = { NavIcon(icon, running.any { it.first == sc }) }, label = { Text(label, maxLines = 1) },
                    )
                }
            }
            androidx.compose.foundation.layout.Box(
                Modifier.weight(1f).fillMaxHeight().graphicsLayer {
                    val k = 1f - 0.08f * backP
                    scaleX = k; scaleY = k
                    translationX = 40.dp.toPx() * backP
                    clip = backP > 0f
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp * backP)
                },
            ) {
                androidx.compose.animation.Crossfade(screen, animationSpec = androidx.compose.animation.core.tween(160), label = "nav") { sc ->
                    ScreenHost(sc, prefs, ip, { prefs.ip = it; ip = it.trim() }, shared, { shared = null }, stack, ::go, ::push, ::pop) { u ->
                        shared = u; push(Screen.Print)
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun NavIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, busy: Boolean) {
    androidx.compose.material3.BadgedBox(badge = { if (busy) androidx.compose.material3.Badge() }) { Icon(icon, null) }
}

@Composable
private fun ScreenHost(
    screen: Screen, prefs: PrinterPrefs, ip: String, setIp: (String) -> Unit,
    shared: Uri?, clearShared: () -> Unit, stack: List<Screen>,
    go: (Screen) -> Unit, push: (Screen) -> Unit, pop: () -> Unit,
    toPrint: (Uri) -> Unit,
) {
    val m = Modifier
    val needIp = @Composable { NeedIp(m) { push(Screen.Settings) } }
    // Document venu d'un éditeur : « Modifier » y revient (retour arrière).
    val editFrom = if (screen == Screen.Print) stack.getOrNull(stack.size - 2)?.takeIf { it in EDITORS } else null
    when (screen) {
        Screen.Home -> HomeScreen(m, prefs, ip, setIp, go, push)
        Screen.Print -> PrintScreen(m, prefs, ip, shared, onEdit = editFrom?.let { { pop() } }, editLabel = when (editFrom) {
            Screen.Studio -> "Modifier la création"
            Screen.Calendar -> "Modifier le calendrier"
            Screen.PdfFill -> "Modifier les ajouts"
            else -> "Modifier"
        }, clearShared = clearShared)
        Screen.Scan -> if (ip.isBlank()) needIp() else ScanScreen(m, ip)
        Screen.Copy -> if (ip.isBlank()) needIp() else CopyScreen(m, prefs, ip)
        Screen.Ink -> if (ip.isBlank()) needIp() else InkScreen(m, prefs, ip)
        Screen.Maintenance -> MaintenanceScreen(m, prefs, ip, push)
        Screen.Queue -> if (ip.isBlank()) needIp() else QueueScreen(m, ip)
        Screen.Info -> if (ip.isBlank()) needIp() else InfoScreen(m, ip)
        Screen.Settings -> SettingsScreen(m, prefs, ip, setIp, onGpTune = { push(Screen.GpTune) }) { push(Screen.Calib) }
        Screen.GpTune -> GpTuneScreen(m, prefs, ip)
        Screen.Calib -> CalibScreen(m, ip)
        Screen.History -> HistoryScreen(m)
        Screen.Calendar -> CalendarScreen(m, toPrint)
        Screen.Studio -> StudioScreen(m, prefs, ip, toPrint)
        Screen.Stationery -> StationeryScreen(m, prefs, ip, toPrint)
        Screen.Mail -> MailScreen(m, toPrint)
        Screen.PdfFill -> PdfFillScreen(m, toPrint)
        Screen.Stats -> StatsScreen(m)
        Screen.Search -> SearchScreen(m)
        Screen.Diag -> DiagScreen(m, ip)
        Screen.Journal -> JournalScreen(m)
    }
}

/** Fin d'un traitement : vibration, bandeau (autre écran) ou notification (appli en arrière-plan). */
@Composable
private fun JobWatch(store: ScreenStore, running: List<Pair<Screen, String>>, current: Screen, snack: androidx.compose.material3.SnackbarHostState, go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val prev = remember { mutableStateOf(emptySet<Screen>()) }
    val now = running.map { it.first }.toSet()
    val head = running.firstOrNull()
    LaunchedEffect(head?.first, head?.second) { head?.let { ScanService.progress(ctx, it.first.title, it.second) } }
    LaunchedEffect(now) {
        val done = prev.value - now
        prev.value = now
        done.forEach { sc ->
            val text = (Results.take(sc.name) ?: store.state<String>("${sc.name}.msg")?.value.orEmpty()).ifBlank { "Terminé." }
            val bad = text.contains("chec", ignoreCase = true) || text.startsWith("Annul")
            if (bad) Buzz.err(view) else Buzz.ok(view)
            if (!UiPrefs.doneNotif) return@forEach
            val visible = (ctx as? ComponentActivity)?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) != false
            if (!visible) DoneNotif.show(ctx, sc, text)
            else if (sc != current && sc != Screen.Scan) launch {
                if (snack.showSnackbar("${sc.title} : $text", "Voir", duration = androidx.compose.material3.SnackbarDuration.Short) ==
                    androidx.compose.material3.SnackbarResult.ActionPerformed
                ) go(sc)
            }
        }
    }
}

// ---------- Accueil : voir Home.kt ----------

/** État de l'imprimante affiché en tête de l'accueil. */
data class HomeStatus(val online: Boolean, val model: String, val ipp: Boolean)

suspend fun homeStatus(ip: String): HomeStatus = withContext(Dispatchers.IO) {
    val online = portOpen(ip, 515, 1500) || portOpen(ip, 80, 1500)
    val model = if (!online) "" else runCatching {
        Bjnp.fields(Bjnp.deviceId(ip)).firstOrNull { it.first == "MDL" || it.first == "MODEL" }?.second
    }.getOrNull().orEmpty()
    HomeStatus(online, model, online && portOpen(ip, 631, 1000))
}

/** Premier démarrage : recherche automatique de l'imprimante sur le Wi-Fi, sinon saisie manuelle. */
@Composable
fun FirstRun(setIp: (String) -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<Discovery.Found>?>(null) }
    suspend fun search() {
        busy = true
        found = runCatching { Discovery.search(ctx, 6) }.getOrDefault(emptyList())
            .sortedByDescending { it.name.contains("Canon", true) }
        busy = false
    }
    LaunchedEffect(Unit) { search() }
    Text("Bienvenue", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Hint("1. Allumez l'imprimante.  2. Téléphone sur le même Wi-Fi.  3. Choisissez-la ci-dessous.")
    if (busy) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Hint("Recherche sur le Wi-Fi…")
    }
    found?.forEach { f ->
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
            val p = PrinterPrefs(ctx)
            p.addProfile(f.name, f.ip)
            p.applyHints(f)
            setIp(f.ip)
        }) { Text("${f.name} · ${f.ip}") }
    }
    if (found?.isEmpty() == true && !busy) Hint("Aucune imprimante trouvée.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = !busy, onClick = { scope.launch { search() } }) { Text("Relancer") }
        Button(onClick = onSettings) { Text("Saisir l'adresse") }
    }
}

/** Imprimante hors ligne : recherche mDNS d'une Canon à une autre adresse (IP changée par la box). */
@Composable
fun FindPrinter(ip: String, setIp: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    suspend fun search() {
        busy = true; msg = "Recherche sur le Wi-Fi…"
        val found = runCatching { Discovery.search(ctx, 6) }.getOrDefault(emptyList())
            .filter { it.ip != ip && (it.name.contains("Canon", true) || it.services.any { s -> s.txt["mfg"].orEmpty().contains("Canon", true) }) }
        msg = if (found.isEmpty()) "Aucune Canon trouvée. Imprimante allumée et sur le même Wi-Fi ?" else ""
        if (found.isNotEmpty()) {
            android.widget.Toast.makeText(ctx, "Imprimante retrouvée : ${found[0].ip}", android.widget.Toast.LENGTH_LONG).show()
            setIp(found[0].ip)
        }
        busy = false
    }
    // Recherche automatique dès que l'imprimante est vue hors ligne.
    LaunchedEffect(ip) { search() }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        OutlinedButton(enabled = !busy, onClick = { scope.launch { search() } }) {
            Icon(Icons.Filled.Search, null, Modifier.size(18.dp))
            Text(" Retrouver l'imprimante")
        }
    }
    if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall)
}

@Composable
fun NeedIp(m: Modifier, onSettings: () -> Unit) {
    Column(m.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Renseignez d'abord l'adresse IP de l'imprimante.")
        Button(onClick = onSettings) { Text("Ouvrir les réglages") }
    }
}

// ---------- Outils communs ----------

fun markPrint(ctx: Context) {
    val p = PrinterPrefs(ctx)
    p.lastPrint = System.currentTimeMillis()
    p.bump("prints")
}

/** Impression par la fenêtre Android (service Canon / Mopria). */
fun androidPrint(ctx: Context, uri: Uri, mime: String) {
    val name = "Canon-${System.currentTimeMillis() / 1000}"
    if (mime == "application/pdf") {
        val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
        pm.print(name, PdfPrintAdapter(ctx.applicationContext, uri, name), null)
    } else {
        PrintHelper(ctx).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }.printBitmap(name, uri)
    }
    markPrint(ctx)
}

/** Appli Canon PRINT Inkjet/SELPHY. */
const val CANON_PRINT = "jp.co.canon.bsd.ad.pixmaprint"

/** Fenêtre Android avec les réglages de l'appli : format, orientation, couleur, brouillon, pages par feuille. */
suspend fun androidPrintOpts(ctx: Context, uri: Uri, mime: String, o: PrintOpts): String {
    val (u, land) = if (PrintPrep.needsPrep(mime, o)) {
        withContext(Dispatchers.IO) { PrintPrep.prepare(ctx, uri, mime, o) }.let { Uri.fromFile(it.first) to it.second }
    } else uri to (o.orient == Orient.Landscape)
    val name = "Canon-${System.currentTimeMillis() / 1000}"
    val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
    pm.print(name, PdfPrintAdapter(ctx.applicationContext, u, name), PrintPrep.attributes(o, land))
    markPrint(ctx)
    return "Fenêtre d'impression ouverte. " + o.reminder()
}

fun printBitmap(ctx: Context, name: String, bmp: Bitmap) {
    PrintHelper(ctx).apply {
        scaleMode = PrintHelper.SCALE_MODE_FIT
        colorMode = PrintHelper.COLOR_MODE_COLOR
    }.printBitmap(name, Calib.fixA4(bmp))
    markPrint(ctx)
}

/** Impression directe IPP ; convertit les images non JPEG. */
suspend fun directPrint(ctx: Context, ip: String, uri: Uri, mime: String, copies: Int, color: Boolean): String {
    val (data, fmt) = withContext(Dispatchers.IO) {
        val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("fichier illisible")
        if (mime == "application/pdf" || mime == "image/jpeg") raw to mime
        else {
            val b = Images.decode(raw, 3508) ?: throw IOException("image illisible")
            Images.jpeg(b) to "image/jpeg"
        }
    }
    val id = Ipp.printDoc(ip, data, fmt, "Canon", copies, color)
    markPrint(ctx)
    return "Envoyé directement (tâche $id)."
}

fun share(ctx: Context, uri: Uri, mime: String) {
    ctx.startActivity(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Partager",
        ),
    )
}

@Composable
fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f))
        OutlinedButton(enabled = value > range.first, onClick = { onChange(value - 1) }) { Text("−") }
        Text("$value", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(enabled = value < range.last, onClick = { onChange(value + 1) }) { Text("+") }
    }
}

@Composable
fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Titre + rangée de puces défilante, une seule sélection. */
@Composable
fun <T> OptChips(title: String, items: List<T>, sel: T, label: (T) -> String, on: (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { v -> FilterChip(selected = v == sel, onClick = { on(v) }, label = { Text(label(v)) }) }
    }
}

@Composable
fun ColorChips(color: Boolean, onColor: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = color, onClick = { onColor(true) }, label = { Text("Couleur") })
        FilterChip(selected = !color, onClick = { onColor(false) }, label = { Text("Noir et blanc") })
    }
}
