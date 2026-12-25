@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package compat

import android.app.Notification
import android.app.Service
import android.content.Intent
import com.iparsan.maprog.ui.MainActivity
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationAction
import platform.UserNotifications.UNNotificationActionOptionNone
import platform.UserNotifications.UNNotificationCategory
import platform.UserNotifications.UNNotificationCategoryOptionNone
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/**
 * Notificaciones. Los avisos (te has salido, el GPS está apagado…) salen con sus botones, como en Android.
 * La notificación fija con el cronómetro no existe en iOS: mientras se graba, iOS enseña arriba el indicador azul de ubicación.
 */
object Avisos {
    private val centro get() = UNUserNotificationCenter.currentNotificationCenter()
    private val ordenes = HashMap<String, Intent>()

    private val del = object : NSObject(), UNUserNotificationCenterDelegateProtocol {
        override fun userNotificationCenter(center: UNUserNotificationCenter, willPresentNotification: UNNotification, withCompletionHandler: (UNNotificationPresentationOptions) -> Unit) = withCompletionHandler(UNNotificationPresentationOptionBanner)
        override fun userNotificationCenter(center: UNUserNotificationCenter, didReceiveNotificationResponse: UNNotificationResponse, withCompletionHandler: () -> Unit) {
            val o = ordenes[didReceiveNotificationResponse.actionIdentifier]
            // Al tocarla, lo que diga ella. Va dentro de la notificación porque puede tocarse con la app cerrada
            if (o != null) Service.arranca(o) else App.abre(Intent(didReceiveNotificationResponse.notification.request.content.userInfo[TOCA] as? String ?: MainActivity.ACTION_GRABAR))
            withCompletionHandler()
        }
    }
    fun prepara() { centro.delegate = del }
    fun pide(f: (Boolean) -> Unit) = centro.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { si, _ -> enPantalla { f(si) } }

    fun pon(id: Int, n: Notification) {
        if (n.fija) return
        val cat = "aviso" + n.botones.joinToString("") { "." + it.second.action }
        n.botones.forEach { (_, i) -> ordenes[i.action!!] = i }
        centro.setNotificationCategories(CATEGORIAS.apply { put(cat, UNNotificationCategory.categoryWithIdentifier(cat, n.botones.map { (t, i) -> UNNotificationAction.actionWithIdentifier(i.action!!, t, UNNotificationActionOptionNone) }, emptyList<Any>(), UNNotificationCategoryOptionNone)) }.values.toSet())
        val c = UNMutableNotificationContent().apply { setTitle(n.titulo); n.texto?.let { setBody(it) }; setCategoryIdentifier(cat); setSound(UNNotificationSound.defaultSound); n.toca?.action?.let { setUserInfo(mapOf(TOCA to it)) } }
        centro.addNotificationRequest(UNNotificationRequest.requestWithIdentifier("$id", c, null)) { }
        if (n.dura > 0) luego(n.dura) { quita(id) }
    }
    private const val TOCA = "toca"
    private val CATEGORIAS = HashMap<String, UNNotificationCategory>()
    fun quita(id: Int) = centro.removeDeliveredNotificationsWithIdentifiers(listOf("$id"))
}
