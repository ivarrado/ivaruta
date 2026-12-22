package androidx.activity.compose

import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

fun ComponentActivity.setContent(f: @Composable () -> Unit) { contenido = f }
/** Volver atrás: en el iPhone, deslizando desde el borde izquierdo. */
@Composable fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) = androidx.compose.ui.backhandler.BackHandler(enabled, onBack)

val LocalActivity = staticCompositionLocalOf<ComponentActivity?> { null }

/** Pide algo al sistema (un permiso, un archivo, una foto) y recibe la respuesta. */
class ManagedActivityResultLauncher<I, O> internal constructor(private val c: ActivityResultContract<I, O>, private val f: (O) -> Unit) { fun launch(i: I) = c.lanza(i) { r -> compat.enPantalla { f(r) } } }

@Composable
fun <I, O> rememberLauncherForActivityResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ManagedActivityResultLauncher<I, O> {
    val f = rememberUpdatedState(onResult)
    return remember { ManagedActivityResultLauncher(contract) { f.value(it) } }
}
