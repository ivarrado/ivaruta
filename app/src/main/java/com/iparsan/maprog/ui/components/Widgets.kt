package com.iparsan.maprog.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.iparsan.maprog.R
import com.iparsan.maprog.ui.theme.Barlow
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.Pinsapo
import com.iparsan.maprog.ui.theme.PinsapoMedio
import com.iparsan.maprog.ui.theme.Retama
import com.iparsan.maprog.ui.theme.cifra
import com.iparsan.maprog.util.Activity
import com.iparsan.maprog.util.Difficulty
import com.iparsan.maprog.util.Fmt
import com.iparsan.maprog.util.Nombres
import com.iparsan.maprog.util.Trazo

/** Tablilla de sendero: rectángulo acabado en punta, como las flechas de madera de los cruces. */
val Tablilla = GenericShape { size, _ ->
    val p = size.height * 0.42f
    moveTo(0f, 0f); lineTo(size.width - p, 0f); lineTo(size.width, size.height / 2); lineTo(size.width - p, size.height); lineTo(0f, size.height); close()
}

/** Matrícula de un sendero homologado (GR 7, PR-A 84…) en su tablilla, del color de sus marcas. Lo que no es GR, PR ni SL es un Camino de Santiago. */
@Composable
fun Matricula(ref: String, modifier: Modifier = Modifier) {
    val tipo = TipoRuta.de(ref) ?: TipoRuta.CS
    Text(
        ref, modifier.clip(Tablilla).background(tipo.color).padding(start = 8.dp, end = 16.dp, top = 3.dp, bottom = 3.dp),
        color = tipo.encima, fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

private val coloresDificultad = listOf(Color(0xFF2E8B57), Color(0xFF2272C3), Color(0xFFC77700), Color(0xFFC62828), Color(0xFF3B3B3B))
fun colorDificultad(nivel: Int) = coloresDificultad.getOrElse(nivel - 1) { coloresDificultad[1] }

/** Dificultad: cinco escalones y su nombre. Se entiende también sin distinguir los colores. */
@Composable
fun Dificultad(nivel: Int, modifier: Modifier = Modifier, conTexto: Boolean = true, claro: Boolean = false) {
    val c = if (claro) Color.White else colorDificultad(nivel).let { if (MaterialTheme.colorScheme.surface.red < 0.5f) it.copy(alpha = 1f).aclara() else it }
    Row(modifier.semantics { contentDescription = "Dificultad: ${Difficulty.label(nivel)}" }, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(20.dp, 13.dp)) {
            val a = size.width / 5
            for (i in 0 until 5) {
                val h = size.height * (0.3f + 0.7f * i / 4)
                drawRoundRect(if (i < nivel) c else c.copy(alpha = 0.22f), Offset(i * a + a * 0.12f, size.height - h),
                    androidx.compose.ui.geometry.Size(a * 0.76f, h), androidx.compose.ui.geometry.CornerRadius(1.5f))
            }
        }
        if (conTexto) Text(Difficulty.label(nivel), Modifier.padding(start = 6.dp), color = c, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

private fun Color.aclara() = Color(red + (1 - red) * 0.45f, green + (1 - green) * 0.45f, blue + (1 - blue) * 0.45f)

/** Un dato con su etiqueta: la cifra grande y estrecha, la etiqueta debajo. */
@Composable
fun Dato(etiqueta: String, valor: String, modifier: Modifier = Modifier, tam: Int = 26, color: Color = Color.Unspecified, centrado: Boolean = false) {
    // «12,4 km» → la unidad más pequeña, para que mande la cifra
    val corte = valor.lastIndexOf(' ')
    val conUnidad = corte > 0 && valor.substring(corte + 1).let { it == "m" || it == "km" || it == "km/h" || it == "/km" } && valor.count { it == ' ' } == 1
    Column(modifier, horizontalAlignment = if (centrado) Alignment.CenterHorizontally else Alignment.Start) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(if (conUnidad) valor.substring(0, corte) else valor, style = cifra(tam), color = color, maxLines = 1, softWrap = false)
            if (conUnidad) Text(valor.substring(corte + 1), Modifier.padding(start = 3.dp, bottom = (tam * 0.07f).dp), style = cifra((tam * 0.6f).toInt()), color = color, maxLines = 1)
        }
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false,
            color = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else color.copy(alpha = 0.78f))
    }
}

/** Fondo de la marca: verde pinsapo con curvas de nivel. */
@Composable
fun FondoMarca(modifier: Modifier = Modifier, color: Color = Pinsapo, intensidad: Float = 0.10f, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.background(color)) {
        Image(painterResource(R.drawable.curvas), null, Modifier.matchParentSize().alpha(intensidad), contentScale = ContentScale.Crop)
        content()
    }
}

/** La silueta de la ruta. Cada ruta sin foto se reconoce por su propio dibujo. */
@Composable
fun Silueta(trazo: String, modifier: Modifier = Modifier, color: Color = Retama, grosor: Dp = 2.5.dp) {
    val pts = remember(trazo) { Trazo.lee(trazo) }
    Canvas(modifier) {
        if (pts.size < 2) return@Canvas
        val m = grosor.toPx() * 2; val lado = minOf(size.width, size.height) - 2 * m
        val ox = (size.width - lado) / 2; val oy = (size.height - lado) / 2
        fun o(p: Pair<Float, Float>) = Offset(ox + p.first / 100 * lado, oy + p.second / 100 * lado)
        val path = Path().apply { pts.forEachIndexed { i, p -> o(p).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
        drawPath(path, color, style = Stroke(grosor.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Color.White, grosor.toPx() * 1.5f, o(pts.first()))
    }
}

@Composable
fun Avatar(name: String?, size: Int = 36) {
    // Un tono fijo para cada persona, dentro de la paleta
    val tonos = listOf(Granada, Color(0xFF1C5A55), Color(0xFF7A5700), Color(0xFF2B5C9E), Color(0xFF6B3FA0), Color(0xFF9A4A1F))
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(tonos[(name?.hashCode() ?: 0).mod(tonos.size)]).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) { Text((name?.firstOrNull() ?: '?').uppercase(), color = Color.White, fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = (size / 2.1).sp) }
}

/** Datos de una ruta para las tarjetas de los listados. */
data class FichaRuta(
    val nombre: String,
    val actividad: String,
    val distanciaM: Double,
    val subidaM: Double,
    val dificultad: Int,
    val tiempoS: Long = 0,
    val ref: String? = null,
    /** Pueblo, autor o fecha: lo que va bajo el nombre */
    val detalle: String? = null,
    val foto: String? = null,
    val trazo: String = "",
    val aplausos: Int = 0,
    /** Metros desde donde estás hasta la salida */
    val aMetros: Double? = null,
    val circular: Boolean = false,
    /** Oficial (GR, PR, SL o Camino) o de la comunidad. Las del propio móvil no lo llevan */
    val tipo: TipoRuta? = null,
)

/** Tarjeta de ruta del listado: con la foto a lo ancho si la hay; si no, compacta con su silueta. */
@Composable
fun TarjetaRuta(f: FichaRuta, modifier: Modifier = Modifier, compacta: Boolean = false, margen: Dp = 16.dp, onClick: () -> Unit) {
    val n = remember(f.nombre, f.ref) { Nombres.de(f.nombre, f.ref) }
    val act = Activity.of(f.actividad)
    if (f.foto != null && !compacta) {
        Surface(onClick = onClick, modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column {
                Box(Modifier.fillMaxWidth().aspectRatio(1.9f).background(PinsapoMedio)) {
                    AsyncImage(f.foto, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    n.matricula?.let { Matricula(it, Modifier.align(Alignment.TopStart).padding(top = 14.dp, end = 16.dp)) }
                    f.aMetros?.let {
                        Text("A ${Fmt.km(it)}", Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.62f)).padding(horizontal = 8.dp, vertical = 3.dp),
                            color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)) {
                    Text(n.titulo, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val sub = listOfNotNull(n.etapa, f.detalle).joinToString(". ")
                    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    LineaDatos(f)
                }
            }
        }
    } else {
        Surface(onClick = onClick, modifier = modifier.fillMaxWidth().padding(horizontal = margen, vertical = 5.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                FondoMarca(Modifier.size(84.dp).clip(RoundedCornerShape(10.dp)), intensidad = 0.14f) {
                    when {
                        f.foto != null -> AsyncImage(f.foto, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        f.trazo.length > 8 -> Silueta(f.trazo, Modifier.fillMaxSize().padding(9.dp))
                        else -> Icon(act.icono(), null, Modifier.size(34.dp).align(Alignment.Center), tint = Retama)
                    }
                }
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(n.titulo, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val sub = listOfNotNull(n.matricula, f.detalle).joinToString(", ")
                    if (sub.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                        f.tipo?.let { PuntoTipo(it, Modifier.padding(end = 6.dp).size(9.dp)) }
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(6.dp))
                    LineaDatos(f, conDificultad = false)
                }
            }
        }
    }
}

/** Distancia, subida, tiempo y dificultad en una línea. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun LineaDatos(f: FichaRuta, conDificultad: Boolean = true) {
    // En las tarjetas estrechas, el dato que no cabe entero no sale (antes se cortaba por la mitad)
    if (!conDificultad) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), maxLines = 1) {
        MiniDato(Icons.Filled.Straighten, Fmt.km(f.distanciaM), "Distancia")
        MiniDato(Icons.Filled.NorthEast, Fmt.m(f.subidaM), "Subida")
        if (f.tiempoS > 0) MiniDato(Icons.Filled.Schedule, Fmt.tiempoCorto(f.tiempoS), "Tiempo")
        if (f.aplausos > 0) MiniDato(Icons.Filled.Favorite, f.aplausos.toString(), "Aplausos")
    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MiniDato(Icons.Filled.Straighten, Fmt.km(f.distanciaM), "Distancia")
        MiniDato(Icons.Filled.NorthEast, Fmt.m(f.subidaM), "Subida")
        if (f.tiempoS > 0) MiniDato(Icons.Filled.Schedule, Fmt.tiempoCorto(f.tiempoS), "Tiempo")
        Spacer(Modifier.weight(1f))
        if (f.aplausos > 0) MiniDato(Icons.Filled.Favorite, f.aplausos.toString(), "Aplausos")
        Dificultad(f.dificultad)
    }
}

@Composable
private fun MiniDato(icono: ImageVector, valor: String, que: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icono, que, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, Modifier.padding(start = 4.dp), style = cifra(18), maxLines = 1, softWrap = false)
    }
}

/** Hueco con la forma de lo que se está cargando. */
@Composable
fun Esqueleto(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "carga")
    val a by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "alfa")
    Box(modifier.alpha(a).background(MaterialTheme.colorScheme.surfaceContainerHigh))
}

@Composable
fun EsqueletoTarjeta() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Esqueleto(Modifier.fillMaxWidth().aspectRatio(1.9f).clip(RoundedCornerShape(20.dp)))
        Esqueleto(Modifier.padding(top = 14.dp).width(220.dp).height(20.dp).clip(RoundedCornerShape(6.dp)))
        Esqueleto(Modifier.padding(top = 10.dp, bottom = 8.dp).width(150.dp).height(14.dp).clip(RoundedCornerShape(6.dp)))
    }
}

/** Pantalla o lista sin nada: qué pasa y qué se puede hacer. */
@Composable
fun Vacio(titulo: String, texto: String, modifier: Modifier = Modifier, icono: ImageVector? = null, accion: String? = null, onAccion: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (icono != null) {
            FondoMarca(Modifier.size(84.dp).clip(RoundedCornerShape(24.dp)), intensidad = 0.16f) { Icon(icono, null, Modifier.size(38.dp).align(Alignment.Center), tint = Retama) }
            Spacer(Modifier.height(18.dp))
        }
        Text(titulo, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(texto, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (accion != null) BotonPrincipal(onClick = onAccion, Modifier.padding(top = 18.dp)) { Text(accion) }
    }
}

/** Título de una sección dentro de una pantalla. */
@Composable
fun Seccion(titulo: String, modifier: Modifier = Modifier, extra: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(titulo, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        extra()
    }
}

/** Degradado oscuro para que se lea el texto sobre una foto. */
val VeloFoto = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.42f), 0.28f to Color.Transparent, 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))

/** El botón importante de cada pantalla: granada con letra blanca, de día y de noche. */
@Composable
fun BotonPrincipal(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(16.dp),
    colors: androidx.compose.material3.ButtonColors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Granada, contentColor = Color.White),
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.material3.ButtonDefaults.ContentPadding,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) = androidx.compose.material3.Button(onClick, modifier, enabled, shape, colors, contentPadding = contentPadding, content = content)
