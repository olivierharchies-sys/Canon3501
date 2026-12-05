package be.canonhub

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Sauvegarde / restauration de tous les paramètres de l'appli.
 * Contenu : tous les SharedPreferences de l'appli + fichiers de réglages (référence buses).
 * Les projets (calendriers, créations) et documents ne sont pas inclus.
 */
object Backup {
    private const val FORMAT = "canonhub-backup"
    private const val VERSION = 1

    /** Fichiers de réglages dans filesDir. */
    private val FILES = listOf("nozzle_ref.txt")

    /**
     * Préférences ignorées : bibliothèques tierces, propres à ce téléphone (mises à jour),
     * file « Imprimer plus tard » (ses documents ne sont pas transférés).
     */
    private fun ignored(name: String) =
        name == Updater.PREFS || name == "later" || name.startsWith("com.google") || name.startsWith("androidx") || name.startsWith("WebView") ||
            name.startsWith("_") || name.contains("mlkit", true) || name.contains("firebase", true)

    private fun prefNames(ctx: Context): List<String> =
        File(ctx.applicationInfo.dataDir, "shared_prefs").listFiles()
            ?.filter { it.name.endsWith(".xml") }
            ?.map { it.name.removeSuffix(".xml") }
            ?.filterNot(::ignored)
            ?.sorted()
            .orEmpty()

    fun suggestedName(): String {
        val d = java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", java.util.Locale.ROOT).format(java.util.Date())
        return "canon-reglages_$d.json"
    }

    /** Écrit la sauvegarde. Renvoie un résumé. */
    fun export(ctx: Context, uri: Uri): String {
        val root = toJson(ctx)
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(root.toString(1).toByteArray()) }
            ?: error("écriture impossible")
        val prefs = root.getJSONObject("prefs")
        val keys = prefs.keys().asSequence().sumOf { prefs.getJSONObject(it).length() }
        return "Sauvegarde créée : ${prefs.length()} groupes, $keys réglages, ${root.getJSONObject("files").length()} fichier(s)."
    }

    /** Tous les réglages en JSON (fichier ou transfert vers un autre téléphone). */
    fun toJson(ctx: Context): JSONObject {
        val prefs = JSONObject()
        prefNames(ctx).forEach { n ->
            val o = JSONObject()
            ctx.getSharedPreferences(n, Context.MODE_PRIVATE).all.forEach { (k, v) ->
                // Mot de passe de l'imprimante : jamais exporté (chiffré par une clé propre au téléphone).
                if (n == "printer" && k.startsWith("ruiPwd")) return@forEach
                val e = when (v) {
                    is Boolean -> JSONObject().put("t", "b").put("v", v)
                    is Int -> JSONObject().put("t", "i").put("v", v)
                    is Long -> JSONObject().put("t", "l").put("v", v)
                    is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                    is String -> JSONObject().put("t", "s").put("v", v)
                    is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(v.map { it.toString() }))
                    else -> null
                }
                if (e != null) o.put(k, e)
            }
            if (o.length() > 0) prefs.put(n, o)
        }
        val files = JSONObject()
        FILES.forEach { f ->
            val file = File(ctx.filesDir, f)
            if (file.isFile) files.put(f, Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
        }
        return JSONObject()
            .put("format", FORMAT).put("version", VERSION)
            .put("date", System.currentTimeMillis())
            .put("app", runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "")
            .put("prefs", prefs).put("files", files)
    }

    /** Lit et vérifie la sauvegarde sans rien appliquer. */
    fun read(ctx: Context, uri: Uri): JSONObject {
        val txt = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: error("lecture impossible")
        return parse(txt)
    }

    /** Vérifie un contenu de sauvegarde (fichier ou transfert). */
    fun parse(txt: String): JSONObject {
        val o = runCatching { JSONObject(txt) }.getOrElse { error("fichier illisible") }
        require(o.optString("format") == FORMAT) { "ce fichier n'est pas une sauvegarde Canon" }
        require(o.optInt("version") in 1..VERSION) { "version de sauvegarde non prise en charge" }
        return o
    }

    fun describe(o: JSONObject): String {
        val d = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(o.optLong("date")))
        val p = o.optJSONObject("prefs")
        val n = p?.keys()?.asSequence()?.sumOf { p.getJSONObject(it).length() } ?: 0
        val v = o.optString("app").ifBlank { "?" }
        return "Sauvegarde du $d (version $v) : $n réglages. Les réglages actuels seront remplacés."
    }

    /** Remplace tous les réglages par ceux de la sauvegarde. */
    fun restore(ctx: Context, o: JSONObject) {
        val prefs = o.optJSONObject("prefs") ?: JSONObject()
        val names = prefNames(ctx).toSet() + prefs.keys().asSequence().filterNot(::ignored).toSet()
        val granted = ctx.contentResolver.persistedUriPermissions.map { it.uri.toString() }.toSet()
        names.forEach { n ->
            val ed = ctx.getSharedPreferences(n, Context.MODE_PRIVATE).edit().clear()
            prefs.optJSONObject(n)?.let { po ->
                po.keys().forEach { k ->
                    val e = po.getJSONObject(k)
                    when (e.optString("t")) {
                        "b" -> ed.putBoolean(k, e.getBoolean("v"))
                        "i" -> ed.putInt(k, e.getInt("v"))
                        "l" -> ed.putLong(k, e.getLong("v"))
                        "f" -> ed.putFloat(k, e.getDouble("v").toFloat())
                        "s" -> {
                            val s = e.getString("v")
                            // Dossier de copie auto : gardé seulement si l'autorisation existe sur ce téléphone.
                            if (n == "printer" && k == "exportTree" && s.isNotBlank() && s !in granted) ed.putString(k, "")
                            else ed.putString(k, s)
                        }
                        "ss" -> {
                            val a = e.getJSONArray("v")
                            ed.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet())
                        }
                    }
                }
            }
            ed.commit()
        }
        val files = o.optJSONObject("files") ?: JSONObject()
        FILES.forEach { f ->
            val file = File(ctx.filesDir, f)
            if (files.has(f)) file.writeBytes(Base64.decode(files.getString(f), Base64.NO_WRAP)) else file.delete()
        }
    }

    /** Relance l'appli pour recharger les réglages en mémoire. */
    fun restart(ctx: Context) {
        val i = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return
        ctx.startActivity(Intent.makeRestartActivityTask(i.component))
        Runtime.getRuntime().exit(0)
    }
}
