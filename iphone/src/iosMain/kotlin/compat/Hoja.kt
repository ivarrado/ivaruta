@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package compat

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ModalBottomSheet as HojaDeMaterial
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * La hoja que sube desde abajo, como las del iPhone: nunca tapa la hora, así que siempre queda un trozo de fondo
 * que tocar para cerrarla (aquí no hay botón «atrás»), y al tirar de la rayita hacia abajo se cierra seguro.
 */
@Composable
fun ModalBottomSheet(onDismissRequest: () -> Unit, modifier: Modifier = Modifier, sheetState: SheetState = rememberModalBottomSheetState(), content: @Composable ColumnScope.() -> Unit) {
    val cierra = rememberUpdatedState(onDismissRequest); val a = rememberCoroutineScope()
    HojaDeMaterial(
        onDismissRequest, modifier.windowInsetsPadding(WindowInsets.statusBars), sheetState,
        contentWindowInsets = { WindowInsets.navigationBars },
        dragHandle = {
            Box(Modifier.fillMaxWidth().pointerInput(sheetState) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); var y = d.position.y
                    while (true) { val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == d.id } ?: break; y = c.position.y; if (!c.pressed) break }
                    // Si la hoja ha ido detrás del dedo, aquí no se ha movido nada. Si no, se cierra igualmente
                    if (y - d.position.y > 90.dp.toPx()) a.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) cierra.value() }
                }
            }, contentAlignment = Alignment.Center) { BottomSheetDefaults.DragHandle() }
        },
        content = content,
    )
}
