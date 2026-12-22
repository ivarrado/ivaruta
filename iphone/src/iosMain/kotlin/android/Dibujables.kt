@file:Suppress("UNUSED_PARAMETER", "unused", "DEPRECATION")
package android.graphics.drawable

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF

abstract class Drawable {
    val bounds = Rect()
    fun setBounds(l: Int, t: Int, r: Int, b: Int) = bounds.set(l, t, r, b)
    abstract fun draw(canvas: Canvas)
    abstract fun setAlpha(alpha: Int)
    abstract fun setColorFilter(colorFilter: ColorFilter?)
    @Deprecated("Deprecated in Java") open fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    open fun getIntrinsicWidth(): Int = -1
    open fun getIntrinsicHeight(): Int = -1
}
class BitmapDrawable(r: Any?, val bitmap: Bitmap) : Drawable() {
    override fun draw(canvas: Canvas) = canvas.drawBitmap(bitmap, null, RectF(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat()), null)
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    override fun getIntrinsicWidth() = bitmap.width
    override fun getIntrinsicHeight() = bitmap.height
}
