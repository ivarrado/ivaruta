package com.iparsan.maprog.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.iparsan.maprog.util.Terreno
import kotlinx.coroutines.runBlocking
import org.osmdroid.tileprovider.MapTileProviderArray
import org.osmdroid.tileprovider.MapTileProviderBase
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.modules.MapTileModuleProviderBase
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.TilesOverlay
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cosh
import kotlin.math.hypot

/** Nombres, carreteras y caminos del IGN sobre fondo transparente: es lo que le falta a la foto aérea para orientarse. */
object IgnNombres : OnlineTileSourceBase("IGN-NOMBRES", 4, 19, 256, ".png", arrayOf("https://www.ign.es/wmts/ign-base"), "CC BY 4.0 scne.es") {
    override fun getTileURLString(index: Long): String =
        baseUrl + "?service=WMTS&request=GetTile&version=1.0.0&layer=IGNBaseOrto&style=default&tilematrixset=GoogleMapsCompatible&format=image/png" +
            "&TileMatrix=${MapTileIndex.getZoom(index)}&TileCol=${MapTileIndex.getX(index)}&TileRow=${MapTileIndex.getY(index)}"
}

/** Lo que se puede poner encima de cualquier mapa. */
enum class Encima(val label: String, val detalle: String, internal val fuente: ITileSource?, val credito: String?) {
    SENDEROS("Senderos señalizados", "GR, PR y SL pintados en el mapa", marcados("hiking"), "waymarkedtrails.org (CC BY-SA)"),
    BTT("Rutas de BTT", "Recorridos de bici de montaña", marcados("mtb"), "waymarkedtrails.org (CC BY-SA)"),
    BICI("Rutas en bici", "Vías verdes y rutas ciclistas", marcados("cycling"), "waymarkedtrails.org (CC BY-SA)"),
    PENDIENTES("Pendientes", "Laderas de más de 25°, por peligro de caídas y aludes", null, null),
}

private fun marcados(tipo: String) = XYTileSource("Marcados-$tipo", 5, 17, 256, ".png", arrayOf("https://tile.waymarkedtrails.org/$tipo/"), "© waymarkedtrails.org (CC BY-SA)")

/** Pinta de amarillo a morado las laderas según su inclinación. Se calcula en el móvil a partir del relieve. */
private class Pendientes : MapTileModuleProviderBase(2, 60) {
    override fun getName() = "Pendientes"
    override fun getThreadGroupName() = "pendientes"
    override fun getUsesDataConnection() = true
    override fun getMinimumZoomLevel() = 11
    override fun getMaximumZoomLevel() = 19
    override fun setTileSource(s: ITileSource?) {}
    override fun getTileLoader() = object : TileLoader() {
        override fun loadTile(i: Long): Drawable? = runBlocking { tesela(MapTileIndex.getZoom(i), MapTileIndex.getX(i), MapTileIndex.getY(i)) }?.let { BitmapDrawable(null, it) }
    }

    companion object {
        private const val ZR = 13 // unos 15 m por píxel en España: más detalle no lo tienen los datos

        suspend fun tesela(z: Int, x: Int, y: Int): Bitmap? {
            val zr = minOf(z, ZR); val d = z - zr
            val r = Terreno.carga(zr, x shr d, y shr d) ?: return null
            // Metros por píxel del relieve a esa latitud
            val lat = atan(Math.sinh(PI * (1 - 2 * (y + 0.5) / (1 shl z)))); val m = 40_075_016.7 * Math.cos(lat) / (256.0 * (1 shl zr))
            val n = 128; val px = IntArray(n * n); val lado = 256.0 / (1 shl d); val ox = (x and ((1 shl d) - 1)) * lado; val oy = (y and ((1 shl d) - 1)) * lado
            fun h(i: Int, j: Int) = r[j.coerceIn(0, 255) * 256 + i.coerceIn(0, 255)] / 4.0
            fun g(i: Int, j: Int): Double {
                val a = i.coerceIn(1, 254); val b = j.coerceIn(1, 254)
                return Math.toDegrees(atan(hypot((h(a + 1, b) - h(a - 1, b)) / (2 * m), (h(a, b + 1) - h(a, b - 1)) / (2 * m))))
            }
            for (j in 0 until n) for (i in 0 until n) {
                val fx = ox + (i + 0.5) * lado / n - 0.5; val fy = oy + (j + 0.5) * lado / n - 0.5
                val ix = Math.floor(fx).toInt(); val iy = Math.floor(fy).toInt(); val u = fx - ix; val v = fy - iy
                val s = if (d == 0) g(Math.round(fx).toInt(), Math.round(fy).toInt()) else (g(ix, iy) * (1 - u) + g(ix + 1, iy) * u) * (1 - v) + (g(ix, iy + 1) * (1 - u) + g(ix + 1, iy + 1) * u) * v
                px[j * n + i] = color(s)
            }
            return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        }

        fun color(grados: Double): Int = when {
            grados < 25 -> 0
            grados < 30 -> 0x80FFD400.toInt()
            grados < 35 -> 0x8CFF8A00.toInt()
            grados < 40 -> 0x99E0231C.toInt()
            else -> 0x997B1FA2.toInt()
        }
    }
}

/** Colores de la capa de pendientes, para la leyenda. */
val LEYENDA_PENDIENTES = listOf("25°" to Color(0xFFFFD400), "30°" to Color(0xFFFF8A00), "35°" to Color(0xFFE0231C), "40° o más" to Color(0xFF7B1FA2))

/** Las capas de encima que tiene puestas un mapa. Se crean y se sueltan según lo que se elija. */
internal class CapasEncima {
    private val puestas = LinkedHashMap<String, Pair<TilesOverlay, MapTileProviderBase>>()

    fun pon(m: MapView, base: MapLayer, extras: Set<Encima>) {
        val quiero = LinkedHashMap<String, () -> MapTileProviderBase>()
        // El orden importa: las pendientes debajo y los nombres encima de todo
        if (Encima.PENDIENTES in extras) quiero["PENDIENTES"] = { MapTileProviderArray(XYTileSource("Pendientes", 11, 19, 256, ".png", arrayOf("")), SimpleRegisterReceiver(m.context), arrayOf(Pendientes())) }
        for (e in extras) if (e.fuente != null) quiero[e.name] = { MapTileProviderBasic(m.context, e.fuente) }
        if (base == MapLayer.IGN_ORTO) quiero["NOMBRES"] = { MapTileProviderBasic(m.context, IgnNombres) }
        if (quiero.keys.toList() == puestas.keys.toList()) return
        quita(m)
        quiero.entries.forEachIndexed { i, (k, crea) ->
            val p = crea(); p.setTileRequestCompleteHandler(m.tileRequestCompleteHandler)
            val o = TilesOverlay(p, m.context).apply { loadingBackgroundColor = android.graphics.Color.TRANSPARENT; loadingLineColor = android.graphics.Color.TRANSPARENT }
            m.overlays.add(i, o); puestas[k] = o to p
        }
    }

    /** Cuántas hay: las líneas de las rutas van por encima de ellas. */
    val cuantas get() = puestas.size

    fun quita(m: MapView) { puestas.values.forEach { (o, p) -> m.overlays.remove(o); runCatching { o.onDetach(m) }; runCatching { p.detach() } }; puestas.clear() }
}

/** Elegir el mapa de fondo y lo que va encima. Vale para todas las pantallas y se recuerda. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HojaCapas(onCerrar: () -> Unit) {
    val ctx = LocalContext.current
    ModalBottomSheet(onDismissRequest = onCerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding()) {
            Text("Mapa", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(14.dp))
            MapLayer.available(ctx).chunked(3).forEach { fila ->
                Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    fila.forEach { l -> Muestra(l, l == MapPrefs.layer, Modifier.weight(1f)) { MapPrefs.set(l) } }
                    repeat(3 - fila.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Text("Encima del mapa", Modifier.padding(top = 6.dp, bottom = 4.dp), style = MaterialTheme.typography.titleLarge)
            if (MapPrefs.layer.isGoogle) Text("Con los mapas de Google no se pueden añadir capas.", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Encima.entries.forEach { e ->
                val si = e in MapPrefs.encima
                Row(Modifier.fillMaxWidth().toggleable(si, role = Role.Switch) { MapPrefs.alterna(e) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.label, style = MaterialTheme.typography.titleMedium)
                        Text(e.detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (e == Encima.PENDIENTES && si) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            LEYENDA_PENDIENTES.forEach { (t, c) -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(c)); Text(t, Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelMedium) } }
                        }
                    }
                    Switch(si, null, Modifier.padding(start = 12.dp))
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun Muestra(l: MapLayer, si: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier) {
        Surface(onClick, Modifier.fillMaxWidth().aspectRatio(1.15f), shape = RoundedCornerShape(16.dp), border = if (si) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), color = MaterialTheme.colorScheme.secondaryContainer) {
            Box(Modifier.fillMaxSize()) {
                // Un trozo del propio mapa (Bubión, en la Alpujarra), que se queda guardado
                val f = l.source as? OnlineTileSourceBase
                if (f != null) {
                    AsyncImage(f.getTileURLString(MUESTRA), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    if (l == MapLayer.IGN_ORTO) AsyncImage(IgnNombres.getTileURLString(MUESTRA), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else MuestraDibujada(l)
            }
        }
        Text(l.label, Modifier.padding(top = 5.dp), style = MaterialTheme.typography.titleSmall, color = if (si) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(l.detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/** Los mapas de Google no se pueden guardar como imagen: su muestra es un dibujo parecido a cada estilo. */
@Composable
private fun MuestraDibujada(l: MapLayer) = Canvas(Modifier.fillMaxSize()) {
    val w = size.width; val h = size.height
    fun camino(vararg p: Float) = Path().apply { moveTo(p[0] * w, p[1] * h); for (i in 2 until p.size step 4) quadraticTo(p[i] * w, p[i + 1] * h, p[i + 2] * w, p[i + 3] * h) }
    fun mancha(vararg p: Float) = Path().apply { moveTo(p[0] * w, p[1] * h); for (i in 2 until p.size step 2) lineTo(p[i] * w, p[i + 1] * h); close() }
    fun via(p: Path, color: Color, ancho: Float, borde: Color? = null) {
        if (borde != null) drawPath(p, borde, style = Stroke((ancho + 1.5f).dp.toPx(), cap = StrokeCap.Round))
        drawPath(p, color, style = Stroke(ancho.dp.toPx(), cap = StrokeCap.Round))
    }
    val calles = listOf(camino(-0.05f, 0.3f, 0.4f, 0.34f, 1.05f, 0.16f), camino(0.28f, -0.05f, 0.36f, 0.5f, 0.2f, 1.05f), camino(0.72f, -0.05f, 0.66f, 0.5f, 0.86f, 1.05f), camino(-0.05f, 0.78f, 0.4f, 0.7f, 1.05f, 0.84f))
    val principal = camino(-0.05f, 0.62f, 0.45f, 0.62f, 1.05f, 0.36f)
    when (l) {
        MapLayer.GOOGLE_SAT -> {
            drawRect(Color(0xFF4A5A3C))
            drawPath(mancha(0f, 0f, 0.42f, 0f, 0.34f, 0.32f, 0f, 0.4f), Color(0xFF6E6847)); drawPath(mancha(0.5f, 0f, 1f, 0f, 1f, 0.3f, 0.6f, 0.38f), Color(0xFF33472F))
            drawPath(mancha(0f, 0.66f, 0.3f, 0.62f, 0.36f, 1f, 0f, 1f), Color(0xFF3B4D33)); drawPath(mancha(0.5f, 0.68f, 1f, 0.5f, 1f, 1f, 0.56f, 1f), Color(0xFF7A7150))
            calles.forEach { via(it, Color(0xB3D8D2BD), 1.2f) }; via(principal, Color(0xFFF2DFA0), 2.2f)
        }
        MapLayer.GOOGLE_TERRAIN -> {
            drawRect(Color(0xFFE4EDDC))
            for (i in 0..5) {
                val r = 0.62f - i * 0.1f
                drawOval(Color(0xFF6F8F63).copy(alpha = 0.12f + i * 0.02f), Offset((0.58f - r * 0.8f) * w, (0.46f - r * 0.75f) * h), Size(r * 1.6f * w, r * 1.5f * h))
                drawOval(Color(0xFF7E9A70), Offset((0.58f - r * 0.8f) * w, (0.46f - r * 0.75f) * h), Size(r * 1.6f * w, r * 1.5f * h), style = Stroke(0.8.dp.toPx()))
            }
            via(camino(-0.05f, 0.9f, 0.3f, 0.6f, 0.2f, -0.05f), Color(0xFF9CCBEA), 2.5f); via(camino(-0.05f, 0.7f, 0.5f, 1.05f, 1.05f, 0.8f), Color.White, 2.5f, Color(0xFFB9C4B2))
        }
        else -> {
            drawRect(Color(0xFFEDEFEA))
            drawPath(mancha(0.4f, 0.36f, 0.66f, 0.3f, 0.7f, 0.5f, 0.38f, 0.58f), Color(0xFFC5E5C1)); drawPath(mancha(0f, 0.8f, 0.26f, 0.78f, 0.22f, 1f, 0f, 1f), Color(0xFFC5E5C1))
            via(camino(0.9f, -0.05f, 0.8f, 0.5f, 1.05f, 0.7f), Color(0xFF9FD0F0), 6f)
            calles.forEach { via(it, Color.White, 3f, Color(0xFFCDD2CC)) }; via(principal, Color(0xFFFFD978), 4f, Color(0xFFE0A93B))
        }
    }
}

private val MUESTRA = MapTileIndex.getTileIndex(14, 8039, 6356)
