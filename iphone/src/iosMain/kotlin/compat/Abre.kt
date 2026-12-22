@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package compat

import android.content.Intent
import android.net.Uri
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

/** Abrir cosas fuera de la app: compartir, llamar, mapas, ajustes. */
object Abre {
    /** La pantalla de más arriba: desde ella se abre lo nuevo aunque haya una hoja o un diálogo delante. */
    fun arriba(): UIViewController? { var v = Mensajes.ventana()?.rootViewController ?: return null; while (true) v = v.presentedViewController?.takeIf { !it.isBeingDismissed() } ?: return v }

    fun actividad(i: Intent) {
        val j = i.dentro ?: i
        when (j.action) {
            Intent.ACTION_SEND -> comparte(listOfNotNull(j.extras[Intent.EXTRA_TEXT] as? String, (j.extras[Intent.EXTRA_STREAM] as? Uri)?.url))
            Intent.ACTION_DIAL, Intent.ACTION_VIEW -> { val u = j.data!!; if (u.scheme == "geo") mapas(u) else if (j.navegador && u.scheme == "https") url(NSURL.URLWithString("x-safari-$u") ?: error("Dirección mal escrita")) else url(u.url ?: error("Dirección mal escrita")) }
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS -> url(NSURL.URLWithString(UIApplicationOpenSettingsURLString)!!)
            else -> error("No hay ninguna app para eso")
        }
    }
    fun url(u: NSURL) {
        val a = UIApplication.sharedApplication
        if (u.scheme == "tel" && !a.canOpenURL(u)) error("Este dispositivo no puede llamar")
        a.openURL(u, emptyMap<Any?, Any>(), null)
    }
    private fun comparte(cosas: List<Any>) = enPantalla {
        val v = arriba() ?: return@enPantalla
        val c = UIActivityViewController(cosas, null)
        c.popoverPresentationController?.apply { sourceView = v.view; v.view.bounds.useContents { sourceRect = CGRectMake(size.width / 2, size.height - 40, 1.0, 1.0) } }
        v.presentViewController(c, true, null)
    }
    /** «geo:0,0?q=lat,lon(nombre)»: abre Mapas de Apple con cómo llegar. */
    private fun mapas(u: Uri) {
        val q = u.toString().substringAfter("q="); val (la, lo) = q.substringBefore('(').split(','); val n = q.substringAfter('(', "").substringBeforeLast(')')
        url(NSURL.URLWithString("https://maps.apple.com/?daddr=$la,$lo&q=$n") ?: error("Dirección mal escrita"))
    }
}
