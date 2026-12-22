package android.content.res

class DisplayMetrics(val density: Float) { var widthPixels = 0; var heightPixels = 0 }
class Resources private constructor() {
    val displayMetrics: DisplayMetrics by lazy { DisplayMetrics(platform.UIKit.UIScreen.mainScreen.scale.toFloat()) }
    companion object { private val uno = Resources(); fun getSystem() = uno }
}
