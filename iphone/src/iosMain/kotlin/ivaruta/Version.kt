@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.iparsan.maprog.remote

import android.app.Application
import android.content.Context
import com.iparsan.maprog.recording.Ajustes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSURL
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.UIKit.UIApplication

/**
 * Mira si hay una versión nueva con la app cerrada. iOS decide cuándo: aquí solo se le pide que no sea antes de doce horas,
 * y a las apps que se abren poco les da menos ocasiones. Al abrir la app se mira siempre.
 */
object RevisaVersion {
    private const val ID = "app.ivaruta.version" // también en el Info.plist
    private const val CADA_S = 12 * 3600.0

    /** iOS solo lo admite mientras la app está arrancando */
    fun registra() { BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(ID, null) { t -> if (t != null) revisa(t) } }

    private fun revisa(t: BGTask) {
        programa(Application.actual)
        val j = CoroutineScope(Dispatchers.Main).launch { val si = Versiones.mira(); Versiones.avisa(Application.actual); t.setTaskCompletedWithSuccess(si) }
        t.expirationHandler = { j.cancel(); t.setTaskCompletedWithSuccess(false) }
    }

    fun programa(ctx: Context) {
        if (!Ajustes.actual.avisarVersion) { BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(ID); return }
        BGTaskScheduler.sharedScheduler.submitTaskRequest(BGAppRefreshTaskRequest(ID).apply { earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(CADA_S) }, null)
    }

    /** Abre Ivaruta en la tienda que haya; si no hay ninguna, la página que explica cómo se instala. */
    fun actualiza(ctx: Context) = abre(listOf("altstore-classic://viewApp?bundleID=app.ivaruta", "sidestore://", "https://ivaruta.app/iphone/"))
    private fun abre(us: List<String>) { UIApplication.sharedApplication.openURL(NSURL.URLWithString(us.first()) ?: return, emptyMap<Any?, Any>()) { si -> if (!si && us.size > 1) abre(us.drop(1)) } }
}
