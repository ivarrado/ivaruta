@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package compat

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll as deLado
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn as Columna
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow as Fila
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll as deArribaAbajo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Las listas frenan igual que en cualquier app de iPhone, pero acaban en cuanto dejan de moverse a la vista.
 * Con lo que trae Compose siguen «moviéndose» un par de segundos más sin que se note, y el primer toque
 * en un botón solo servía para pararlas.
 */
internal object Frena : FlingBehavior {
    private val curva by lazy { exponentialDecay<Float>(frictionMultiplier = 2.002f / 4.2f, absVelocityThreshold = (24 * platform.UIKit.UIScreen.mainScreen.scale).toFloat()) }
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (abs(initialVelocity) < 1f) return initialVelocity
        var antes = 0f; var queda = initialVelocity
        AnimationState(initialValue = 0f, initialVelocity = initialVelocity).animateDecay(curva) {
            val d = value - antes; val hecho = scrollBy(d); antes = value; queda = velocity
            if (abs(d - hecho) > 0.5f) cancelAnimation() // ha llegado al final: lo que queda de impulso es para el rebote
        }
        return if (abs(queda) <= 30 * platform.UIKit.UIScreen.mainScreen.scale) 0f else queda
    }
}

fun Modifier.verticalScroll(state: ScrollState, enabled: Boolean = true): Modifier = deArribaAbajo(state, enabled, Frena)
fun Modifier.horizontalScroll(state: ScrollState, enabled: Boolean = true): Modifier = deLado(state, enabled, Frena)

@Composable
fun LazyColumn(
    modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top, horizontalAlignment: Alignment.Horizontal = Alignment.Start, content: LazyListScope.() -> Unit,
) = Columna(modifier, state, contentPadding, false, verticalArrangement, horizontalAlignment, Frena, content = content)

@Composable
fun LazyRow(
    modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start, verticalAlignment: Alignment.Vertical = Alignment.Top, content: LazyListScope.() -> Unit,
) = Fila(modifier, state, contentPadding, false, horizontalArrangement, verticalAlignment, Frena, content = content)

/** Una hoja tan alta que llega arriba del todo: mientras está abierta, la hora y la batería se ven sobre ella */
@Composable
fun BarraHoja(clara: Boolean) { val antes = androidx.compose.runtime.remember { App.clara }; DisposableEffect(clara) { App.barraClara(clara || antes); onDispose { App.barraClara(antes) } } }
