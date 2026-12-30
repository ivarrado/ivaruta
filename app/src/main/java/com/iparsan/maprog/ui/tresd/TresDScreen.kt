package com.iparsan.maprog.ui.tresd

import android.annotation.SuppressLint
import android.graphics.Color as AColor
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.data.TrailFull
import com.iparsan.maprog.ui.components.BotonMapa
import com.iparsan.maprog.ui.components.Connectivity
import com.iparsan.maprog.ui.components.Dato
import com.iparsan.maprog.ui.components.Vacio
import com.iparsan.maprog.ui.theme.Pinsapo
import com.iparsan.maprog.ui.theme.Retama
import com.iparsan.maprog.util.Fmt
import com.iparsan.maprog.util.Nombres
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import java.util.Locale

/** La ruta sobre el relieve con la foto aérea, y un vuelo por encima de ella de principio a fin. */
@Composable
fun TresDScreen(localId: Long?, remoteId: String?, onBack: () -> Unit) {
    val repo = MaprogApp.instance.repo
    var intento by remember { mutableIntStateOf(0) }; var vez by remember { mutableIntStateOf(0) }; var fallo by remember { mutableStateOf(false) }
    val t by produceState<TrailFull?>(null, intento) { fallo = false; value = runCatching { if (localId != null) repo.loadLocal(localId) else remoteId?.let { r -> repo.trails.byRemoteId(r)?.let { repo.loadLocal(it.id) } ?: repo.loadRemote(r) } }.getOrNull(); fallo = (value?.points?.size ?: 0) < 2 }
    val online by Connectivity.online
    Box(Modifier.fillMaxSize().background(Pinsapo)) {
        val r = t
        when {
            !online -> Column(Modifier.align(Alignment.Center)) { Surface(shape = RoundedCornerShape(20.dp), modifier = Modifier.padding(20.dp)) { Vacio("La vista 3D necesita conexión", "Descarga el relieve y la foto de la zona mientras te mueves por ella.", icono = Icons.Filled.CloudOff) } }
            fallo -> Column(Modifier.align(Alignment.Center)) { Surface(shape = RoundedCornerShape(20.dp), modifier = Modifier.padding(20.dp)) { Vacio("No se ha podido cargar la ruta", "Comprueba la conexión y vuelve a probar.", icono = Icons.Filled.CloudOff, accion = "Reintentar") { intento++ } } }
            r == null || r.points.size < 2 -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Retama)
            else -> key(vez) { Vista(Nombres.de(r.name, r.ref).titulo, r.points) { vez++ } }
        }
        BotonMapa(Icons.Filled.Close, "Cerrar", Modifier.statusBarsPadding().padding(12.dp), onClick = onBack)
    }
}

private class Puente(val json: String, val avisa: (Double, Double, Boolean) -> Unit, val listo: () -> Unit, val falla: (String) -> Unit) {
    @JavascriptInterface fun puntos() = json
    @JavascriptInterface fun avisa(m: Double, e: Double, volando: Boolean) = avisa.invoke(m, e, volando)
    @JavascriptInterface fun listo() = listo.invoke()
    @JavascriptInterface fun falla(e: String) = falla.invoke(e)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BoxScope.Vista(titulo: String, puntos: List<TrackPt>, onOtra: () -> Unit) {
    var metros by remember { mutableDoubleStateOf(0.0) }; var ele by remember { mutableDoubleStateOf(0.0) }
    var volando by remember { mutableStateOf(false) }; var listo by remember { mutableStateOf(false) }; var mal by remember { mutableStateOf<String?>(null) }; var nota by remember { mutableStateOf<String?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }; var rapido by remember { mutableStateOf(false) }
    val total = remember(puntos) { TrackMath.cumulative(puntos).last() }
    // Con 3 m de tolerancia se ve igual y el vuelo va más suelto
    val json = remember(puntos) { TrackMath.simplify(puntos, 3.0).joinToString(",", "[", "]") { String.format(Locale.US, "[%.6f,%.6f,%.0f]", it.lat, it.lon, it.ele) } }
    fun js(s: String) { web?.evaluateJavascript(s, null) }
    if (mal != null) {
        Column(Modifier.align(Alignment.Center)) { Surface(shape = RoundedCornerShape(20.dp), modifier = Modifier.padding(20.dp)) {
            if (mal == "red") Vacio("No llegan los mapas", "La foto y el relieve se descargan de internet y no han llegado. Prueba con otra conexión: datos en vez de wifi, o al revés.", icono = Icons.Filled.CloudOff, accion = "Reintentar", onAccion = onOtra)
            else Vacio("Este móvil no puede mostrar el 3D", "Actualiza «Android System WebView» en Google Play y vuelve a probar.", icono = Icons.Filled.ViewInAr, accion = "Reintentar", onAccion = onOtra)
        } }
        return
    }
    AndroidView({ ctx ->
        val carga = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx)).build()
        WebView(ctx).apply {
            setBackgroundColor(AColor.parseColor("#0F3D3A")); settings.javaScriptEnabled = true; settings.userAgentString = MaprogApp.USER_AGENT
            settings.allowFileAccess = false; settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(v: WebView, q: WebResourceRequest) = carga.shouldInterceptRequest(q.url)
                override fun shouldOverrideUrlLoading(v: WebView, q: WebResourceRequest) = true // la vista no sale de aquí
                override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { mal = "visor"; return true }
            }
            addJavascriptInterface(Puente(json, { m, e, si -> post { metros = m; ele = e; volando = si } }, { post { listo = true; evaluateJavascript("setTimeout(()=>v&&v.vuela(),1800)", null) } }, { e -> post { when (e) { "relieve" -> nota = "No llega el relieve: la ruta se ve en plano."; "foto" -> nota = "No llega la foto aérea."; else -> mal = e } } }), "Ivaruta")
            loadUrl("https://appassets.androidplatform.net/assets/tresd/index.html"); web = this
        }
    }, Modifier.fillMaxSize(), onRelease = { it.removeJavascriptInterface("Ivaruta"); it.destroy() })
    if (!listo) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Retama)
    Column(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BotonMapa(Icons.Filled.ZoomOutMap, "Ver la ruta entera") { js("v&&v.entera()") }
        BotonMapa(Icons.Filled.ViewInAr, "Ver desde arriba o en 3D") { js("v&&v.arriba()") }
        BotonMapa(Icons.Filled.Speed, "Más rápido", activo = rapido) { rapido = !rapido; js("v&&v.ritmo(${if (rapido) 2.5 else 1})") }
    }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp).navigationBarsPadding().clip(RoundedCornerShape(20.dp)).background(Pinsapo.copy(alpha = 0.92f)).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)) {
        Text(titulo, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledIconButton({ js("v&&v.alterna()") }, Modifier.size(52.dp), enabled = listo) { Icon(if (volando) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (volando) "Parar el vuelo" else "Volar por la ruta", Modifier.size(30.dp)) }
            Dato("Recorrido", Fmt.km(metros), Modifier.padding(start = 16.dp).weight(1f), 24, Color.White); Dato("Altitud", if (ele > 0) Fmt.m(ele) else "–", Modifier.weight(1f), 24, Color.White)
        }
        Slider((metros / total).toFloat().coerceIn(0f, 1f), { js("v&&v.ve($it)") }, colors = SliderDefaults.colors(thumbColor = Retama, activeTrackColor = Retama, inactiveTrackColor = Color.White.copy(alpha = 0.25f)))
        nota?.let { Text(it, Modifier.padding(bottom = 4.dp), color = Retama, style = MaterialTheme.typography.bodySmall) }
        Text("Foto PNOA: CC BY 4.0 scne.es. Relieve: Terrain Tiles y Mapterhorn", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
    }
}
