package be.canonhub

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Mise à jour depuis les « Releases » GitHub du dépôt (publiées par la CI, tag v<versionCode>).
 * Installation par PackageInstaller : sans confirmation dès Android 12 si l'appli s'est elle-même installée.
 */
object Updater {
    const val PREFS = "update"
    private const val REPO = "olivierharchies-sys/canon3501"
    private const val CHANNEL = "update"
    private const val NOTIF = 40

    /** Vrai quand l'utilisateur lance la mise à jour depuis l'appli (confirmation affichée directement). */
    @Volatile var interactive = false

    data class Release(val code: Int, val name: String, val notes: String, val url: String, val size: Long)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun auto(ctx: Context) = prefs(ctx).getBoolean("auto", true)
    fun setAuto(ctx: Context, v: Boolean) { prefs(ctx).edit().putBoolean("auto", v).apply(); schedule(ctx) }
    fun autoInstall(ctx: Context) = prefs(ctx).getBoolean("autoInstall", true)
    fun setAutoInstall(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("autoInstall", v).apply()

    fun current(ctx: Context): Long = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode

    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    /** Dernière version publiée, ou null si aucune. */
    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (c.responseCode == 404) return@withContext null
            if (c.responseCode != 200) error("GitHub : erreur ${c.responseCode}")
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            val code = o.optString("tag_name").removePrefix("v").toIntOrNull() ?: return@withContext null
            val assets = o.optJSONArray("assets") ?: return@withContext null
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") } ?: return@withContext null
            Release(code, o.optString("name"), o.optString("body"), apk.getString("browser_download_url"), apk.optLong("size"))
        } finally { c.disconnect() }
    }

    /** Version plus récente que celle installée, ou null. */
    suspend fun check(ctx: Context): Release? = latest()?.takeIf { it.code > current(ctx) }

    /** Télécharge l'APK (progression 0..1). */
    suspend fun download(ctx: Context, r: Release, progress: (Float) -> Unit = {}): File = withContext(Dispatchers.IO) {
        val f = File(ctx.cacheDir, "update.apk")
        val c = URL(r.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        try {
            if (c.responseCode != 200) error("téléchargement : erreur ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: r.size
            c.inputStream.use { i ->
                f.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = i.read(buf); if (n < 0) break
                        o.write(buf, 0, n); done += n
                        if (total > 0) progress(done.toFloat() / total)
                    }
                }
            }
        } finally { c.disconnect() }
        f
    }

    /** Lance l'installation. Le résultat arrive dans [UpdateReceiver]. */
    fun install(ctx: Context, apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                s.fsync(out)
            }
            val i = Intent(ctx, UpdateReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, id, i, flags).intentSender)
        }
    }

    fun notify(ctx: Context, title: String, text: String, tap: PendingIntent? = null) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Mises à jour", NotificationManager.IMPORTANCE_DEFAULT))
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title).setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(tap ?: Notif.openApp(ctx, Screen.Settings, NOTIF))
        NotificationManagerCompat.from(ctx).notify(NOTIF, b.build())
    }

    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (!auto(ctx)) { wm.cancelUniqueWork("update"); return }
        val net = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
        val req = PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS).setConstraints(net).build()
        wm.enqueueUniquePeriodicWork("update", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Vérification en arrière-plan : installe si autorisé, sinon prévient (une fois par version). */
    suspend fun background(ctx: Context) {
        val r = check(ctx) ?: return
        val p = prefs(ctx)
        if (autoInstall(ctx) && canInstall(ctx)) {
            interactive = false
            install(ctx, download(ctx, r))
        } else if (p.getInt("notified", 0) != r.code) {
            p.edit().putInt("notified", r.code).apply()
            notify(ctx, "Mise à jour disponible : ${r.name}", "Touchez pour l'installer (Réglages).")
        }
    }
}

class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result =
        if (runCatching { Updater.background(applicationContext) }.isSuccess) Result.success() else Result.retry()
}

/** Résultat de l'installation (ou demande de confirmation). */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (Updater.interactive) runCatching { ctx.startActivity(confirm) }
                else Updater.notify(
                    ctx, "Mise à jour prête", "Touchez pour installer la nouvelle version.",
                    PendingIntent.getActivity(ctx, 41, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                )
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> Updater.notify(
                ctx, "Mise à jour échouée",
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Erreur inconnue",
            )
        }
    }
}
