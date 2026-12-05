package be.canonhub

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/** Repères de perforatrice : traits courts au bord de la feuille (coordonnées en mm). */
enum class Punch(val label: String) {
    None("Aucun"), Mid("Milieu"), Two("2 trous"), Four("4 trous");

    /** Hauteurs des repères depuis le haut de la feuille (écart standard 80 mm). */
    fun ys(h: Float): List<Float> = when (this) {
        None -> emptyList()
        Mid -> listOf(h / 2)
        Two -> listOf(h / 2 - 40f, h / 2 + 40f)
        Four -> listOf(h / 2 - 120f, h / 2 - 40f, h / 2 + 40f, h / 2 + 120f)
    }

    /** Dessine sur un canevas en mm (feuille [w] × [h]) ; [right] : bord droit (verso). */
    fun draw(c: Canvas, w: Float, h: Float, right: Boolean = false) {
        if (this == None) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(170, 170, 170); strokeWidth = 0.3f }
        // 4 mm du bord : au-delà de la marge non imprimable de la G3501.
        val x0 = if (right) w - 11f else 4f
        ys(h).forEach { y -> c.drawLine(x0, y, x0 + 7f, y, p) }
    }

    companion object {
        fun of(s: String?): Punch = entries.firstOrNull { it.name == s } ?: None
        /** Verso : repère à droite sur les pages paires (n à partir de 1). */
        fun right(back: Boolean, n: Int) = back && n % 2 == 0
    }
}
