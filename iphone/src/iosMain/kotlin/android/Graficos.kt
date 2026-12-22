@file:Suppress("unused", "PropertyName", "FunctionName", "UNUSED_PARAMETER")
package android.graphics

import java.io.File
import java.io.OutputStream
import kotlin.math.max
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FontEdging
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.PathDirection
import org.jetbrains.skia.PathEffect as SkPathEffect
import org.jetbrains.skia.Rect as SkRect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.TextLine

/*
 * Dibujo de Android (Canvas, Paint, Path, Bitmap…) hecho con Skia, que es el mismo motor que usa Android por dentro:
 * los marcadores del mapa, la postal y la hoja en PDF salen iguales.
 */

object Color {
    const val WHITE = -1; const val BLACK = 0xFF000000.toInt(); const val TRANSPARENT = 0
    fun parseColor(s: String): Int { val h = s.removePrefix("#"); return if (h.length == 6) (0xFF000000 or h.toLong(16)).toInt() else h.toLong(16).toInt() }
    fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    fun rgb(r: Int, g: Int, b: Int) = argb(255, r, g, b)
}
object PixelFormat { const val TRANSLUCENT = -3 }

class Rect(var left: Int = 0, var top: Int = 0, var right: Int = 0, var bottom: Int = 0) {
    fun set(l: Int, t: Int, r: Int, b: Int) { left = l; top = t; right = r; bottom = b }
    fun width() = right - left; fun height() = bottom - top
    fun exactCenterX() = (left + right) * 0.5f; fun exactCenterY() = (top + bottom) * 0.5f
}

class RectF(var left: Float = 0f, var top: Float = 0f, var right: Float = 0f, var bottom: Float = 0f) {
    fun width() = right - left; fun height() = bottom - top
    fun centerX() = (left + right) * 0.5f; fun centerY() = (top + bottom) * 0.5f
    internal fun sk() = SkRect.makeLTRB(left, top, right, bottom)
}

class Matrix {
    internal var m = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    private fun por(a: FloatArray, b: FloatArray) = FloatArray(9) { i -> val f = i / 3; val c = i % 3; a[f * 3] * b[c] + a[f * 3 + 1] * b[c + 3] + a[f * 3 + 2] * b[c + 6] }
    private fun escala(x: Float, y: Float) = floatArrayOf(x, 0f, 0f, 0f, y, 0f, 0f, 0f, 1f)
    fun setScale(x: Float, y: Float) { m = escala(x, y) }
    fun postScale(x: Float, y: Float): Boolean { m = por(escala(x, y), m); return true }
    fun postTranslate(x: Float, y: Float): Boolean { m = por(floatArrayOf(1f, 0f, x, 0f, 1f, y, 0f, 0f, 1f), m); return true }
    fun postRotate(g: Float): Boolean { val r = g / 180.0 * kotlin.math.PI; val s = kotlin.math.sin(r).toFloat(); val c = kotlin.math.cos(r).toFloat(); m = por(floatArrayOf(c, -s, 0f, s, c, 0f, 0f, 0f, 1f), m); return true }
    internal fun sk() = org.jetbrains.skia.Matrix33(m[0], m[1], m[2], m[3], m[4], m[5], m[6], m[7], m[8])
    internal fun punto(x: Float, y: Float) = (m[0] * x + m[1] * y + m[2]) to (m[3] * x + m[4] * y + m[5])
}

open class ColorFilter internal constructor(internal val sk: org.jetbrains.skia.ColorFilter?)
class ColorMatrix(internal val v: FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)) {
    fun setScale(r: Float, g: Float, b: Float, a: Float) { v.fill(0f); v[0] = r; v[6] = g; v[12] = b; v[18] = a }
}
class ColorMatrixColorFilter(c: ColorMatrix) : ColorFilter(org.jetbrains.skia.ColorFilter.makeMatrix(org.jetbrains.skia.ColorMatrix(c.v)))

open class PathEffect internal constructor(internal val sk: SkPathEffect)
class DashPathEffect(trozos: FloatArray, fase: Float) : PathEffect(SkPathEffect.makeDash(trozos, fase))

open class Shader internal constructor(internal val sk: org.jetbrains.skia.Shader) { enum class TileMode { CLAMP, REPEAT, MIRROR } }
class LinearGradient(x0: Float, y0: Float, x1: Float, y1: Float, a: Int, b: Int, t: TileMode) : Shader(org.jetbrains.skia.Shader.makeLinearGradient(x0, y0, x1, y1, org.jetbrains.skia.Gradient(org.jetbrains.skia.Gradient.Colors(arrayOf(org.jetbrains.skia.Color4f(a), org.jetbrains.skia.Color4f(b)), null, org.jetbrains.skia.FilterTileMode.CLAMP))))

class Typeface internal constructor(internal val sk: org.jetbrains.skia.Typeface?) {
    companion object {
        const val NORMAL = 0; const val BOLD = 1
        private fun sistema(e: FontStyle) = Typeface(FontMgr.default.matchFamilyStyle(".AppleSystemUIFont", e) ?: FontMgr.default.matchFamilyStyle("Helvetica Neue", e) ?: FontMgr.default.matchFamilyStyle(null, e))
        val DEFAULT by lazy { sistema(FontStyle.NORMAL) }
        val DEFAULT_BOLD by lazy { sistema(FontStyle.BOLD) }
        fun create(familia: String, estilo: Int) = if (estilo == BOLD) DEFAULT_BOLD else DEFAULT
        internal fun deBytes(b: ByteArray) = Typeface(FontMgr.default.makeFromData(org.jetbrains.skia.Data.makeFromBytes(b)))
    }
}

class Paint(flags: Int = 0) {
    enum class Style { FILL, STROKE, FILL_AND_STROKE }
    enum class Cap { BUTT, ROUND, SQUARE }
    enum class Join { MITER, ROUND, BEVEL }
    enum class Align { LEFT, CENTER, RIGHT }
    internal val sk = org.jetbrains.skia.Paint().apply { isAntiAlias = flags and ANTI_ALIAS_FLAG != 0; color = Color.BLACK }
    var isFilterBitmap = flags and FILTER_BITMAP_FLAG != 0
    var isAntiAlias: Boolean get() = sk.isAntiAlias; set(v) { sk.isAntiAlias = v }
    var color: Int get() = sk.color; set(v) { sk.color = v }
    var alpha: Int get() = sk.alpha; set(v) { sk.alpha = v }
    var strokeWidth: Float get() = sk.strokeWidth; set(v) { sk.strokeWidth = v }
    var style: Style = Style.FILL; set(v) { field = v; sk.mode = when (v) { Style.FILL -> PaintMode.FILL; Style.STROKE -> PaintMode.STROKE; Style.FILL_AND_STROKE -> PaintMode.STROKE_AND_FILL } }
    var strokeCap: Cap = Cap.BUTT; set(v) { field = v; sk.strokeCap = when (v) { Cap.BUTT -> PaintStrokeCap.BUTT; Cap.ROUND -> PaintStrokeCap.ROUND; Cap.SQUARE -> PaintStrokeCap.SQUARE } }
    var strokeJoin: Join = Join.MITER; set(v) { field = v; sk.strokeJoin = when (v) { Join.MITER -> PaintStrokeJoin.MITER; Join.ROUND -> PaintStrokeJoin.ROUND; Join.BEVEL -> PaintStrokeJoin.BEVEL } }
    var pathEffect: PathEffect? = null; set(v) { field = v; sk.pathEffect = v?.sk }
    var shader: Shader? = null; set(v) { field = v; sk.shader = v?.sk }
    var colorFilter: ColorFilter? = null; set(v) { field = v; sk.colorFilter = v?.sk }
    var textAlign = Align.LEFT
    var isFakeBoldText = false; set(v) { field = v; letra = null }
    var textSize = 12f; set(v) { field = v; letra = null }
    var typeface: Typeface? = null; set(v) { field = v; letra = null }
    /** Sombra (o halo) del texto: radio, desplazamiento y color */
    internal class Sombra(val r: Float, val x: Float, val y: Float, val c: Int)
    internal var sombra: Sombra? = null
    fun setShadowLayer(r: Float, x: Float, y: Float, c: Int) { sombra = if (r > 0) Sombra(r, x, y, c) else null }
    private var letra: org.jetbrains.skia.Font? = null
    internal val fuente get() = letra ?: org.jetbrains.skia.Font((typeface ?: Typeface.DEFAULT).sk, textSize).apply { isSubpixel = true; edging = FontEdging.ANTI_ALIAS; isEmboldened = isFakeBoldText }.also { letra = it }
    fun measureText(t: String): Float = TextLine.make(t, fuente).width
    fun ascent() = fuente.metrics.ascent
    fun descent() = fuente.metrics.descent
    companion object { const val ANTI_ALIAS_FLAG = 1; const val FILTER_BITMAP_FLAG = 2; const val SUBPIXEL_TEXT_FLAG = 128 }
}

/** Trazado. Guarda las órdenes y crea el de Skia al dibujar. */
class Path() {
    private var c = org.jetbrains.skia.PathBuilder(); private var hecho: org.jetbrains.skia.Path? = null
    constructor(o: Path) : this() { c.addPath(o.sk()) ; isEmpty = o.isEmpty }
    internal constructor(p: org.jetbrains.skia.Path) : this() { c.addPath(p); isEmpty = p.isEmpty }
    var isEmpty = true; private set
    private inline fun con(f: org.jetbrains.skia.PathBuilder.() -> Unit) { hecho = null; isEmpty = false; c.f() }
    fun moveTo(x: Float, y: Float) = con { moveTo(x, y) }
    fun lineTo(x: Float, y: Float) = con { lineTo(x, y) }
    fun quadTo(a: Float, b: Float, x: Float, y: Float) = con { quadTo(a, b, x, y) }
    fun cubicTo(a: Float, b: Float, d: Float, e: Float, x: Float, y: Float) = con { cubicTo(a, b, d, e, x, y) }
    fun close() = con { closePath() }
    fun arcTo(l: Float, t: Float, r: Float, b: Float, desde: Float, gira: Float, nuevo: Boolean) = con { arcTo(SkRect.makeLTRB(l, t, r, b), desde, gira, nuevo) }
    fun addCircle(x: Float, y: Float, r: Float) = con { addCircle(x, y, r, PathDirection.CLOCKWISE) }
    fun addPath(o: Path) = con { addPath(o.sk()) }
    fun reset() { hecho = null; isEmpty = true; c = org.jetbrains.skia.PathBuilder() }
    fun transform(m: Matrix) { c.transform(m.sk()); hecho = null }
    internal fun sk(): org.jetbrains.skia.Path = hecho ?: c.snapshot().also { hecho = it }
}

class Bitmap internal constructor(internal val sk: org.jetbrains.skia.Bitmap) {
    enum class Config { ARGB_8888, RGB_565 }
    enum class CompressFormat { JPEG, PNG }
    val width get() = sk.width; val height get() = sk.height
    private var copia: Image? = null
    /** La imagen lista para pintar. Si se ha dibujado encima, se vuelve a sacar. */
    internal fun imagen(): Image = copia ?: Image.makeFromBitmap(sk).also { copia = it }
    internal fun cambiada() { copia = null }
    fun recycle() {}
    fun getPixels(px: IntArray, desde: Int, paso: Int, x: Int, y: Int, w: Int, h: Int) {
        val b = sk.readPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL), w * 4, x, y) ?: error("Imagen ilegible")
        for (j in 0 until h) for (i in 0 until w) { val k = (j * w + i) * 4; px[desde + j * paso + i] = (b[k].toInt() and 255) or (b[k + 1].toInt() and 255 shl 8) or (b[k + 2].toInt() and 255 shl 16) or (b[k + 3].toInt() shl 24) }
    }
    fun getPixel(x: Int, y: Int): Int { val a = IntArray(1); getPixels(a, 0, 1, x, y, 1, 1); return a[0] }
    fun compress(f: CompressFormat, calidad: Int, o: OutputStream): Boolean { val d = imagen().encodeToData(if (f == CompressFormat.JPEG) EncodedImageFormat.JPEG else EncodedImageFormat.PNG, calidad) ?: return false; o.write(d.bytes); return true }
    companion object {
        private fun vacia(w: Int, h: Int) = org.jetbrains.skia.Bitmap().apply { check(allocPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.PREMUL))) { "Sin memoria para la imagen" } }
        fun createBitmap(w: Int, h: Int, c: Config) = Bitmap(vacia(w, h).apply { erase(0) })
        fun createBitmap(px: IntArray, w: Int, h: Int, c: Config): Bitmap {
            val b = ByteArray(w * h * 4)
            for (i in px.indices) { val p = px[i]; val a = p ushr 24; val m = { v: Int -> ((v * a + 127) / 255).toByte() }; b[i * 4] = m(p and 255); b[i * 4 + 1] = m(p shr 8 and 255); b[i * 4 + 2] = m(p shr 16 and 255); b[i * 4 + 3] = a.toByte() }
            return Bitmap(vacia(w, h).apply { installPixels(imageInfo, b, w * 4) })
        }
        /** Un trozo de otra imagen, girado o escalado. */
        fun createBitmap(o: Bitmap, x: Int, y: Int, w: Int, h: Int, m: Matrix, suave: Boolean): Bitmap {
            val e = listOf(m.punto(0f, 0f), m.punto(w.toFloat(), 0f), m.punto(0f, h.toFloat()), m.punto(w.toFloat(), h.toFloat()))
            val x0 = e.minOf { it.first }; val y0 = e.minOf { it.second }
            val r = createBitmap(max(1, kotlin.math.round(e.maxOf { it.first } - x0).toInt()), max(1, kotlin.math.round(e.maxOf { it.second } - y0).toInt()), Config.ARGB_8888)
            org.jetbrains.skia.Canvas(r.sk).apply { translate(-x0, -y0); concat(m.sk()); drawImageRect(o.imagen(), SkRect.makeXYWH(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat()), SkRect.makeWH(w.toFloat(), h.toFloat()), SUAVE, null, true) }
            return r
        }
        internal val SUAVE: SamplingMode = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)
        internal fun de(i: Image): Bitmap = Bitmap(vacia(i.width, i.height)).also { check(i.readPixels(it.sk)) { "Imagen ilegible" } }
    }
}

object BitmapFactory {
    class Options { var inJustDecodeBounds = false; var outWidth = -1; var outHeight = -1; var inSampleSize = 1 }
    fun decodeByteArray(b: ByteArray, desde: Int, n: Int): Bitmap? = runCatching { Bitmap.de(Image.makeFromEncoded(if (desde == 0 && n == b.size) b else b.copyOfRange(desde, desde + n))) }.getOrNull()
    /** Las fotos del iPhone pueden venir en HEIC, que Skia no abre: las abre iOS y ya vienen derechas. */
    fun decodeFile(ruta: String, o: Options? = null): Bitmap? {
        val f = File(ruta); if (!f.exists()) return null
        val i = runCatching { Image.makeFromEncoded(f.readBytes()) }.getOrNull() ?: return null
        if (o?.inJustDecodeBounds == true) { o.outWidth = i.width; o.outHeight = i.height; return null }
        val k = o?.inSampleSize ?: 1; if (k <= 1) return Bitmap.de(i)
        val r = Bitmap.createBitmap(max(1, i.width / k), max(1, i.height / k), Bitmap.Config.ARGB_8888)
        org.jetbrains.skia.Canvas(r.sk).drawImageRect(i, SkRect.makeWH(i.width.toFloat(), i.height.toFloat()), SkRect.makeWH(r.width.toFloat(), r.height.toFloat()), Bitmap.SUAVE, null, true); return r
    }
}

open class Canvas internal constructor(internal val sk: org.jetbrains.skia.Canvas, private val b: Bitmap? = null) {
    constructor(b: Bitmap) : this(org.jetbrains.skia.Canvas(b.sk), b)
    private inline fun toca(f: () -> Unit) { f(); b?.cambiada() }
    fun save(): Int = sk.save()
    fun restore() { sk.restore() }
    fun translate(x: Float, y: Float) { sk.translate(x, y) }
    fun scale(x: Float, y: Float) { sk.scale(x, y) }
    fun rotate(g: Float, x: Float = 0f, y: Float = 0f) { sk.translate(x, y); sk.rotate(g); sk.translate(-x, -y) }
    fun drawColor(c: Int) = toca { sk.clear(c) }
    fun drawPath(p: Path, k: Paint) = toca { sk.drawPath(p.sk(), k.sk) }
    fun drawCircle(x: Float, y: Float, r: Float, k: Paint) = toca { sk.drawCircle(x, y, r, k.sk) }
    fun drawLine(a: Float, b: Float, c: Float, d: Float, k: Paint) = toca { val m = k.sk.mode; k.sk.mode = PaintMode.STROKE; sk.drawLine(a, b, c, d, k.sk); k.sk.mode = m }
    fun drawRect(l: Float, t: Float, r: Float, b: Float, k: Paint) = toca { sk.drawRect(SkRect.makeLTRB(l, t, r, b), k.sk) }
    fun drawRect(r: RectF, k: Paint) = drawRect(r.left, r.top, r.right, r.bottom, k)
    fun drawRoundRect(r: RectF, x: Float, y: Float, k: Paint) = toca { sk.drawRRect(org.jetbrains.skia.RRect.makeLTRB(r.left, r.top, r.right, r.bottom, x, y), k.sk) }
    fun drawArc(r: RectF, desde: Float, gira: Float, centro: Boolean, k: Paint) = toca { sk.drawArc(r.left, r.top, r.right, r.bottom, desde, gira, centro, k.sk) }
    fun drawBitmap(m: Bitmap, de: Rect?, a: RectF, k: Paint?) = toca {
        val o = if (de == null) SkRect.makeWH(m.width.toFloat(), m.height.toFloat()) else SkRect.makeLTRB(de.left.toFloat(), de.top.toFloat(), de.right.toFloat(), de.bottom.toFloat())
        sk.drawImageRect(m.imagen(), o, a.sk(), if (k?.isFilterBitmap == false) SamplingMode.DEFAULT else Bitmap.SUAVE, k?.sk, true)
    }
    fun drawText(t: String, x: Float, y: Float, k: Paint) = toca {
        val l = TextLine.make(t, k.fuente); val px = when (k.textAlign) { Paint.Align.LEFT -> x; Paint.Align.CENTER -> x - l.width / 2; Paint.Align.RIGHT -> x - l.width }
        k.sombra?.let { s -> val q = org.jetbrains.skia.Paint().apply { color = s.c; isAntiAlias = true; maskFilter = org.jetbrains.skia.MaskFilter.makeBlur(org.jetbrains.skia.FilterBlurMode.NORMAL, s.r * 0.57735f + 0.5f) }; repeat(2) { sk.drawTextLine(l, px + s.x, y + s.y, q) } }
        sk.drawTextLine(l, px, y, k.sk)
    }
}
