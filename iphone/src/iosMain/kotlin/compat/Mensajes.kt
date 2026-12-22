package compat

import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UILabel
import platform.UIKit.UIView
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

/** Los mensajes breves de Android («Ruta importada»). Van en su propia capa para verse también encima de las hojas y los diálogos. */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
object Mensajes {
    private var puesto: UIView? = null; private var turno = 0
    /** El último, para las pruebas */
    var ultimo: String? = null; private set

    internal fun ventana(): UIWindow? = UIApplication.sharedApplication.connectedScenes.firstNotNullOfOrNull { s -> (s as? UIWindowScene)?.windows?.let { v -> (v.firstOrNull { (it as UIWindow).isKeyWindow() } ?: v.firstOrNull()) as UIWindow? } }

    fun pon(t: String, ms: Long) = enPantalla {
        ultimo = t; val v = ventana() ?: return@enPantalla
        puesto?.removeFromSuperview(); val yo = ++turno
        val ancho = v.bounds.useAncho(); val alto = v.bounds.useAlto()
        val l = UILabel().apply { text = t; textColor = UIColor.whiteColor; numberOfLines = 0; textAlignment = NSTextAlignmentCenter; font = UIFont.fontWithName("Barlow-Medium", 15.0) ?: UIFont.systemFontOfSize(15.0) }
        val c = l.sizeThatFits(platform.CoreGraphics.CGSizeMake(ancho - 96, 400.0)); val w = c.useW(); val h = c.useH()
        val caja = UIView(CGRectMake((ancho - w - 40) / 2, alto - h - 22 - 118, w + 40, h + 22)).apply { backgroundColor = UIColor(red = 0.18, green = 0.23, blue = 0.22, alpha = 0.96); layer.cornerRadius = minOf(22.0, (h + 22) / 2); userInteractionEnabled = false; alpha = 0.0; addSubview(l) }
        l.setFrame(CGRectMake(20.0, 11.0, w, h))
        v.addSubview(caja); puesto = caja
        UIView.animateWithDuration(0.18) { caja.alpha = 1.0 }
        platform.UIKit.UIAccessibilityPostNotification(platform.UIKit.UIAccessibilityAnnouncementNotification, t)
        luego(ms) { if (yo == turno) UIView.animateWithDuration(0.25, animations = { caja.alpha = 0.0 }, completion = { _ -> caja.removeFromSuperview() }) }
    }
}
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class) private fun kotlinx.cinterop.CValue<platform.CoreGraphics.CGRect>.useAncho() = useContents { size.width }
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class) private fun kotlinx.cinterop.CValue<platform.CoreGraphics.CGRect>.useAlto() = useContents { size.height }
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class) private fun kotlinx.cinterop.CValue<platform.CoreGraphics.CGSize>.useW() = useContents { kotlin.math.ceil(width) }
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class) private fun kotlinx.cinterop.CValue<platform.CoreGraphics.CGSize>.useH() = useContents { kotlin.math.ceil(height) }
