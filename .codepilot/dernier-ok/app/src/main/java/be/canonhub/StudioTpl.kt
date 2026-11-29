package be.canonhub

import java.time.LocalDate
import kotlin.math.min

/** Occasion : textes proposés par les modèles (tout reste modifiable). */
enum class Occasion(val label: String, val title: String, val sub: String, val inside: String) {
    Free("Libre", "Votre titre", "Sous-titre", "Votre message…"),
    Wishes("Vœux", "Meilleurs vœux", "", "Que cette nouvelle année vous apporte joie, santé et douceur."),
    Birthday("Anniversaire", "Joyeux anniversaire", "", "Plein de bonheur pour cette nouvelle année !"),
    Thanks("Merci", "Merci !", "", "Un grand merci pour…"),
    Birth("Naissance", "Bienvenue", "Prénom · 12 mars · 3,2 kg", "Nous avons la joie de vous annoncer la naissance de…"),
    Wedding("Mariage", "Save the date", "Prénom & Prénom · 12 septembre", "Nous serions heureux de vous compter parmi nous."),
    Party("Fête", "On fait la fête !", "Samedi 12 juin · 19 h", "Réponse souhaitée avant le 1er juin."),
    Holiday("Vacances", "Bons baisers", "de la mer du Nord", "Il fait beau, on pense à vous !");

    fun sub(): String = if (this == Wishes) (LocalDate.now().let { if (it.monthValue >= 10) it.year + 1 else it.year }).toString() else sub
}

class STpl(val name: String, val photos: Int, val make: (SFormat, Occasion) -> SDoc)

/** Construit les calques d'une zone (fractions de la zone) ; [flip] : zone tournée de 180° (dos d'une carte pliée en haut). */
private class B(val ox: Float, val oy: Float, val w: Float, val h: Float, val flip: Boolean = false) {
    val ls = ArrayList<SLayer>()
    val u = min(w, h) / 100f

    private fun put(l: SLayer) {
        ls += if (!flip) l.copy(cx = ox + l.cx, cy = oy + l.cy)
        else l.copy(cx = ox + w - l.cx, cy = oy + h - l.cy, rot = l.rot + 180f)
    }

    fun photo(x: Float, y: Float, pw: Float, ph: Float, rot: Float = 0f, corner: Float = 0f, oval: Boolean = false,
              border: Float = 0f, shadow: Boolean = false, borderRole: Int = Role.LIGHT) =
        put(SLayer(LKind.Photo, (x + pw / 2) * w, (y + ph / 2) * h, pw * w, ph * h, rot, corner = corner * u, oval = oval,
            border = border * u, borderColor = 0xFFFFFFFF, shadow = shadow, strokeRole = if (border > 0) borderRole else Role.NONE))

    /** Photo carrée/ronde centrée en (x, y), côté [s] × plus petit côté. */
    fun photoSq(x: Float, y: Float, s: Float, oval: Boolean = true, border: Float = 0f, rot: Float = 0f, shadow: Boolean = false) {
        val d = s * min(w, h)
        put(SLayer(LKind.Photo, x * w, y * h, d, d, rot, oval = oval, border = border * u, shadow = shadow, strokeRole = if (border > 0) Role.LIGHT else Role.NONE))
    }

    fun text(t: String, x: Float, y: Float, pw: Float, size: Float, font: CalFont = CalFont.Modern, role: Int = Role.INK,
             bold: Boolean = false, align: Int = 1, arc: Float = 0f, shadow: Boolean = false, outline: Float = 0f, italic: Boolean = false, spacing: Float = 0f) {
        if (t.isEmpty()) return
        val s = size * u
        val lines = t.count { it == '\n' } + 1
        put(SLayer(LKind.Text, (x + pw / 2) * w, y * h, pw * w, s * 1.35f * lines + 1f, text = t, font = font, size = s,
            role = role, color = if (role == Role.LIGHT) 0xFFFFFFFF else 0xFF222222, bold = bold, align = align, arc = arc,
            shadow = shadow, outline = outline * u, outlineColor = 0xFF000000, italic = italic, spacing = spacing))
    }

    fun shape(sh: LShape, x: Float, y: Float, pw: Float, ph: Float, role: Int = Role.ACCENT, rot: Float = 0f, alpha: Float = 1f,
              fill: Long = 0xFF3D6DF2, strokeRole: Int = Role.NONE, strokeW: Float = 0f, shadow: Boolean = false) =
        put(SLayer(LKind.Shape, (x + pw / 2) * w, (y + ph / 2) * h, pw * w, ph * h, rot, alpha, shape = sh, fill = fill, role = role,
            strokeRole = strokeRole, stroke = if (strokeRole != Role.NONE) 0xFF222222 else 0, strokeW = strokeW * u, shadow = shadow))

    /** Forme carrée (côté [s] × plus petit côté) centrée. */
    fun shapeSq(sh: LShape, x: Float, y: Float, s: Float, role: Int = Role.ACCENT, rot: Float = 0f, alpha: Float = 1f) {
        val d = s * min(w, h)
        put(SLayer(LKind.Shape, x * w, y * h, d, d, rot, alpha, shape = sh, role = role))
    }

    fun qr(text: String, x: Float, y: Float, s: Float) {
        val d = s * min(w, h)
        put(SLayer(LKind.Qr, x * w, y * h, d, d, text = text, color = 0xFF000000, role = Role.NONE))
    }

    fun sticker(e: String, x: Float, y: Float, s: Float, rot: Float = 0f) {
        val d = s * min(w, h)
        put(SLayer(LKind.Sticker, x * w, y * h, d, d, rot, text = e))
    }
}

object StudioTpl {
    /** Maquette vide (faces du format). */
    fun blank(f: SFormat): SDoc = SDoc(f, f.sideNames().map { SSide() })

    private val FRONTS = listOf(
        "Pleine photo" to 1, "Polaroïd" to 1, "Bandeau" to 1, "Médaillon" to 1, "Trio" to 3, "Grille 4" to 4,
        "Cadre couleur" to 1, "Magazine" to 1, "Typographie" to 0, "Collage incliné" to 3, "Duo" to 2, "Épuré" to 1,
    )

    /** Face « photo + titre » n° [k] dans la zone [b]. */
    private fun front(b: B, k: Int, title: String, sub: String, big: Float = 1f): Int {
        val land = b.w > b.h * 1.1f
        val t = 11f * big; val s = 5f * big
        when (k) {
            0 -> {
                b.photo(0f, 0f, 1f, 1f)
                b.shape(LShape.Rect, 0f, 0.7f, 1f, 0.3f, Role.NONE, alpha = 0.35f, fill = 0xFF000000)
                b.text(title, 0.05f, 0.8f, 0.9f, t, CalFont.Black, Role.LIGHT, shadow = true)
                b.text(sub, 0.05f, 0.91f, 0.9f, s, CalFont.Light, Role.LIGHT)
            }
            1 -> {
                b.shape(LShape.Rect, 0.1f, 0.06f, 0.8f, 0.82f, Role.LIGHT, rot = -2f, shadow = true)
                b.photo(0.15f, 0.1f, 0.7f, 0.6f, rot = -2f)
                b.text(title, 0.12f, 0.79f, 0.76f, t * 0.9f, CalFont.Script, Role.INK)
                b.text(sub, 0.1f, 0.94f, 0.8f, s * 0.8f, CalFont.Light, Role.INK)
            }
            2 -> {
                b.photo(0f, 0f, 1f, 0.68f)
                b.shape(LShape.Rect, 0f, 0.68f, 1f, 0.32f, Role.ACCENT)
                b.text(title, 0.05f, 0.79f, 0.9f, t, CalFont.Condensed, Role.LIGHT, bold = true)
                b.text(sub, 0.05f, 0.9f, 0.9f, s, CalFont.Light, Role.LIGHT)
            }
            3 -> {
                b.shapeSq(LShape.Ellipse, 0.5f, 0.52f, 0.66f, Role.ACCENT)
                b.photoSq(0.5f, 0.52f, 0.6f)
                b.text(title, 0.1f, 0.13f, 0.8f, t * 0.8f, CalFont.Elegant, Role.INK, arc = 0f)
                b.text(sub, 0.1f, 0.92f, 0.8f, s, CalFont.Light, Role.INK)
            }
            4 -> {
                val g = 0.012f
                if (land) {
                    b.photo(0f, 0f, 0.62f - g, 1f); b.photo(0.62f, 0f, 0.38f, 0.5f - g); b.photo(0.62f, 0.5f, 0.38f, 0.5f)
                } else {
                    b.photo(0f, 0f, 1f, 0.62f - g); b.photo(0f, 0.62f, 0.5f - g, 0.38f); b.photo(0.5f, 0.62f, 0.5f, 0.38f)
                }
                b.text(title, 0.04f, if (land) 0.88f else 0.52f, if (land) 0.56f else 0.92f, t, CalFont.Black, Role.LIGHT, shadow = true)
            }
            5 -> {
                val g = 0.015f
                b.photo(g, g, 0.5f - 1.5f * g, 0.5f - 1.5f * g); b.photo(0.5f + g / 2, g, 0.5f - 1.5f * g, 0.5f - 1.5f * g)
                b.photo(g, 0.5f + g / 2, 0.5f - 1.5f * g, 0.5f - 1.5f * g); b.photo(0.5f + g / 2, 0.5f + g / 2, 0.5f - 1.5f * g, 0.5f - 1.5f * g)
                b.shape(LShape.Round, 0.2f, 0.42f, 0.6f, 0.16f, Role.ACCENT, shadow = true)
                b.text(title, 0.2f, 0.5f, 0.6f, t * 0.6f, CalFont.Condensed, Role.LIGHT, bold = true)
            }
            6 -> {
                b.shape(LShape.Rect, 0f, 0f, 1f, 1f, Role.ACCENT)
                b.photo(0.06f, 0.06f, 0.88f, 0.68f, border = 1.2f)
                b.text(title, 0.05f, 0.83f, 0.9f, t, CalFont.Book, Role.LIGHT, bold = true)
                b.text(sub, 0.05f, 0.93f, 0.9f, s, CalFont.Light, Role.LIGHT)
            }
            7 -> {
                b.photo(0f, 0f, 1f, 1f)
                b.text(title.uppercase(), 0.04f, 0.13f, 0.92f, t * 1.3f, CalFont.Black, Role.LIGHT, shadow = true, spacing = 0.04f)
                b.text(sub, 0.04f, 0.25f, 0.92f, s, CalFont.Condensed, Role.LIGHT, shadow = true)
            }
            8 -> {
                b.shape(LShape.Rect, 0f, 0f, 1f, 1f, Role.ACCENT)
                listOf(0.15f to 0.18f, 0.84f to 0.25f, 0.22f to 0.8f, 0.8f to 0.78f, 0.5f to 0.12f).forEachIndexed { i, (x, y) ->
                    b.shapeSq(if (i % 2 == 0) LShape.Star else LShape.Heart, x, y, 0.07f + 0.02f * (i % 3), Role.LIGHT, rot = 12f * i, alpha = 0.5f)
                }
                b.text(title, 0.08f, 0.48f, 0.84f, t * 1.4f, CalFont.Script, Role.LIGHT)
                b.text(sub, 0.08f, 0.64f, 0.84f, s * 1.2f, CalFont.Light, Role.LIGHT)
            }
            9 -> {
                listOf(Triple(0.08f, 0.1f, -8f), Triple(0.4f, 0.05f, 6f), Triple(0.24f, 0.4f, -3f)).forEach { (x, y, r) ->
                    b.shape(LShape.Rect, x, y, 0.5f, 0.44f, Role.LIGHT, rot = r, shadow = true)
                    b.photo(x + 0.03f, y + 0.03f, 0.44f, 0.33f, rot = r)
                }
                b.text(title, 0.05f, 0.9f, 0.9f, t * 0.9f, CalFont.Script, Role.INK)
            }
            10 -> {
                val g = 0.015f
                if (land) { b.photo(0f, 0f, 0.5f - g / 2, 0.78f); b.photo(0.5f + g / 2, 0f, 0.5f - g / 2, 0.78f) }
                else { b.photo(0f, 0f, 1f, 0.39f - g / 2); b.photo(0f, 0.39f + g / 2, 1f, 0.39f - g / 2) }
                b.text(title, 0.05f, 0.86f, 0.9f, t * 0.85f, CalFont.Elegant, Role.INK, bold = true)
                b.text(sub, 0.05f, 0.95f, 0.9f, s * 0.8f, CalFont.Light, Role.INK)
            }
            else -> {
                b.photo(0.08f, 0.07f, 0.84f, 0.63f)
                b.shape(LShape.Rect, 0.08f, 0.78f, 0.12f, 0.006f, Role.ACCENT)
                b.text(title, 0.08f, 0.85f, 0.84f, t * 0.8f, CalFont.Elegant, Role.INK, align = 0)
                b.text(sub, 0.08f, 0.93f, 0.84f, s * 0.8f, CalFont.Light, Role.INK, align = 0)
            }
        }
        return FRONTS[k.coerceIn(0, FRONTS.lastIndex)].second
    }

    private fun side(b: B, bgRole: Int = Role.PAPER) = SSide(bgRole = bgRole, layers = b.ls.toList())

    private fun postVerso(f: SFormat, o: Occasion): SSide {
        val b = B(0f, 0f, f.w, f.h)
        b.shape(LShape.Rect, 0.55f, 0.1f, 0.003f, 0.8f, Role.INK, alpha = 0.5f)
        b.shape(LShape.Rect, 0.8f, 0.07f, 0.14f, 0.17f * f.w / f.h * 0.7f, Role.NONE, fill = 0, strokeRole = Role.INK, strokeW = 0.3f)
        b.text("Timbre", 0.8f, 0.07f + 0.085f * f.w / f.h * 0.7f, 0.14f, 3f, CalFont.Light, Role.INK)
        for (k in 0 until 4) b.shape(LShape.Rect, 0.6f, 0.45f + k * 0.12f, 0.34f, 0.0025f, Role.INK, alpha = 0.6f)
        b.text(o.inside, 0.05f, 0.4f, 0.46f, 4.5f, CalFont.Script, Role.INK, align = 0)
        return side(b)
    }

    /** Carte pliée : extérieur (dos + face) et intérieur. */
    private fun folded(f: SFormat, o: Occasion, k: Int): List<SSide> {
        val vert = f.fold == 1
        val (pw, ph) = if (vert) f.w / 2 to f.h else f.w to f.h / 2
        val outFront = if (vert) B(pw, 0f, pw, ph) else B(0f, ph, pw, ph)
        val outBack = if (vert) B(0f, 0f, pw, ph) else B(0f, 0f, pw, ph, flip = true)
        front(outFront, k, o.title, o.sub())
        outBack.shapeSq(LShape.Heart, 0.5f, 0.82f, 0.06f, Role.ACCENT)
        outBack.text("Avec toute notre affection", 0.1f, 0.9f, 0.8f, 3.2f, CalFont.Light, Role.INK)
        val inL = if (vert) B(0f, 0f, pw, ph) else B(0f, 0f, pw, ph)
        val inR = if (vert) B(pw, 0f, pw, ph) else B(0f, ph, pw, ph)
        if (k % 3 == 1) inL.photo(0.12f, 0.12f, 0.76f, 0.76f, corner = 3f)
        inR.shapeSq(LShape.Star, 0.5f, 0.22f, 0.08f, Role.ACCENT)
        inR.text(o.inside, 0.12f, 0.5f, 0.76f, 6f, CalFont.Script, Role.INK)
        inR.text("Signature", 0.12f, 0.78f, 0.76f, 4.5f, CalFont.Script, Role.ACCENT)
        return listOf(SSide(layers = outBack.ls + outFront.ls), SSide(layers = inL.ls + inR.ls))
    }

    private fun inviteVerso(f: SFormat, o: Occasion): SSide {
        val b = B(0f, 0f, f.w, f.h)
        b.text(o.title, 0.08f, 0.14f, 0.84f, 8f, CalFont.Script, Role.ACCENT)
        b.text("Programme\n15 h · Cérémonie\n17 h · Vin d'honneur\n20 h · Repas et soirée", 0.08f, 0.42f, 0.55f, 4.2f, CalFont.Elegant, Role.INK, align = 0)
        b.text(o.inside, 0.08f, 0.8f, 0.55f, 3.6f, CalFont.Light, Role.INK, align = 0)
        b.qr("https://exemple.be/rsvp", 0.8f, 0.55f, 0.3f)
        b.text("Réponse", 0.65f, 0.78f, 0.3f, 3.2f, CalFont.Light, Role.INK)
        return side(b)
    }

    private const val VCARD = "BEGIN:VCARD\nVERSION:3.0\nN:Nom;Prénom\nFN:Prénom Nom\nTEL:+32470000000\nEMAIL:prenom@exemple.be\nURL:https://exemple.be\nEND:VCARD"

    private fun business(f: SFormat, k: Int): List<SSide> {
        val r = B(0f, 0f, f.w, f.h); val v = B(0f, 0f, f.w, f.h)
        val contact = "+32 470 00 00 00\nprenom@exemple.be\nwww.exemple.be"
        var vBg = Role.ACCENT
        when (k) {
            0 -> {
                r.shape(LShape.Rect, 0f, 0f, 0.06f, 1f, Role.ACCENT)
                r.text("Prénom Nom", 0.12f, 0.3f, 0.8f, 9f, CalFont.Modern, Role.INK, bold = true, align = 0)
                r.text("Fonction", 0.12f, 0.43f, 0.8f, 5.5f, CalFont.Light, Role.ACCENT, align = 0)
                r.text(contact, 0.12f, 0.75f, 0.8f, 4.6f, CalFont.Light, Role.INK, align = 0)
                v.text("PN", 0.1f, 0.5f, 0.8f, 28f, CalFont.Black, Role.LIGHT)
            }
            1 -> {
                r.text("Prénom Nom", 0.05f, 0.36f, 0.9f, 10f, CalFont.Elegant, Role.INK)
                r.shape(LShape.Rect, 0.42f, 0.47f, 0.16f, 0.008f, Role.ACCENT)
                r.text("Fonction", 0.05f, 0.56f, 0.9f, 5f, CalFont.Light, Role.INK, spacing = 0.15f)
                r.text("+32 470 00 00 00 · prenom@exemple.be", 0.05f, 0.85f, 0.9f, 4f, CalFont.Light, Role.INK)
                v.text("Prénom Nom", 0.05f, 0.5f, 0.9f, 11f, CalFont.Script, Role.LIGHT)
            }
            2 -> {
                r.photoSq(0.2f, 0.5f, 0.62f, border = 1f)
                r.text("Prénom Nom", 0.4f, 0.32f, 0.56f, 8f, CalFont.Modern, Role.INK, bold = true, align = 0)
                r.text("Fonction", 0.4f, 0.45f, 0.56f, 5f, CalFont.Light, Role.ACCENT, align = 0)
                r.text(contact, 0.4f, 0.74f, 0.56f, 4.2f, CalFont.Light, Role.INK, align = 0)
                vBg = Role.PAPER
                v.qr(VCARD, 0.5f, 0.45f, 0.62f)
                v.text("Scannez pour enregistrer mes coordonnées", 0.05f, 0.92f, 0.9f, 3.6f, CalFont.Light, Role.INK)
            }
            else -> {
                r.shape(LShape.Rect, 0f, 0f, 1f, 0.36f, Role.ACCENT)
                r.text("Prénom Nom", 0.06f, 0.18f, 0.88f, 9f, CalFont.Condensed, Role.LIGHT, bold = true, align = 0)
                r.text("Fonction", 0.06f, 0.48f, 0.88f, 5f, CalFont.Light, Role.ACCENT, align = 0)
                r.text(contact, 0.06f, 0.78f, 0.6f, 4.4f, CalFont.Light, Role.INK, align = 0)
                r.qr(VCARD, 0.85f, 0.72f, 0.4f)
                v.shapeSq(LShape.Star, 0.5f, 0.5f, 0.4f, Role.LIGHT, alpha = 0.9f)
            }
        }
        return listOf(side(r), SSide(bgRole = vBg, layers = v.ls.toList()))
    }

    /** Grille de n photos (planche). */
    private fun grid(b: B, n: Int, g: Float = 0.012f, title: String? = null) {
        val land = b.w > b.h
        val (c, r) = when (n) { 2 -> if (land) 2 to 1 else 1 to 2; 3 -> if (land) 3 to 1 else 1 to 3; 4 -> 2 to 2; 6 -> if (land) 3 to 2 else 2 to 3
            9 -> 3 to 3; 12 -> if (land) 4 to 3 else 3 to 4; else -> 2 to 2 }
        val top = if (title != null) 0.12f else g
        val cw = (1f - g * (c + 1)) / c; val ch = (1f - top - g * r) / r
        for (y in 0 until r) for (x in 0 until c) b.photo(g + x * (cw + g), top + y * (ch + g), cw, ch)
        title?.let { b.text(it, 0.05f, 0.06f, 0.9f, 7f, CalFont.Black, Role.INK) }
    }

    /** Modèles proposés pour un format. */
    fun list(f: SFormat): List<STpl> = when (f.product) {
        SProduct.Postcard -> FRONTS.mapIndexed { k, (n, ph) ->
            STpl(n, ph) { ff, o -> val b = B(0f, 0f, ff.w, ff.h); front(b, k, o.title, o.sub()); SDoc(ff, listOf(side(b), postVerso(ff, o))) }
        }
        SProduct.Greeting -> FRONTS.mapIndexed { k, (n, ph) ->
            STpl(n, ph + if (k % 3 == 1) 1 else 0) { ff, o -> SDoc(ff, folded(ff, o, k)) }
        }
        SProduct.Invite -> FRONTS.mapIndexed { k, (n, ph) ->
            STpl(n, ph) { ff, o -> val b = B(0f, 0f, ff.w, ff.h); front(b, k, o.title, o.sub()); SDoc(ff, listOf(side(b), inviteVerso(ff, o))) }
        }
        SProduct.Poster -> FRONTS.mapIndexed { k, (n, ph) ->
            STpl(n, ph) { ff, o -> val b = B(0f, 0f, ff.w, ff.h); front(b, k, o.title, o.sub(), 1.2f); SDoc(ff, listOf(side(b))) }
        } + listOf(2, 3, 4, 6, 9, 12).map { n ->
            STpl("Mosaïque $n", n) { ff, o -> val b = B(0f, 0f, ff.w, ff.h); grid(b, n, title = o.title); SDoc(ff, listOf(side(b))) }
        }
        SProduct.Business -> listOf("Barre", "Centré", "Photo + QR", "Bandeau").mapIndexed { k, n ->
            STpl(n, if (k == 2) 1 else 0) { ff, _ -> SDoc(ff, business(ff, k)) }
        }
        SProduct.Collage -> when (f) {
            SFormat.Booth -> listOf("Blanc" to Role.PAPER, "Noir" to Role.NONE, "Couleur" to Role.ACCENT).map { (n, role) ->
                STpl(n, 4) { ff, o ->
                    val b = B(0f, 0f, ff.w, ff.h)
                    for (k in 0 until 4) b.photo(0.08f, 0.03f + k * 0.215f, 0.84f, 0.2f)
                    b.text(o.title, 0.05f, 0.93f, 0.9f, 9f, CalFont.Script, if (role == Role.PAPER) Role.INK else Role.LIGHT)
                    SDoc(ff, listOf(SSide(bg = 0xFF111111, bgRole = role, layers = b.ls.toList())))
                }
            }
            SFormat.IdPhoto -> listOf(STpl("Photo d'identité", 1) { ff, _ ->
                val b = B(0f, 0f, ff.w, ff.h); b.photo(0f, 0f, 1f, 1f); SDoc(ff, listOf(side(b)))
            })
            SFormat.Labels -> listOf("Pastille", "Bandeau", "Photo").mapIndexed { k, n ->
                STpl(n, if (k == 2) 1 else 0) { ff, o ->
                    val b = B(0f, 0f, ff.w, ff.h)
                    when (k) {
                        0 -> { b.shape(LShape.Round, 0.04f, 0.08f, 0.92f, 0.84f, Role.NONE, fill = 0, strokeRole = Role.ACCENT, strokeW = 1.5f)
                            b.text("Confiture maison", 0.08f, 0.45f, 0.84f, 13f, CalFont.Script, Role.INK); b.text("Fraises · 2027", 0.08f, 0.72f, 0.84f, 7f, CalFont.Light, Role.ACCENT) }
                        1 -> { b.shape(LShape.Banner, 0f, 0.3f, 1f, 0.4f, Role.ACCENT); b.text("Prénom Nom", 0.1f, 0.5f, 0.8f, 11f, CalFont.Condensed, Role.LIGHT, bold = true) }
                        else -> { b.photo(0.04f, 0.08f, 0.32f, 0.84f, corner = 4f); b.text(o.title, 0.4f, 0.5f, 0.56f, 10f, CalFont.Elegant, Role.INK, align = 0) }
                    }
                    SDoc(ff, listOf(side(b)))
                }
            }
            SFormat.Bookmark -> listOf("Photo et citation", "Couleur", "Ruban").mapIndexed { k, n ->
                STpl(n, if (k == 1) 0 else 1) { ff, _ ->
                    val r = B(0f, 0f, ff.w, ff.h); val v = B(0f, 0f, ff.w, ff.h)
                    when (k) {
                        0 -> { r.photo(0f, 0f, 1f, 0.6f); r.text("« Lire, c'est voyager. »", 0.08f, 0.75f, 0.84f, 12f, CalFont.Script, Role.INK) }
                        1 -> { r.shape(LShape.Rect, 0f, 0f, 1f, 1f, Role.ACCENT); r.text("Bonne\nlecture", 0.05f, 0.5f, 0.9f, 18f, CalFont.Script, Role.LIGHT)
                            r.shapeSq(LShape.Star, 0.5f, 0.15f, 0.4f, Role.LIGHT, alpha = 0.6f) }
                        else -> { r.photo(0f, 0f, 1f, 1f); r.shape(LShape.Banner, 0f, 0.78f, 1f, 0.08f, Role.ACCENT); r.text("Prénom", 0.1f, 0.82f, 0.8f, 10f, CalFont.Condensed, Role.LIGHT, bold = true) }
                    }
                    v.text("Ce livre appartient à\n\n………………", 0.08f, 0.5f, 0.84f, 8f, CalFont.Elegant, Role.INK)
                    SDoc(ff, listOf(side(r), side(v)))
                }
            }
            else -> listOf(2, 3, 4, 6, 9, 12).map { n ->
                STpl("Grille $n", n) { ff, _ -> val b = B(0f, 0f, ff.w, ff.h); grid(b, n); SDoc(ff, listOf(side(b))) }
            } + listOf(
                STpl("Mur de polaroïds", 6) { ff, o ->
                    val b = B(0f, 0f, ff.w, ff.h)
                    val land = ff.w > ff.h
                    val (c, r) = if (land) 3 to 2 else 2 to 3
                    for (k in 0 until 6) {
                        val x = (k % c + 0.5f) / c; val y = 0.12f + (k / c + 0.5f) / r * 0.86f
                        val sw = 0.8f / c; val shh = 0.78f / r
                        val rot = listOf(-6f, 4f, -2f, 7f, -5f, 3f)[k]
                        b.shape(LShape.Rect, x - sw / 2, y - shh / 2, sw, shh, Role.LIGHT, rot = rot, shadow = true)
                        b.photo(x - sw / 2 + 0.03f / c, y - shh / 2 + 0.03f / r, sw - 0.06f / c, shh * 0.78f, rot = rot)
                    }
                    b.text(o.title, 0.05f, 0.06f, 0.9f, 8f, CalFont.Script, Role.INK)
                    SDoc(ff, listOf(SSide(bgRole = Role.PAPER, layers = b.ls.toList())))
                },
                STpl("Mosaïque titrée", 6) { ff, o -> val b = B(0f, 0f, ff.w, ff.h); grid(b, 6, title = o.title); SDoc(ff, listOf(side(b))) },
                STpl("Une photo et texte", 1) { ff, o -> val b = B(0f, 0f, ff.w, ff.h); front(b, 11, o.title, o.sub(), 1.2f); SDoc(ff, listOf(side(b))) },
            )
        }
    }.map { t -> STpl(t.name, t.photos) { ff, o -> t.make(ff, o).themed(0) } }

    // ---------- Assistant ----------

    /** Choix automatique : modèle selon le nombre de photos, photos rangées dans les cases, thème selon leurs couleurs. */
    fun auto(f: SFormat, o: Occasion, ph: List<CalPhoto>): SDoc {
        val tpls = list(f)
        val n = ph.size
        val t = tpls.filter { it.photos > 0 }.minByOrNull { abs2(it.photos - n) * 10 + tpls.indexOf(it) } ?: tpls.first()
        val pal = palFor(ph)
        return fill(t.make(f, o), ph).themed(pal)
    }

    private fun abs2(v: Int) = if (v < 0) -v * 2 else v   // manque de photos pénalisé

    /** Range les photos dans les cases vides (orientation assortie, meilleures en premier). */
    fun fill(d: SDoc, ph: List<CalPhoto>): SDoc {
        val left = ph.sortedByDescending { it.score }.toMutableList()
        if (left.isEmpty()) return d
        return d.copy(sides = d.sides.map { s ->
            val slots = s.layers.filter { it.isSlot }.sortedByDescending { it.w * it.h }
            val got = HashMap<Long, String>()
            slots.forEach { sl ->
                if (left.isEmpty()) return@forEach
                val wide = sl.w > sl.h
                val p = left.firstOrNull { it.wide == wide } ?: left.first()
                left.remove(p); got[sl.id] = p.uri.toString()
            }
            s.copy(layers = s.layers.map { l -> got[l.id]?.let { l.copy(uri = it) } ?: l })
        })
    }

    /** Thème dont l'accent est le plus proche de la teinte dominante des photos. */
    fun palFor(ph: List<CalPhoto>): Int {
        val colored = ph.filter { it.sat > 0.18f }
        if (colored.isEmpty()) return if (ph.any { it.lum < 0.35f }) 1 else 0
        val hue = colored.map { it.hue }.average().toFloat()
        val hsv = FloatArray(3)
        return CAL_PALS.indices.filter { it != 10 }.minByOrNull { i ->
            android.graphics.Color.colorToHSV(CAL_PALS[i].accent, hsv)
            val d = kotlin.math.abs(hsv[0] - hue); min(d, 360f - d) - if (hsv[1] > 0.3f) 0f else -40f
        } ?: 0
    }

    fun photoCount(d: SDoc) = d.sides.sumOf { s -> s.layers.count { it.kind == LKind.Photo } }

}
