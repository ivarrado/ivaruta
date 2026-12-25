package com.iparsan.maprog.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.res.ResourcesCompat
import com.iparsan.maprog.R
import com.iparsan.maprog.data.TrailFull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/** La ruta en papel (PDF de dos hojas A4 con mapa, perfil y puntos) y en postal (una imagen para compartir). */
object Papel {
    private const val PINSAPO = 0xFF0F3D3A.toInt(); private const val TINTA = 0xFF14211F.toInt(); private const val GRIS = 0xFF55625F.toInt()
    private class Letras(ctx: Context) {
        val normal: Typeface = ResourcesCompat.getFont(ctx, R.font.barlow_regular) ?: Typeface.DEFAULT
        val fuerte: Typeface = ResourcesCompat.getFont(ctx, R.font.barlow_semibold) ?: Typeface.DEFAULT_BOLD
        val cifra: Typeface = ResourcesCompat.getFont(ctx, R.font.barlow_condensed_bold) ?: Typeface.DEFAULT_BOLD
        fun de(t: Typeface, tam: Float, color: Int = TINTA) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = t; textSize = tam; this.color = color }
    }

    private fun recorta(t: String, p: Paint, ancho: Float): String { if (p.measureText(t) <= ancho) return t; var n = t.length; while (n > 1 && p.measureText(t.take(n) + "…") > ancho) n--; return t.take(n).trimEnd() + "…" }
    private fun lineas(t: String, p: Paint, ancho: Float, max: Int): List<String> {
        val out = ArrayList<String>(); var l = ""
        for (w in t.split(' ')) { val s = if (l.isEmpty()) w else "$l $w"; if (p.measureText(s) <= ancho || l.isEmpty()) l = s else { out += l; l = w; if (out.size == max) break } }
        if (out.size < max && l.isNotEmpty()) out += l else if (out.size == max) out[max - 1] = recorta(out[max - 1] + " …", p, ancho)
        return out
    }

    private fun perfil(c: Canvas, p: List<TrackPt>, r: RectF, linea: Int, fondo: Int, grosor: Float) {
        val ac = TrackMath.cumulative(p); val total = ac.last(); val mn = p.minOf { it.ele }; val rango = max(p.maxOf { it.ele } - mn, 60.0)
        val k = Path(); val paso = max(1, p.size / 900)
        for (i in p.indices) if (i % paso == 0 || i == p.size - 1) { val x = r.left + (ac[i] / total * r.width()).toFloat(); val y = r.bottom - ((p[i].ele - mn) / rango * r.height()).toFloat(); if (k.isEmpty) k.moveTo(x, y) else k.lineTo(x, y) }
        val a = Path(k); a.lineTo(r.right, r.bottom); a.lineTo(r.left, r.bottom); a.close()
        c.drawPath(a, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fondo }); c.drawPath(k, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = linea; style = Paint.Style.STROKE; strokeWidth = grosor; strokeJoin = Paint.Join.ROUND })
    }

    /** Hoja de ruta para llevarla impresa. Medidas en puntos: un A4 son 595 × 842. */
    suspend fun pdf(ctx: Context, t: TrailFull, sitios: List<EnRuta>, destino: File) = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        hojas(ctx, t, sitios) { i, dibuja -> val h = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, i).create()); dibuja(h.canvas); doc.finishPage(h) }
        FileOutputStream(destino).use { doc.writeTo(it) }; doc.close()
    }

    /** Las dos hojas, dibujadas donde diga quien llama (un PDF en la app, una imagen en las pruebas). */
    internal suspend fun hojas(ctx: Context, t: TrailFull, sitios: List<EnRuta>, hoja: (Int, (Canvas) -> Unit) -> Unit) {
        val l = Letras(ctx); val n = Nombres.de(t.name, t.ref); val m = 36f; val ancho = 595f - 2 * m
        // ---- Hoja 1: mapa ----
        val altoMapa = 575f; val k = 3f
        val mapa = MapaFijo.de(t.points, (ancho * k).toInt(), (altoMapa * k).toInt(), RectF(70f, 70f, ancho * k - 70, altoMapa * k - 70), foto = false)
        mapa.ruta(t.points, 9f)
        val pie = "Mapa: CC BY 4.0 ign.es" + (t.official?.let { if (it.trailType == "CS") ". Trazado: FEAACS, IGN (CC BY 4.0)" else ". Trazado: FEDME, CNIG (CC BY 4.0)" } ?: "") + ". Hecho con Ivaruta, ivaruta.app"
        hoja(1) { c ->
        c.drawRect(0f, 0f, 595f, 92f, Paint().apply { color = PINSAPO })
        val titulo = l.de(l.fuerte, 21f, Color.WHITE); val lt = lineas(n.titulo, titulo, ancho - 70, 2); lt.forEachIndexed { i, s -> c.drawText(s, m, (if (lt.size == 1) 44f else 34f) + i * 24, titulo) }
        val sub = listOfNotNull(n.matricula, n.etapa, t.place).joinToString(", "); c.drawText(recorta(sub, l.de(l.normal, 11f), ancho), m, if (lt.size == 1) 64f else 77f, l.de(l.normal, 11f, 0xFFD5E3E0.toInt()))
        fun datos(y: Float) { val d = listOf("Distancia" to Fmt.km(t.distanceM), "Subida" to Fmt.m(t.elevGainM), "Bajada" to Fmt.m(t.elevLossM), "Altitud máxima" to Fmt.m(t.maxEleM), "Tiempo" to Fmt.tiempo(if (t.totalTimeS > 0) t.totalTimeS else Tiempo.estimado(t.distanceM, t.elevGainM, t.elevLossM, t.activity)))
            d.forEachIndexed { i, (a, b) -> val x = m + i * ancho / d.size; c.drawText(b, x, y + 18, l.de(l.cifra, 20f)); c.drawText(a, x, y + 31, l.de(l.normal, 9f, GRIS)) } }
        datos(104f)
        val rm = RectF(m, 148f, m + ancho, 148f + altoMapa); c.drawBitmap(mapa.imagen, null, rm, Paint(Paint.FILTER_BITMAP_FLAG)); c.drawRect(rm, Paint().apply { style = Paint.Style.STROKE; color = 0xFFB9C4C1.toInt(); strokeWidth = 0.7f })
        // Escala: el número redondo que quepa en 110 puntos
        val mpp = mapa.metrosPorPixel(t.points.first().lat) * k; val redondo = listOf(50, 100, 200, 500, 1000, 2000, 5000, 10_000, 20_000, 50_000).last { it / mpp <= 130 || it == 50 }
        val le = (redondo / mpp).toFloat(); c.drawRect(m + 8, rm.bottom - 26, m + le + 24, rm.bottom - 6, Paint().apply { color = 0xE6FFFFFF.toInt() })
        c.drawLine(m + 16, rm.bottom - 11, m + 16 + le, rm.bottom - 11, Paint().apply { color = TINTA; strokeWidth = 1.6f }); c.drawText(Fmt.km(redondo.toDouble()), m + 16, rm.bottom - 15, l.de(l.fuerte, 8.5f))
        perfil(c, t.points, RectF(m, 742f, m + ancho, 786f), MapaFijo.GRANADA, 0xFFE7ECEA.toInt(), 1.4f)
        c.drawText(Fmt.m(t.minEleM) + " a " + Fmt.m(t.maxEleM), m, 736f, l.de(l.normal, 8.5f, GRIS))
        c.drawText(pie, m, 812f, l.de(l.normal, 7.5f, GRIS)); c.drawText("Emergencias: 112", m + ancho - l.de(l.fuerte, 9f).measureText("Emergencias: 112"), 812f, l.de(l.fuerte, 9f, 0xFFB3261E.toInt()))
        }
        mapa.imagen.recycle()
        // ---- Hoja 2: por dónde se pasa ----
        val ac = TrackMath.cumulative(t.points); val coste = Ritmo.coste(t.points, ac); val dura = if (t.totalTimeS > 0) t.totalTimeS else Tiempo.estimado(t.distanceM, t.elevGainM, t.elevLossM, t.activity)
        data class F(val m: Double, val que: String, val detalle: String, val lat: Double, val lon: Double, val ele: Double)
        val filas = (listOf(F(0.0, "Salida", "", t.points.first().lat, t.points.first().lon, t.points.first().ele), F(ac.last(), "Llegada", "", t.points.last().lat, t.points.last().lon, t.points.last().ele)) +
            sitios.map { F(it.metros, it.sitio.nombreVisible, if (it.desvioM > 40) "${Sitios.etiqueta(it.sitio.tipo)}, a ${Fmt.km(it.desvioM)} del camino" else Sitios.etiqueta(it.sitio.tipo), it.sitio.lat, it.sitio.lon, it.sitio.ele.toDouble()) } +
            t.waypoints.map { w -> val i = t.points.indices.minByOrNull { TrackMath.distance(t.points[it].lat, t.points[it].lon, w.lat, w.lon) } ?: 0; F(ac[i], w.name, WaypointTypes.label(w.type), w.lat, w.lon, w.ele) }).sortedBy { it.m }.take(38)
        hoja(2) { c ->
        c.drawText("Por dónde se pasa", m, 56f, l.de(l.fuerte, 17f)); var y = 84f; val cab = l.de(l.fuerte, 8.5f, GRIS)
        val col = floatArrayOf(m, m + 44, m + 96, m + 290, m + 352); listOf("Km", "Tiempo", "Punto", "Altitud", "Coordenadas (ETRS89)").forEachIndexed { i, s -> c.drawText(s, col[i], y, cab) }
        val nor = l.de(l.normal, 9.5f); val fu = l.de(l.fuerte, 9.5f); val pe = l.de(l.normal, 7.5f, GRIS); y += 7
        for (f in filas) {
            c.drawLine(m, y, m + ancho, y, Paint().apply { color = 0xFFDDE3E1.toInt(); strokeWidth = 0.6f }); y += 12
            c.drawText(String.format(java.util.Locale("es", "ES"), "%.1f", f.m / 1000), col[0], y, fu); c.drawText(Fmt.tiempoCorto(Ritmo.segundosEn(t.points, ac, coste, f.m, dura)), col[1], y, nor)
            c.drawText(recorta(f.que, fu, 188f), col[2], y, fu); if (f.detalle.isNotEmpty() && f.detalle != f.que) c.drawText(recorta(f.detalle, pe, 188f), col[2], y + 8.5f, pe)
            if (f.ele > 0) c.drawText(Fmt.m(f.ele), col[3], y, nor); c.drawText(Coordenadas.utm(f.lat, f.lon), col[4], y, nor); y += 9
        }
        if (t.description.isNotBlank() && y < 700) { y += 26; c.drawText("Descripción", m, y, l.de(l.fuerte, 12f)); y += 6; for (s in lineas(t.description.replace('\n', ' '), nor, ancho, ((790 - y) / 13).toInt().coerceAtLeast(1))) { y += 13; c.drawText(s, m, y, nor) } }
        c.drawText("Tiempos orientativos, sin contar las paradas. Fuentes y refugios: OpenStreetMap. Comprueba el estado del camino antes de salir.", m, 812f, l.de(l.normal, 7f, GRIS))
        }
    }

    /** Postal de 1080 × 1350 (el formato que mejor se ve en las redes) con la foto aérea, la ruta y los datos. */
    suspend fun postal(ctx: Context, t: TrailFull): Bitmap = withContext(Dispatchers.IO) {
        val l = Letras(ctx); val w = 1080; val h = 1350; val n = Nombres.de(t.name, t.ref)
        val mapa = MapaFijo.de(t.points, w, h, RectF(130f, 150f, w - 130f, 850f), foto = true); val b = mapa.imagen; val c = Canvas(b)
        c.drawRect(0f, 640f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 640f, 0f, 1060f, 0x000B2523, 0xF50B2523.toInt(), Shader.TileMode.CLAMP) })
        c.drawRect(0f, 0f, w.toFloat(), 210f, Paint().apply { shader = LinearGradient(0f, 0f, 0f, 210f, 0xB30B2523.toInt(), 0x000B2523, Shader.TileMode.CLAMP) })
        mapa.ruta(t.points, 13f)
        androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.logotipo_claro)?.let { d -> val hh = 62; val ww = d.intrinsicWidth * hh / d.intrinsicHeight; d.setBounds(64, 58, 64 + ww, 58 + hh); d.draw(c) }
        val pt = l.de(l.fuerte, 74f, Color.WHITE); val lt = lineas(n.titulo, pt, w - 128f, 2); var y = 1022f - (lt.size - 1) * 40
        val sub = listOfNotNull(n.matricula, n.etapa, t.place).joinToString(", ")
        for (s in lt) { c.drawText(s, 64f, y, pt); y += 80 }
        if (sub.isNotEmpty()) c.drawText(recorta(sub, l.de(l.normal, 36f), w - 128f), 64f, y - 26, l.de(l.normal, 36f, 0xFFD5E3E0.toInt()))
        listOf("Distancia" to Fmt.km(t.distanceM), "Subida" to Fmt.m(t.elevGainM), "Tiempo" to (if (t.totalTimeS > 0) Fmt.tiempoCorto(t.totalTimeS) else Fmt.tiempoCorto(Tiempo.estimado(t.distanceM, t.elevGainM, t.elevLossM, t.activity)))).forEachIndexed { i, (a, v) ->
            val x = 64f + i * (w - 128f) / 3; c.drawText(v, x, 1226f, l.de(l.cifra, 92f, Color.WHITE)); c.drawText(a, x, 1268f, l.de(l.normal, 32f, 0xFFD5E3E0.toInt()))
        }
        c.drawText("Foto: PNOA, CC BY 4.0 scne.es", 64f, 1318f, l.de(l.normal, 22f, 0xB3FFFFFF.toInt())); val dom = l.de(l.fuerte, 28f, 0xFFFFC42E.toInt()); c.drawText("ivaruta.app", w - 64f - dom.measureText("ivaruta.app"), 1318f, dom)
        b
    }
}
