@file:Suppress("UNUSED_PARAMETER", "unused")
package androidx.core.app

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context

object ServiceCompat {
    const val STOP_FOREGROUND_REMOVE = 1
    /** «Primer plano» en Android es, en el iPhone, tener permiso para usar el GPS con la app en segundo plano. */
    fun startForeground(s: Service, id: Int, n: Notification, tipo: Int) = compat.Servicios.gps.segundoPlano(true)
    fun stopForeground(s: Service, f: Int) = compat.Servicios.gps.segundoPlano(false)
}
object NotificationCompat {
    const val CATEGORY_NAVIGATION = ""; const val FOREGROUND_SERVICE_IMMEDIATE = 1; const val VISIBILITY_PUBLIC = 1; const val PRIORITY_HIGH = 1
    class Builder(c: Context, canal: String) {
        private var t = ""; private var x: String? = null; private var fija = false; private var dura = 0L; private var toca: android.content.Intent? = null; private val b = ArrayList<Pair<String, android.content.Intent>>()
        fun setSmallIcon(i: Int) = this; fun setColor(i: Int) = this
        fun setContentTitle(s: CharSequence?): Builder { t = s?.toString().orEmpty(); return this }
        fun setContentText(s: CharSequence?): Builder { x = s?.toString(); return this }
        fun setOngoing(si: Boolean): Builder { fija = si; return this }
        fun setTimeoutAfter(ms: Int): Builder { dura = ms.toLong(); return this }
        fun setTimeoutAfter(ms: Long): Builder { dura = ms; return this }
        fun addAction(i: Int, s: CharSequence?, p: PendingIntent): Builder { b += s.toString() to p.i; return this }
        fun setOnlyAlertOnce(si: Boolean) = this; fun setSilent(si: Boolean) = this; fun setContentIntent(p: PendingIntent): Builder { toca = p.i; return this }; fun setCategory(s: String) = this
        fun setForegroundServiceBehavior(n: Int) = this; fun setVisibility(n: Int) = this; fun setUsesChronometer(si: Boolean) = this; fun setWhen(ms: Long) = this
        fun setShowWhen(si: Boolean) = this; fun setPriority(n: Int) = this; fun setAutoCancel(si: Boolean) = this
        fun build() = Notification(t, x, fija, b, dura, toca)
    }
}
