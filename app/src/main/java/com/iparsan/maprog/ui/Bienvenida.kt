package com.iparsan.maprog.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.iparsan.maprog.ui.components.BotonPrincipal
import com.iparsan.maprog.R
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.ui.components.FondoMarca
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.Pinsapo
import com.iparsan.maprog.ui.theme.Retama
import kotlinx.coroutines.launch

private data class Hoja(val titulo: String, val texto: String)

private val hojas = listOf(
    Hoja("Encuentra tu próxima ruta", "Más de 3.400 senderos homologados, los Caminos de Santiago etapa a etapa y las rutas que comparte la gente. Busca los que tienes cerca."),
    Hoja("No te pierdas", "Descarga el mapa y sigue la ruta sin cobertura. Si te sales del camino, el móvil vibra y te dice hacia dónde volver."),
    Hoja("Guarda lo que andas", "Para dibujar tu recorrido, Ivaruta usa tu ubicación mientras grabas, también con la pantalla apagada. Se queda en tu móvil si no la publicas."),
)

/** Primera vez que se abre la app: qué hace y, al final, para qué quiere la ubicación antes de pedirla. */
@Composable
fun Bienvenida(onFin: () -> Unit) {
    val pag = rememberPagerState { hojas.size }
    val scope = rememberCoroutineScope()
    fun fin() { Ajustes.cambia { it.copy(bienvenidaVista = true) }; onFin() }
    val pide = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { fin() }
    FondoMarca(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logotipo_claro), "Ivaruta", Modifier.height(32.dp)); Spacer(Modifier.weight(1f))
                TextButton(::fin) { Text("Saltar", color = Color.White) }
            }
            HorizontalPager(pag, Modifier.weight(1f)) { i ->
                Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.Bottom) {
                    Dibujo(i, pag.currentPage == i, Modifier.weight(1f).fillMaxWidth())
                    Text(hojas[i].titulo, style = MaterialTheme.typography.displayMedium, color = Color.White)
                    Text(hojas[i].texto, Modifier.padding(top = 12.dp, bottom = 26.dp).heightIn(min = 104.dp), style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.88f))
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                hojas.indices.forEach { i -> Box(Modifier.padding(end = 7.dp).size(if (i == pag.currentPage) 22.dp else 8.dp, 8.dp).clip(CircleShape).background(if (i == pag.currentPage) Retama else Color.White.copy(alpha = 0.35f))) }
                Spacer(Modifier.weight(1f))
                val ultima = pag.currentPage == hojas.size - 1
                BotonPrincipal(
                    { if (!ultima) scope.launch { pag.animateScrollToPage(pag.currentPage + 1) } else pide.launch(buildList { add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION); if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }.toTypedArray()) },
                    Modifier.height(54.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Granada, contentColor = Color.White),
                ) { Text(if (ultima) "Dar permiso y empezar" else "Siguiente", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

/** Tres escenas con la misma línea: una ruta que se dibuja sola al llegar a cada página. */
@Composable
private fun Dibujo(i: Int, visible: Boolean, modifier: Modifier) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(visible) { if (visible) t.animateTo(1f, tween(1500)) }
    Canvas(modifier.padding(vertical = 26.dp)) {
        val w = size.width; val h = size.height
        fun o(x: Float, y: Float) = Offset(x * w, y * h)
        fun curva(vararg p: Pair<Float, Float>) = Path().apply {
            moveTo(p[0].first * w, p[0].second * h)
            for (k in 1 until p.size - 1) { val c = o(p[k].first, p[k].second); val f = if (k == p.size - 2) o(p[k + 1].first, p[k + 1].second) else o((p[k].first + p[k + 1].first) / 2, (p[k].second + p[k + 1].second) / 2); quadraticTo(c.x, c.y, f.x, f.y) }
        }
        fun parte(p: Path, hasta: Float): Pair<Path, Offset> { val m = PathMeasure().apply { setPath(p, false) }; val out = Path(); m.getSegment(0f, m.length * hasta, out, true); return out to m.getPosition(m.length * hasta) }
        val g = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun pin(c: Offset, r: Float, color: Color) {
            val p = Path().apply { moveTo(c.x, c.y); lineTo(c.x - r * 0.86f, c.y - r * 1.35f); arcTo(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r * 2.86f, c.x + r, c.y - r * 0.86f), 150f, 240f, false); close() }
            drawPath(p, color); drawCircle(Retama, r * 0.4f, Offset(c.x, c.y - r * 1.86f))
        }
        when (i) {
            0 -> { // varias rutas alrededor de ti
                val rutas = listOf(curva(0.08f to 0.9f, 0.2f to 0.55f, 0.02f to 0.4f, 0.3f to 0.22f), curva(0.5f to 0.98f, 0.38f to 0.7f, 0.72f to 0.62f, 0.55f to 0.3f), curva(0.95f to 0.82f, 0.72f to 0.75f, 1.02f to 0.45f, 0.8f to 0.14f))
                rutas.forEachIndexed { k, r -> val (p, f) = parte(r, t.value); drawPath(p, if (k == 1) Granada else Color.White.copy(alpha = 0.32f), style = g); if (t.value > 0.98f) pin(f, (if (k == 1) 30 else 21).dp.toPx(), if (k == 1) Granada else Color.White.copy(alpha = 0.9f)) }
            }
            1 -> { // la ruta y el desvío
                val r = curva(0.05f to 0.85f, 0.25f to 0.35f, 0.5f to 0.75f, 0.68f to 0.35f, 0.96f to 0.16f)
                drawPath(r, Color.White.copy(alpha = 0.32f), style = g)
                val (p, _) = parte(r, t.value * 0.46f); drawPath(p, Granada, style = g)
                val m = PathMeasure().apply { setPath(r, false) }.let { it.getPosition(it.length * 0.46f) }
                val yo = Offset(m.x + 0.10f * w, m.y + 0.20f * h)
                if (t.value > 0.7f) {
                    val a = ((t.value - 0.7f) / 0.3f)
                    drawLine(Retama, m, Offset(m.x + (yo.x - m.x) * a, m.y + (yo.y - m.y) * a), 4.dp.toPx(), StrokeCap.Round, androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(14f, 16f)))
                    for (k in 1..2) drawCircle(Retama.copy(alpha = 0.55f / k * a), (18 + 13 * k).dp.toPx(), yo, style = Stroke(2.5.dp.toPx()))
                    drawCircle(Color.White, 14.dp.toPx() * a, yo); drawCircle(Color(0xFF1A73E8), 10.dp.toPx() * a, yo)
                }
            }
            else -> { // el perfil de lo andado
                val r = curva(0f to 0.86f, 0.14f to 0.8f, 0.26f to 0.45f, 0.38f to 0.6f, 0.56f to 0.08f, 0.72f to 0.5f, 0.84f to 0.4f, 1f to 0.72f)
                val (p, f) = parte(r, t.value)
                val area = Path().apply { addPath(p); lineTo(f.x, h); lineTo(0f, h); close() }
                drawPath(area, Color.White.copy(alpha = 0.12f)); drawPath(p, Granada, style = g)
                drawCircle(Color.White, 13.dp.toPx(), f); drawCircle(Pinsapo, 8.dp.toPx(), f)
            }
        }
    }
}
