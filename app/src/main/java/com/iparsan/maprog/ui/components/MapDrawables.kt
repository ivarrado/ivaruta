package com.iparsan.maprog.ui.components

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.vector.ImageVector

/** Aspecto de un marcador. Dos marcadores iguales comparten dibujo (antes se creaba uno nuevo con cada posición del GPS). */
sealed interface Marca {
    /** Gota con un icono: rutas del buscador y waypoints. [sello]: el icono pequeño de arriba (hecha, guardada) */
    data class Gota(val icono: ImageVector, val color: Int, val grande: Boolean = false, val tinta: Int = Color.WHITE, val sello: ImageVector? = null) : Marca
    /** Varias rutas juntas. [partes]: cada color y cuántas rutas hay de él, para el anillo */
    data class Grupo(val n: Int, val partes: List<Pair<Int, Int>> = emptyList()) : Marca
    /** Salida y llegada */
    data class Extremo(val color: Int, val letra: String = "") : Marca
    /** Tu posición. [rumbo] en grados si te estás moviendo */
    data class Posicion(val color: Int, val rumbo: Int?) : Marca
    /** Punto señalado en el perfil de elevación */
    data object Lupa : Marca
}

object Marcadores {
    private val cache = object : LinkedHashMap<Marca, Drawable>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Marca, Drawable>?) = size > 200
    }
    fun de(m: Marca): Drawable = synchronized(cache) { cache.getOrPut(m) { crea(m) } }

    private fun crea(m: Marca): Drawable = when (m) {
        is Marca.Gota -> GotaDrawable(m)
        is Marca.Grupo -> GrupoDrawable(m)
        is Marca.Extremo -> ExtremoDrawable(m)
        is Marca.Posicion -> PosicionDrawable(m)
        Marca.Lupa -> ExtremoDrawable(Marca.Extremo(0xFFFFC42E.toInt()))
    }
}

private val dp: Float get() = Resources.getSystem().displayMetrics.density

/** Base: dibujo de tamaño fijo, centrado en sus «bounds» (donde el mapa coloca el marcador). */
private abstract class Base(w: Float, h: Float) : Drawable() {
    val w = w * dp; val h = h * dp
    protected fun pinta(c: Int, est: Paint.Style = Paint.Style.FILL, grosor: Float = 0f) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c; style = est; strokeWidth = grosor * dp }
    abstract fun dibuja(c: Canvas)
    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.exactCenterX() - w / 2, bounds.exactCenterY() - h / 2)
        dibuja(canvas)
        canvas.restore()
    }
    override fun getIntrinsicWidth() = w.toInt()
    override fun getIntrinsicHeight() = h.toInt()
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

private class GotaDrawable(private val m: Marca.Gota) : Base(if (m.grande) 44f else 34f, if (m.grande) 54f else 42f) {
    private val r = w / 2 - 2 * dp
    private val gota = Path().apply {
        // La misma gota del logotipo: círculo y dos lados rectos hasta la punta
        val cx = w / 2; val cy = r + 2 * dp; val punta = h - 2 * dp
        val a = Math.toDegrees(kotlin.math.asin((r / (punta - cy)).toDouble())).toFloat()
        arcTo(cx - r, cy - r, cx + r, cy + r, 180f - a, 180f + 2 * a, true)
        lineTo(cx, punta); close()
    }
    private val icono = m.icono.trazado(r * 1.15f)
    private val fondo = pinta(m.color); private val borde = pinta(Color.WHITE, Paint.Style.STROKE, 2.5f).apply { strokeJoin = Paint.Join.ROUND }
    private val sombra = pinta(0x33000000)
    private val tinta = pinta(m.tinta)
    private val rs = (if (m.grande) 9f else 7.5f) * dp
    private val sello = m.sello?.trazado(rs * 1.35f)
    private val oscuro = pinta(0xFF0F3D3A.toInt()); private val blanco = pinta(Color.WHITE)
    override fun dibuja(c: Canvas) {
        c.save(); c.translate(0f, 1.5f * dp); c.drawPath(gota, sombra); c.restore()
        c.drawPath(gota, borde); c.drawPath(gota, fondo)
        c.save(); c.translate(w / 2 - r * 0.575f, r + 2 * dp - r * 0.575f); c.drawPath(icono, tinta); c.restore()
        if (sello != null) {
            val x = w - rs; val y = rs
            c.drawCircle(x, y, rs, blanco); c.drawCircle(x, y, rs - 1.3f * dp, oscuro)
            c.save(); c.translate(x - rs * 0.675f, y - rs * 0.675f); c.drawPath(sello, blanco); c.restore()
        }
    }
}

private class GrupoDrawable(private val m: Marca.Grupo) : Base(lado(m.n), lado(m.n)) {
    private val fondo = pinta(0xFF0F3D3A.toInt()); private val blanco = pinta(Color.WHITE); private val sombra = pinta(0x40000000)
    private val letra = pinta(Color.WHITE).apply { textSize = 15 * dp; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
    /** Un trozo de anillo por cada tipo de ruta */
    private val anillo = 5f * dp
    private val r = w / 2 - 2 * dp
    private val arco = android.graphics.RectF(w / 2 - r + anillo / 2 + dp, h / 2 - r + anillo / 2 + dp, w / 2 + r - anillo / 2 - dp, h / 2 + r - anillo / 2 - dp)
    private val trozos = m.partes.filter { it.second > 0 }.map { (c, n) -> pinta(c, Paint.Style.STROKE, 5f) to n }
    override fun dibuja(c: Canvas) {
        c.drawCircle(w / 2, h / 2 + 1.2f * dp, r, sombra); c.drawCircle(w / 2, h / 2, r, blanco)
        if (trozos.isEmpty()) c.drawCircle(w / 2, h / 2, r - 2 * dp, fondo)
        else {
            val total = trozos.sumOf { it.second }; var a = -90f
            for ((p, n) in trozos) { val g = 360f * n / total; c.drawArc(arco, a, g, false, p); a += g }
            c.drawCircle(w / 2, h / 2, r - anillo - 2 * dp, fondo)
        }
        c.drawText(if (m.n > 999) "999+" else m.n.toString(), w / 2, h / 2 - (letra.ascent() + letra.descent()) / 2, letra)
    }
    companion object { fun lado(n: Int) = if (n < 10) 42f else if (n < 100) 48f else 56f }
}

private class ExtremoDrawable(private val m: Marca.Extremo) : Base(24f, 24f) {
    private val blanco = pinta(Color.WHITE); private val centro = pinta(m.color); private val sombra = pinta(0x33000000)
    private val letra = pinta(Color.WHITE).apply { textSize = 11 * dp; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    override fun dibuja(c: Canvas) {
        c.drawCircle(w / 2, h / 2 + dp, 11 * dp, sombra); c.drawCircle(w / 2, h / 2, 11 * dp, blanco); c.drawCircle(w / 2, h / 2, 8.5f * dp, centro)
        if (m.letra.isNotEmpty()) c.drawText(m.letra, w / 2, h / 2 - (letra.ascent() + letra.descent()) / 2, letra)
    }
}

private class PosicionDrawable(private val m: Marca.Posicion) : Base(56f, 56f) {
    private val halo = pinta((m.color and 0x00FFFFFF) or 0x30000000); private val blanco = pinta(Color.WHITE); private val punto = pinta(m.color)
    private val haz = Path().apply { moveTo(w / 2, 3 * dp); lineTo(w / 2 + 9 * dp, 17 * dp); lineTo(w / 2 - 9 * dp, 17 * dp); close() }
    override fun dibuja(c: Canvas) {
        c.drawCircle(w / 2, h / 2, 20 * dp, halo)
        m.rumbo?.let { c.save(); c.rotate(it.toFloat(), w / 2, h / 2); c.drawPath(haz, punto); c.restore() }
        c.drawCircle(w / 2, h / 2, 10.5f * dp, blanco); c.drawCircle(w / 2, h / 2, 7.5f * dp, punto)
    }
}
