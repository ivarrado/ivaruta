@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package compat

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Dónde está la hoja: 0, abierta del todo; [alto], escondida */
private class Sitio(val ambito: CoroutineScope, val dens: Float, val fuera: () -> Unit) : NestedScrollConnection {
    var y by mutableFloatStateOf(Float.MAX_VALUE); var alto = 0f; private var mueve: Job? = null; private var cerrando = false
    val visto get() = if (alto <= 0f || y >= alto) 0f else 1 - y / alto

    fun mide(h: Float) { val nueva = alto == 0f && h > 0; alto = h; if (nueva) { y = h; va(0f, 0f) } }
    private fun va(a: Float, v: Float) { mueve?.cancel(); mueve = ambito.launch { animate(y, a, v, tween(260)) { n, _ -> y = n.coerceAtLeast(0f) } } }
    // La velocidad que da Compose no vale: la mide dentro de la hoja, que se está moviendo con el dedo
    private val paso = ArrayDeque<Pair<Long, Float>>()
    private fun velocidad(): Float { val t = compat.System.currentTimeMillis(); val l = paso.filter { t - it.first < 120 }; paso.clear(); return if (l.size < 2 || l.last().first == l.first().first) 0f else (l.last().second - l.first().second) * 1000 / (l.last().first - l.first().first) }
    fun arrastra(d: Float) { if (cerrando) return; mueve?.cancel(); y = (y + d).coerceIn(0f, alto); paso.addLast(compat.System.currentTimeMillis() to y); if (paso.size > 40) paso.removeFirst() }
    fun suelta() { if (cerrando) return; val v = velocidad(); App.apunta("hoja: suelta en ${y.toInt()} de ${alto.toInt()} a ${v.toInt()}"); if (v > 450 * dens || y > minOf(alto * 0.25f, 150 * dens) && v > -300 * dens) cierra() else if (y > 0) va(0f, 0f) }
    /** Pase lo que pase con la animación, en medio segundo la hoja está cerrada: en el iPhone no hay botón «atrás» para salir de ella */
    fun cierra() { if (cerrando) return; cerrando = true; App.apunta("hoja: se cierra"); mueve?.cancel()
        ambito.launch { withTimeoutOrNull(500) { animate(y, alto, 0f, tween(200)) { n, _ -> y = n } } ?: App.apunta("hoja: sin animación"); fuera(); App.apunta("hoja: cerrada") } }

    // Lo de dentro se desliza primero; al llegar arriba, el dedo sigue bajando la hoja
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (available.y >= 0 || y <= 0f) return Offset.Zero; val a = y; arrastra(available.y); return Offset(0f, y - a) }
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (available.y <= 0 || source != NestedScrollSource.UserInput) return Offset.Zero; val a = y; arrastra(available.y); return Offset(0f, y - a) }
    override suspend fun onPreFling(available: Velocity): Velocity { if (y <= 0f) return Velocity.Zero; suelta(); return available }
}

/**
 * La hoja que sube desde abajo. La de Material para iPhone se queda bloqueada, sin poder cerrarse, si cambia de
 * tamaño mientras está abierta (al elegir otro mapa, por ejemplo). Esta hace lo mismo: se cierra al tocar fuera,
 * al tocar la rayita o al tirar hacia abajo, y por alta que sea siempre deja arriba un trozo de fondo que tocar
 * (en la franja de la hora no vale: esos toques se los queda iOS).
 */
@Composable
fun ModalBottomSheet(onDismissRequest: () -> Unit, modifier: Modifier = Modifier, @Suppress("UNUSED_PARAMETER") sheetState: SheetState = rememberModalBottomSheetState(), content: @Composable ColumnScope.() -> Unit) {
    val fuera by rememberUpdatedState(onDismissRequest); val a = rememberCoroutineScope(); val dens = LocalDensity.current.density
    val s = remember { Sitio(a, dens) { fuera() } }
    Dialog({ s.cierra() }, DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, usePlatformInsets = false, useSoftwareKeyboardInset = false, scrimColor = androidx.compose.ui.graphics.Color.Transparent, animateTransition = false)) {
        val sombra = BottomSheetDefaults.ScrimColor
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().drawBehind { drawRect(sombra, alpha = s.visto) }.pointerInput(s) { detectTapGestures { s.cierra() } }.semantics { contentDescription = "Cerrar hoja"; onClick { s.cierra(); true } })
            Surface(
                modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.statusBars).padding(top = 36.dp).widthIn(max = BottomSheetDefaults.SheetMaxWidth).fillMaxWidth()
                    .onSizeChanged { s.mide(it.height.toFloat()) }.offset { IntOffset(0, s.y.coerceAtMost(20_000f).toInt()) }.nestedScroll(s)
                    .draggable(rememberDraggableState { s.arrastra(it) }, Orientation.Vertical, onDragStopped = { s.suelta() }),
                shape = BottomSheetDefaults.ExpandedShape, color = BottomSheetDefaults.ContainerColor,
            ) {
                Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)) {
                    Box(Modifier.align(Alignment.CenterHorizontally).pointerInput(s) { detectTapGestures { s.cierra() } }) { BottomSheetDefaults.DragHandle() }
                    content()
                }
            }
        }
    }
}
