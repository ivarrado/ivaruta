package coil.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import okio.Path.Companion.toPath

/** Las direcciones «file://» y los archivos se abren por su ruta: la carpeta de la app cambia de sitio en cada instalación. */
private fun modelo(m: Any?): Any? = when (m) {
    is java.io.File -> m.path.toPath()
    is String -> if (m.startsWith("file:")) android.net.Uri.parse(m).path?.let { compat.App.alDia(it).toPath() } else m
    else -> m
}
@Composable
fun AsyncImage(model: Any?, contentDescription: String?, modifier: Modifier = Modifier, alignment: Alignment = Alignment.Center, contentScale: ContentScale = ContentScale.Fit, alpha: Float = 1f, colorFilter: ColorFilter? = null, onError: ((Any) -> Unit)? = null, onSuccess: ((Any) -> Unit)? = null) =
    coil3.compose.AsyncImage(modelo(model), contentDescription, modifier, alignment = alignment, contentScale = contentScale, alpha = alpha, colorFilter = colorFilter, onError = { onError?.invoke(it) }, onSuccess = { onSuccess?.invoke(it) })
