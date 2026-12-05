package be.canonhub

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

/** Feuilles restantes dans le bac (estimation) : décomptées à chaque impression, remises à plein au rechargement. */
object Tray {
    const val LOW = 10
    private fun sp(ctx: Context) = ctx.getSharedPreferences("tray", Context.MODE_PRIVATE)

    fun cap(ctx: Context) = sp(ctx).getInt("cap", Stationery.TRAY)
    /** Null : jamais renseigné. */
    fun left(ctx: Context): Int? = sp(ctx).getInt("left", -1).takeIf { it >= 0 }
    fun refill(ctx: Context) = sp(ctx).edit().putInt("left", cap(ctx)).apply()
    fun empty(ctx: Context) = sp(ctx).edit().putInt("left", 0).apply()
    fun used(ctx: Context, n: Int) { val l = left(ctx) ?: return; sp(ctx).edit().putInt("left", (l - n).coerceAtLeast(0)).apply() }

    /** Rappel ajouté au message de fin d'impression quand le bac est presque vide. */
    fun warning(ctx: Context): String = left(ctx)?.takeIf { it <= LOW }?.let { " Bac presque vide (~$it feuille(s))." } ?: ""
}

/** Ligne « Bac : ~N feuilles » avec bouton Rechargé. */
@Composable
fun TrayRow() {
    val ctx = LocalContext.current
    var left by remember { mutableStateOf(Tray.left(ctx)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            left?.let { "Bac : ~$it feuille(s)" } ?: "Bac : quantité inconnue",
            Modifier.weight(1f),
            color = if ((left ?: Tray.LOW + 1) <= Tray.LOW) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = { Tray.refill(ctx); left = Tray.left(ctx) }) { Text("Rechargé (${Tray.cap(ctx)})") }
    }
}
