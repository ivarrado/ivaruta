@file:Suppress("UNUSED_PARAMETER", "unused")
package android.app

import android.content.Context
import android.content.Intent
import android.os.IBinder
import kotlin.reflect.KClass

open class Application : Context() {
    override val applicationContext: Context get() = this
    open fun onCreate() {}
    init { actual = this }
    companion object { lateinit var actual: Application }
}

/** Una tarea que sigue en marcha sin pantalla. En el iPhone la mantiene viva el permiso de ubicación en segundo plano. */
abstract class Service : Context() {
    override val applicationContext: Context get() = Application.actual
    abstract fun onBind(intent: Intent?): IBinder?
    open fun onCreate() {}
    open fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY
    open fun onDestroy() {}
    fun stopSelf() { val k = vivos.entries.firstOrNull { it.value === this }?.key ?: return; vivos.remove(k); onDestroy() }
    companion object {
        const val START_STICKY = 1; const val START_NOT_STICKY = 2
        private val vivos = HashMap<KClass<*>, Service>()
        /** Cómo se crea cada servicio (lo dice la app al arrancar) */
        val fabrica = HashMap<KClass<*>, () -> Service>()
        internal fun arranca(i: Intent) = compat.enPantalla {
            val k = i.clase!!; val s = vivos[k] ?: fabrica.getValue(k)().also { vivos[k] = it; it.onCreate() }
            s.onStartCommand(i, 0, 1)
        }
    }
}

class PendingIntent private constructor(internal val i: Intent) {
    companion object {
        const val FLAG_IMMUTABLE = 0; const val FLAG_UPDATE_CURRENT = 0
        fun getActivity(c: Context, n: Int, i: Intent, f: Int) = PendingIntent(i)
        fun getService(c: Context, n: Int, i: Intent, f: Int) = PendingIntent(i)
    }
}

class Notification internal constructor(internal val titulo: String, internal val texto: String?, internal val fija: Boolean, internal val botones: List<Pair<String, Intent>>, internal val dura: Long, internal val toca: Intent? = null)
class NotificationChannel(val id: String, val nombre: String, val importancia: Int) { var description: String? = null; fun enableVibration(si: Boolean) {}; fun setSound(a: Any?, b: Any?) {} }
class NotificationManager {
    fun createNotificationChannel(c: NotificationChannel) {}
    fun notify(id: Int, n: Notification) = compat.Avisos.pon(id, n)
    fun cancel(id: Int) = compat.Avisos.quita(id)
    companion object { const val IMPORTANCE_LOW = 2; const val IMPORTANCE_DEFAULT = 3; const val IMPORTANCE_HIGH = 4 }
}
