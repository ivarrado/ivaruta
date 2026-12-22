package com.iparsan.maprog.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iparsan.maprog.ui.theme.PositionBlue
import com.iparsan.maprog.ui.theme.cifra
import com.iparsan.maprog.util.Fmt
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import kotlin.math.abs
import kotlin.math.roundToInt

/** Todo lo que hace falta para dibujar el perfil, calculado una sola vez por ruta. */
class DatosPerfil(val puntos: List<TrackPt>) {
    val cum = TrackMath.cumulative(puntos)
    val total = (cum.lastOrNull() ?: 0.0).coerceAtLeast(1.0)
    val max = puntos.maxOfOrNull { it.ele } ?: 0.0
    val min = puntos.minOfOrNull { it.ele } ?: 0.0
    val pendientes = TrackMath.slopes(puntos, cum)
    val hayAltitud get() = max - min >= 1

    /** Punto de la ruta que está a [m] metros de la salida (interpolado entre dos). */
    fun en(m: Double): TrackPt {
        val i = cum.binarySearch(m).let { if (it < 0) -it - 1 else it }.coerceIn(1, puntos.size - 1)
        val a = puntos[i - 1]; val b = puntos[i]; val d = cum[i] - cum[i - 1]
        val t = if (d <= 0) 0.0 else ((m - cum[i - 1]) / d).coerceIn(0.0, 1.0)
        return TrackPt(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t, a.ele + (b.ele - a.ele) * t)
    }
    fun pendienteEn(m: Double) = pendientes[cum.binarySearch(m).let { if (it < 0) -it - 1 else it }.coerceIn(0, puntos.size - 1)]
}

private fun colorPendiente(p: Double) = when {
    abs(p) < 6 -> Color(0xFF2E8B57)
    abs(p) < 12 -> Color(0xFFE0A100)
    abs(p) < 20 -> Color(0xFFE0650B)
    else -> Color(0xFFC62828)
}

/**
 * Perfil de elevación con la línea coloreada según la pendiente. Al pasar el dedo dice la altitud, la distancia y
 * la pendiente de ese punto, y [onPunto] lo señala en el mapa. [progresoM]: por dónde vas al seguir la ruta.
 */
@Composable
fun PerfilElevacion(
    datos: DatosPerfil, modifier: Modifier = Modifier, alto: Dp = 130.dp, progresoM: Double? = null, leyenda: Boolean = true, onPunto: ((TrackPt?) -> Unit)? = null,
) {
    if (datos.puntos.size < 2 || !datos.hayAltitud) {
        Box(modifier.height(80.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(if (datos.puntos.size < 2) "El perfil aparecerá cuando empieces a andar" else "Esta ruta no trae altitudes",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    var dedo by remember(datos) { mutableStateOf<Double?>(null) }
    val avisa by rememberUpdatedState(onPunto)
    val rejilla = MaterialTheme.colorScheme.outlineVariant
    val relleno = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    val hecho = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    val fuerte = MaterialTheme.colorScheme.onSurface
    val rango = (datos.max - datos.min).coerceAtLeast(40.0)

    Column(modifier.semantics { contentDescription = "Perfil de elevación: de ${datos.min.roundToInt()} a ${datos.max.roundToInt()} metros" }) {
        // La cabecera cambia al tocar: dice lo que hay bajo el dedo
        Row(Modifier.fillMaxWidth().height(24.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val m = dedo
            if (m == null) {
                Text("Máx. ${Fmt.m(datos.max)}", style = cifra(17))
                Text("Mín. ${Fmt.m(datos.min)}", style = cifra(17), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val p = datos.pendienteEn(m)
                Text(Fmt.m(datos.en(m).ele), style = cifra(17))
                Text("a ${Fmt.km(m)}", style = cifra(17), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${if (p > 0) "+" else ""}${p.roundToInt()} %", style = cifra(17), color = colorPendiente(p))
            }
        }
        Canvas(
            Modifier.fillMaxWidth().height(alto).pointerInput(datos) {
                awaitEachGesture {
                    // Horizontal explora el perfil; vertical sigue deslizando la página
                    fun pon(x: Float) { dedo = (x / size.width).coerceIn(0f, 1f) * datos.total; avisa?.invoke(datos.en(dedo!!)) }
                    val d = awaitFirstDown(requireUnconsumed = false)
                    val s = awaitHorizontalTouchSlopOrCancellation(d.id) { c, _ -> c.consume() }
                    if (s != null) { pon(s.position.x); horizontalDrag(s.id) { pon(it.position.x); it.consume() } }
                    dedo = null; avisa?.invoke(null)
                }
            },
        ) {
            val w = size.width; val h = size.height; val arriba = 8.dp.toPx(); val abajo = 4.dp.toPx()
            fun x(m: Double) = (m / datos.total * w).toFloat()
            fun y(e: Double) = (h - abajo - (e - datos.min) / rango * (h - arriba - abajo)).toFloat()
            for (k in 0..3) drawLine(rejilla, Offset(0f, arriba + (h - arriba - abajo) * k / 3), Offset(w, arriba + (h - arriba - abajo) * k / 3), 1f)
            val area = Path().apply { moveTo(0f, h); datos.puntos.forEachIndexed { i, p -> lineTo(x(datos.cum[i]), y(p.ele)) }; lineTo(w, h); close() }
            drawPath(area, relleno)
            progresoM?.let { m -> clipIzquierda(x(m)) { drawPath(area, hecho) } }
            // La línea va por tramos del mismo color
            var i = 1
            while (i < datos.puntos.size) {
                val c = colorPendiente(datos.pendientes[i])
                val tramo = Path().apply { moveTo(x(datos.cum[i - 1]), y(datos.puntos[i - 1].ele)) }
                while (i < datos.puntos.size && colorPendiente(datos.pendientes[i]) == c) { tramo.lineTo(x(datos.cum[i]), y(datos.puntos[i].ele)); i++ }
                drawPath(tramo, c, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            progresoM?.let { m ->
                val c = Offset(x(m), y(datos.en(m).ele))
                drawCircle(Color.White, 7.dp.toPx(), c); drawCircle(PositionBlue, 5.dp.toPx(), c)
            }
            dedo?.let { m ->
                val c = Offset(x(m), y(datos.en(m).ele))
                drawLine(fuerte, Offset(c.x, 0f), Offset(c.x, h), 1.5.dp.toPx())
                drawCircle(Color.White, 7.dp.toPx(), c); drawCircle(fuerte, 4.5.dp.toPx(), c)
            }
        }
        if (leyenda) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            for ((p, t) in listOf(0.0 to "Suave", 8.0 to "6 %", 15.0 to "12 %", 25.0 to "20 % o más")) Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(9.dp).clip(CircleShape)) { drawRect(colorPendiente(p)) }
                Text(t, Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.clipIzquierda(x: Float, block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
    drawContext.canvas.save()
    drawContext.canvas.clipRect(0f, 0f, x, size.height)
    block()
    drawContext.canvas.restore()
}
