@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER")
package android.graphics.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import compat.nsData
import compat.enBytes
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSMutableData
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPageWithInfo
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.UIImage

/** PDF de varias hojas. Cada una se dibuja con el mismo código que en Android, a 300 puntos por pulgada, y se mete en el PDF. */
class PdfDocument {
    class PageInfo(val ancho: Int, val alto: Int, val numero: Int) { class Builder(val w: Int, val h: Int, val n: Int) { fun create() = PageInfo(w, h, n) } }
    class Page internal constructor(internal val i: PageInfo) { internal val b = Bitmap.createBitmap((i.ancho * K).toInt(), (i.alto * K).toInt(), Bitmap.Config.ARGB_8888); val canvas = Canvas(b).apply { drawColor(-1); scale(K, K) } }
    private val hojas = ArrayList<Pair<PageInfo, ByteArray>>()
    fun startPage(i: PageInfo) = Page(i)
    fun finishPage(p: Page) { hojas += p.i to ByteArrayOutputStream().also { p.b.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray() }
    fun writeTo(o: OutputStream) {
        val d = NSMutableData()
        UIGraphicsBeginPDFContextToData(d, CGRectZero.readValue(), null)
        for ((i, b) in hojas) { val r = CGRectMake(0.0, 0.0, i.ancho.toDouble(), i.alto.toDouble()); UIGraphicsBeginPDFPageWithInfo(r, null); UIImage(data = b.nsData()).drawInRect(r) }
        UIGraphicsEndPDFContext()
        o.write(d.enBytes())
    }
    fun close() {}
    private companion object { const val K = 300f / 72f }
}
