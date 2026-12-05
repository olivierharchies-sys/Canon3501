package be.canonhub

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Vérification des « Releases » GitHub (tag v<versionCode>).
 * Pas d'installation par l'appli : le lien de l'APK s'ouvre dans le navigateur (aucune permission sensible).
 */
object Updater {
    private const val REPO = "olivierharchies-sys/canon3501"
    private const val NOTIF = 6

    data class Release(val code: Int, val name: String, val notes: String, val url: String)

    fun current(ctx: Context): Long = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode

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
            Release(code, o.optString("name"), o.optString("body"), apk.getString("browser_download_url"))
        } finally { c.disconnect() }
    }

    /** Version plus récente que celle installée, ou null. */
    suspend fun check(ctx: Context): Release? = latest()?.takeIf { it.code > current(ctx) }

    /** Au démarrage, une fois par jour : notification si une nouvelle version est publiée (une seule fois par version). */
    fun daily(ctx: Context) {
        val app = ctx.applicationContext
        val sp = app.getSharedPreferences("update", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - sp.getLong("lastCheck", 0L) < 24 * 3_600_000L) return
        sp.edit().putLong("lastCheck", now).apply()
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            val r = runCatching { check(app) }.getOrNull() ?: return@launch
            if (sp.getInt("notified", 0) == r.code) return@launch
            sp.edit().putInt("notified", r.code).apply()
            Notif.show(app, NOTIF, "Nouvelle version : ${r.name}", "Réglages › Mises à jour › Télécharger.", screen = Screen.Settings)
        }
    }

    /** Ouvre le lien de l'APK dans le navigateur : téléchargement puis installation par Android. */
    fun open(ctx: Context, r: Release) = ctx.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(r.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
