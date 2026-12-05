package be.canonhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Calculs purs : courbes couleur, classement, formats, contrôle des buses, statistiques. */
class LogicTest {
    // ---------- Courbes couleur ----------

    @Test fun curveIdentity() {
        val lut = ColorProfiles.curveLut(IDENT_CURVE)
        for (v in 0..255) assertEquals("v=$v", v, lut[v])
    }

    @Test fun curveBounds() {
        val lut = ColorProfiles.curveLut(listOf(0, 255, 255, 255, 255))
        assertEquals(256, lut.size)
        assertTrue(lut.all { it in 0..255 })
        assertEquals(0, lut[0]); assertEquals(255, lut[255])
    }

    @Test fun curveMonotone() {
        val lut = ColorProfiles.curveLut(listOf(0, 80, 140, 200, 255))
        for (v in 1..255) assertTrue("v=$v", lut[v] >= lut[v - 1])
    }

    // ---------- Classement automatique ----------

    @Test fun cleanName() {
        assertEquals("Facture_Proximus_2026-03-12", Classify.clean("Facture_Proximus_2026-03-12"))
        assertEquals("a-b", Classify.clean("  a / b ?? "))
        assertTrue(Classify.clean("x".repeat(100)).length <= 60)
    }

    @Test fun plainAccents() = assertEquals("echeance a payer", Classify.plain("Échéance À payer"))

    @Test fun guessInvoice() {
        val g = Classify.guess("Électricité Lumière\nFacture n° 123\nDate de facture : 12/03/2026\nMontant à payer avant échéance\nTVA 21 %")
        assertEquals(DocType.Invoice, g.type)
        assertEquals("2026-03-12", g.date)
    }

    @Test fun guessTextDate() = assertEquals("2025-11-05", Classify.guess("Bruxelles, le 5 novembre 2025\nObjet : courrier").date)

    @Test fun guessPhoto() = assertEquals(DocType.Photo, Classify.guess("IMG 2024").type)

    // ---------- Formats ----------

    @Test fun detectA4Both() {
        assertTrue(Formats.detect(21f, 29.7f).startsWith("A4"))
        assertTrue(Formats.detect(29.5f, 20.8f).startsWith("A4"))
    }

    @Test fun detectNone() = assertTrue(!Formats.detect(5f, 5f).contains("A"))

    @Test fun fitLandscape() {
        val (w, h) = Formats.fit(3000, 2000, 10f to 15f)
        assertEquals(15f, w, 0.01f); assertEquals(10f, h, 0.01f)
    }

    @Test fun fitFreeHeight() {
        val (w, h) = Formats.fit(1000, 500, 20f to 0f)
        assertEquals(20f, w, 0.01f); assertEquals(10f, h, 0.01f)
    }

    // ---------- Contrôle des buses ----------

    private fun line(n: Int, v: Float) = FloatArray(n) { v }

    @Test fun nozzleClean() {
        val ref = mapOf(Nozzle.Ink.K to line(100, 0.5f))
        val r = Nozzle.compare(ref, ref)
        assertTrue(r.single().ok)
        assertNull(Nozzle.advice(r))
    }

    @Test fun nozzleGap() {
        val ref = line(100, 0.5f)
        val cur = ref.copyOf().also { for (i in 40..45) it[i] = 0f }
        val r = Nozzle.compare(mapOf(Nozzle.Ink.C to ref), mapOf(Nozzle.Ink.C to cur))
        assertTrue(r.single().defects >= 1)
        assertEquals(Tool.CleanColor, Nozzle.advice(r))
    }

    @Test fun nozzleMissingInk() {
        val r = Nozzle.compare(mapOf(Nozzle.Ink.K to line(50, 0.5f), Nozzle.Ink.M to line(50, 0.5f)), emptyMap())
        assertEquals(Tool.CleanAll, Nozzle.advice(r))
    }

    // ---------- Statistiques ----------

    @Test fun monthLabel() {
        assertEquals("mars", Usage.label("2026-03"))
        assertEquals("déc.", Usage.label("2026-12"))
    }
}
