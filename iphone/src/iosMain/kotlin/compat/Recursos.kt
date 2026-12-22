package compat

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.drawable.Drawable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.PathParser
import com.iparsan.maprog.RNombres
import java.io.File
import org.jetbrains.skia.Image
import org.xmlpull.v1.XmlPullParser

/** Los recursos de la app de Android (letras, dibujos y textos), leídos tal cual de sus archivos. */
object Recursos {
    private fun archivo(id: Int) = File(rutaDentro("res", RNombres.archivos[id] ?: error("Falta el recurso $id")))
    fun bytes(id: Int): ByteArray = archivo(id).readBytes()
    fun texto(id: Int): String = RNombres.textos.getValue(id)
    fun color(id: Int): Int = RNombres.colores.getValue(id)
    private val vectores = HashMap<Int, Vector>()
    fun vector(id: Int): Vector = vectores.getOrPut(id) { lee(archivo(id).readBytes()) }
    fun pintor(id: Int): Painter = if (RNombres.archivos.getValue(id).endsWith(".xml")) PintorVector(vector(id)) else androidx.compose.ui.graphics.painter.BitmapPainter(Image.makeFromEncoded(bytes(id)).toComposeImageBitmap())

    class Trazo(val p: org.jetbrains.skia.Path, val relleno: Int?, val linea: Int?, val grosor: Float, val redondo: Boolean, val junta: Boolean)
    /** Dibujo vectorial de Android. [w] y [h] en dp */
    class Vector(val w: Float, val h: Float, val vw: Float, val vh: Float, val trazos: List<Trazo>) {
        fun dibuja(c: org.jetbrains.skia.Canvas, ancho: Float, alto: Float) {
            c.save(); c.scale(ancho / vw, alto / vh)
            for (t in trazos) {
                val k = org.jetbrains.skia.Paint().apply { isAntiAlias = true }
                t.relleno?.let { k.color = it; c.drawPath(t.p, k) }
                t.linea?.let { k.color = it; k.mode = org.jetbrains.skia.PaintMode.STROKE; k.strokeWidth = t.grosor; if (t.redondo) k.strokeCap = org.jetbrains.skia.PaintStrokeCap.ROUND; if (t.junta) k.strokeJoin = org.jetbrains.skia.PaintStrokeJoin.ROUND; c.drawPath(t.p, k) }
            }
            c.restore()
        }
    }

    private fun lee(b: ByteArray): Vector {
        val x = XmlPullParser().apply { setInput(java.io.ByteArrayInputStream(b), null) }
        fun a(n: String) = x.getAttributeValue(null, "android:$n")
        fun f(n: String, d: Float = 0f) = a(n)?.removeSuffix("dp")?.toFloat() ?: d
        fun col(n: String) = a(n)?.takeIf { it.startsWith("#") }?.let { android.graphics.Color.parseColor(it) }
        var w = 24f; var h = 24f; var vw = 24f; var vh = 24f; val out = ArrayList<Trazo>(); val pila = ArrayList<org.jetbrains.skia.Matrix33>().apply { add(org.jetbrains.skia.Matrix33.IDENTITY) }
        while (x.next() != XmlPullParser.END_DOCUMENT) when (x.eventType) {
            XmlPullParser.START_TAG -> when (x.name) {
                "vector" -> { w = f("width"); h = f("height"); vw = f("viewportWidth"); vh = f("viewportHeight") }
                "group" -> {
                    val px = f("pivotX"); val py = f("pivotY"); val sx = f("scaleX", 1f); val sy = f("scaleY", 1f)
                    // Como en Android: al origen del giro, escala, y de vuelta con su desplazamiento
                    val m = org.jetbrains.skia.Matrix33(sx, 0f, -px * sx + f("translateX") + px, 0f, sy, -py * sy + f("translateY") + py, 0f, 0f, 1f)
                    pila += pila.last().makeConcat(m)
                }
                "path" -> out += Trazo(org.jetbrains.skia.PathBuilder(PathParser().parsePathString(a("pathData")!!).toPath().asSkiaPath()).transform(pila.last()).snapshot(), col("fillColor"), col("strokeColor"), f("strokeWidth") * pila.last().mat[0], a("strokeLineCap") == "round", a("strokeLineJoin") == "round")
            }
            XmlPullParser.END_TAG -> if (x.name == "group") pila.removeAt(pila.size - 1)
        }
        return Vector(w, h, vw, vh, out)
    }
}

private class PintorVector(private val v: Recursos.Vector) : Painter() {
    private val d = android.content.res.Resources.getSystem().displayMetrics.density
    override val intrinsicSize = Size(v.w * d, v.h * d)
    override fun DrawScope.onDraw() = drawIntoCanvas { v.dibuja(it.nativeCanvas, size.width, size.height) }
}

class DibujoVector(private val v: Recursos.Vector) : Drawable() {
    private val d = android.content.res.Resources.getSystem().displayMetrics.density
    override fun draw(canvas: Canvas) { canvas.save(); canvas.translate(bounds.left.toFloat(), bounds.top.toFloat()); v.dibuja(canvas.sk, bounds.width().toFloat(), bounds.height().toFloat()); canvas.restore() }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    override fun getIntrinsicWidth() = (v.w * d).toInt()
    override fun getIntrinsicHeight() = (v.h * d).toInt()
}
