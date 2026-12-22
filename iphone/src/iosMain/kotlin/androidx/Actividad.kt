@file:Suppress("UNUSED_PARAMETER", "unused")
package androidx.activity

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

class SystemBarStyle { companion object { fun dark(c: Int) = SystemBarStyle() } }

/** La pantalla principal: en Android la crea el sistema; en el iPhone, [compat.App]. */
open class ComponentActivity : Context(), LifecycleOwner {
    private val registro = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registro
    var intent: Intent? = null
    fun setIntent(i: Intent) { intent = i }
    val application: Application get() = Application.actual
    val window = Window()
    internal var contenido: @Composable () -> Unit = {}
    open fun onCreate(savedInstanceState: Bundle?) { registro.currentState = Lifecycle.State.RESUMED }
    open fun onStart() {}
    open fun onNewIntent(intent: Intent) {}
}
fun ComponentActivity.enableEdgeToEdge(s: SystemBarStyle = SystemBarStyle()) {}
