package be.canonhub

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Journal des erreurs (fichier local, 300 lignes max) : consultable et partageable dans Réglages. */
object ErrLog {
    private const val MAX = 300
    private var file: File? = null

    fun init(ctx: Context) {
        if (file != null) return
        file = File(ctx.applicationContext.filesDir, "erreurs.log")
        // Plantage : la cause est notée avant la fermeture de l'appli.
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { add("PLANTAGE", e, sync = true) }
            prev?.uncaughtException(t, e)
        }
    }

    @Synchronized
    fun add(where: String, e: Throwable, sync: Boolean = false) {
        Log.w("Imprimo", where, e)
        val f = file ?: return
        val date = SimpleDateFormat("dd/MM HH:mm:ss", Locale.FRANCE).format(Date())
        val cause = generateSequence(e) { it.cause }.take(3).joinToString(" ← ") { "${it.javaClass.simpleName}: ${it.message}" }
        val stack = if (sync) "\n" + e.stackTrace.take(8).joinToString("\n") { "    at $it" } else ""
        runCatching {
            val old = if (f.exists()) f.readLines() else emptyList()
            f.writeText((old + "$date [$where] $cause$stack").takeLast(MAX).joinToString("\n") + "\n")
        }
    }

    /** Raccourci : exécute [block] et note l'erreur éventuelle. */
    inline fun <T> log(where: String, block: () -> T): Result<T> = runCatching(block).onFailure { add(where, it) }

    @Synchronized
    fun text(): String = runCatching { file?.readText() }.getOrNull().orEmpty().ifBlank { "Aucune erreur enregistrée." }

    @Synchronized
    fun clear() { runCatching { file?.delete() } }

    fun file(): File? = file?.takeIf { it.exists() }
}
