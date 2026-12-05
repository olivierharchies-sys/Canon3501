package be.canonhub

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Tuile « Papeterie rapide » : imprime le dernier modèle de papeterie, sans ouvrir l'appli. */
class PaperTile : android.service.quicksettings.TileService() {
    override fun onClick() {
        super.onClick()
        PaperWorker.start(this)
        Notif.show(this, Notif.JOB, "Papeterie rapide", "Impression du dernier modèle en cours…", screen = Screen.Stationery)
    }
}

class PaperWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val p = PrinterPrefs(ctx)
        fun fail(t: String): Result { Notif.show(ctx, Notif.ALERT, "Papeterie rapide : échec", t, screen = Screen.Stationery); return Result.success() }
        if (p.ip.isBlank()) return fail("Aucune imprimante configurée.")
        if (!Gutenprint.available) return fail("Pilote intégré absent.")
        p.loadHints()
        val o = Stationery.Opts.load(ctx.getSharedPreferences("stationery", Context.MODE_PRIVATE).getString("last", null))
            .copy(duplexManual = false)
        return try {
            val f = withContext(Dispatchers.IO) { Stationery.pdf(ctx, o) }
            val base = DriverState(p).selFor(o.ink.color)
            val sel = if (base.containsKey("PageSize")) base else base + ("PageSize" to "A4")
            val r = Gutenprint.print(
                ctx, p.ip, Uri.fromFile(f), "application/pdf", sel, borderless = false, fill = false, dpi = 300, truePage = true,
                job = Gutenprint.Job(orient = Orient.Portrait, stopWhenEmpty = o.untilEmpty),
            ) { }
            markPrint(ctx)
            Notif.show(ctx, Notif.JOB, "Papeterie rapide : ${o.kind.label}", r, screen = Screen.Stationery)
            Result.success()
        } catch (e: Exception) { fail(e.message ?: e.javaClass.simpleName) }
    }

    companion object {
        fun start(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<PaperWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("paper", ExistingWorkPolicy.KEEP, req)
        }
    }
}
