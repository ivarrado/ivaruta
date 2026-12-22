package androidx.compose.ui.viewinterop

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

/** Una «vista» de las de Android que aquí se pinta con Compose (el mapa). */
interface Vista { @Composable fun Pinta(modifier: Modifier) }

@Composable
fun <T : Vista> AndroidView(factory: (Context) -> T, modifier: Modifier = Modifier, onRelease: (T) -> Unit = {}, update: (T) -> Unit = {}) {
    val c = LocalContext.current; val v = remember { factory(c) }
    SideEffect { update(v) }
    DisposableEffect(v) { onDispose { onRelease(v) } }
    v.Pinta(modifier)
}
