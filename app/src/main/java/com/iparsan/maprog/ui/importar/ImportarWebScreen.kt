package com.iparsan.maprog.ui.importar

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebResourceResponse
import android.webkit.WebResourceRequest
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.iparsan.maprog.ui.components.BotonPrincipal
import com.iparsan.maprog.BuildConfig
import com.iparsan.maprog.MaprogApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** Utilidades para reconocer el enlace de una ruta en un texto compartido o pegado. */
object EnlacesRuta {
    private val urlRegex = Regex("""(https?://)?([\w-]+\.)+[a-z]{2,}(/[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)

    private fun withScheme(url: String) = if (url.startsWith("http", ignoreCase = true)) url else "https://$url"

    fun esEnlace(url: String): Boolean = runCatching {
        val u = Uri.parse(withScheme(url.trim()))
        (u.scheme == "http" || u.scheme == "https") && !u.host.isNullOrBlank() && u.host!!.contains('.')
    }.getOrDefault(false)

    /** Saca el primer enlace de un texto compartido (p. ej. «Mira esta ruta: https://…»). */
    fun extract(text: String?): String? =
        text?.let { t -> urlRegex.findAll(t).map { withScheme(it.value.trimEnd('.', ',', ')', ';')) }.firstOrNull { esEnlace(it) } }

    /** Clave para recordar una ruta ya importada: web + número de la ruta (o el enlace sin parámetros). */
    fun trailId(url: String): String? {
        val u = runCatching { Uri.parse(withScheme(url)) }.getOrNull() ?: return null
        val host = u.host?.lowercase()?.removePrefix("www.") ?: return null
        u.getQueryParameter("id")?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.let { return "$host#$it" }
        val path = u.path ?: return null
        Regex("""/t/(\d+)""").find(path)?.let { return "$host#${it.groupValues[1]}" }
        Regex("""-(\d{4,})/?$""").find(path)?.let { return "$host#${it.groupValues[1]}" }
        return null
    }

    fun startUrl(url: String): String = withScheme(url.trim())
}

/**
 * Rutas ya importadas desde una web (web y número de la ruta → ruta en el móvil).
 * Algunas webs no vuelven a entregar el archivo de una ruta que se acaba de descargar,
 * así que si ya la tienes, Ivaruta la abre directamente sin descargarla otra vez.
 */
object HistorialImportadas {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("rutas_importadas", Context.MODE_PRIVATE)
    fun localId(ctx: Context, rutaId: String?): Long? =
        rutaId?.let { prefs(ctx).getLong(it, -1L).takeIf { v -> v > 0 } }
    fun save(ctx: Context, rutaId: String?, localId: Long) {
        if (rutaId != null) prefs(ctx).edit().putLong(rutaId, localId).apply()
    }
    fun forget(ctx: Context, rutaId: String?) {
        if (rutaId != null) prefs(ctx).edit().remove(rutaId).apply()
    }
}

/**
 * Importar una ruta desde la web donde está publicada:
 * se abre la página oficial de la ruta, el usuario inicia sesión con su cuenta y pulsa el botón
 * «Descargar → GPX» de esa web. Ivaruta solo recoge ese archivo descargado y lo importa.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportarWebScreen(initialUrl: String?, onBack: () -> Unit, onImported: (Long) -> Unit) {
    var url by rememberSaveable { mutableStateOf(initialUrl?.takeIf { EnlacesRuta.esEnlace(it) }) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Importar desde una web") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
            )
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            val current = url
            val ctx = LocalContext.current
            // null = comprobando; true = ya la tienes; false = hay que descargarla
            var yaLaTienes by remember(current) { mutableStateOf<Boolean?>(null) }
            LaunchedEffect(current) {
                if (current == null) return@LaunchedEffect
                val wid = EnlacesRuta.trailId(current)
                val local = HistorialImportadas.localId(ctx, wid)
                val existe = local != null && MaprogApp.instance.repo.trails.trail(local) != null
                if (existe) {
                    Toast.makeText(ctx, "Ya tenías esta ruta: abierta desde tu móvil", Toast.LENGTH_SHORT).show()
                    yaLaTienes = true
                    onImported(local!!)
                } else {
                    if (local != null) HistorialImportadas.forget(ctx, wid) // la borraste del móvil
                    yaLaTienes = false
                }
            }
            when {
                current == null -> AskForLink(onOpen = { url = it })
                yaLaTienes == false -> NavegadorImportar(current, onBack, onImported)
                else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
private fun AskForLink(onOpen: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Pega el enlace de una ruta", style = MaterialTheme.typography.titleMedium)
        Text(
            "Se abrirá la página de la ruta. Inicia sesión si te lo pide y pulsa «Descargar» → GPX: Ivaruta lo importará solo. " +
                "Si esa web no deja descargarlo aquí, Ivaruta te llevará a Chrome con la descarga abierta.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Consejo: desde otra app de rutas también puedes pulsar «Compartir» en una ruta y elegir Ivaruta.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it; error = null },
            label = { Text("Enlace de la ruta") },
            placeholder = { Text("https://…") },
            singleLine = true,
            isError = error != null,
            supportingText = { error?.let { Text(it) } },
            modifier = Modifier.fillMaxWidth(),
        )
        BotonPrincipal(
            onClick = {
                val link = EnlacesRuta.extract(text) ?: text.trim().takeIf { EnlacesRuta.esEnlace(it) }
                if (link == null) error = "No parece un enlace" else onOpen(link)
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Abrir la ruta") }
    }
}

/**
 * Abre la dirección en un navegador de verdad (Chrome si está instalado) y no en la app de esa web:
 * desde la app de la web no se puede descargar el GPX.
 */
private fun abrirEnNavegador(ctx: Context, url: String) {
    val uri = Uri.parse(url)
    val pm = ctx.packageManager
    // Navegadores instalados: los que abren una web cualquiera
    val prueba = android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
    val navegadores = pm.queryIntentActivities(prueba, android.content.pm.PackageManager.MATCH_ALL)
        .map { it.activityInfo.packageName }.distinct()
    val porDefecto = pm.resolveActivity(prueba, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    val paquete = listOf("com.android.chrome", porDefecto).firstOrNull { it != null && it in navegadores } ?: navegadores.firstOrNull()
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, uri)
        .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    if (paquete != null) intent.setPackage(paquete)
    runCatching { ctx.startActivity(intent) }
        .onFailure { Toast.makeText(ctx, "No hay ningún navegador instalado", Toast.LENGTH_LONG).show() }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun NavegadorImportar(url: String, onBack: () -> Unit, onImported: (Long) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val state = remember { BrowserState() }

    val web = remember {
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
            }
        }
    }

    val rutaId = remember(url) { EnlacesRuta.trailId(url) }
    /** Ya se ha mandado al usuario a Chrome: se muestra el botón para elegir el GPX descargado */
    var enChrome by rememberSaveable { mutableStateOf(false) }
    /** Momento en que se abrió Chrome: se importará el GPX que aparezca en Descargas a partir de entonces */
    var chromeDesde by rememberSaveable { mutableStateOf(0L) }
    var accesoDescargas by remember { mutableStateOf(tieneAccesoDescargas(ctx)) }

    fun irAChrome(motivo: String) {
        if (state.done) return
        val destino = state.downloadPage ?: web.url?.takeIf { it.startsWith("http") } ?: EnlacesRuta.startUrl(url)
        state.log("plan B → navegador: ${corta(destino)} ($motivo)")
        state.watchStart = 0
        importing = false
        enChrome = true
        if (chromeDesde == 0L) chromeDesde = System.currentTimeMillis()
        Toast.makeText(ctx, "Aquí no se ha podido descargar: descárgala en Chrome y vuelve", Toast.LENGTH_LONG).show()
        abrirEnNavegador(ctx, destino)
    }

    fun handleBytes(bytes: ByteArray) {
        if (state.done) return
        scope.launch {
            importing = true
            try {
                val id = importGpxBytes(ctx, bytes)
                state.done = true
                HistorialImportadas.save(ctx, rutaId, id)
                Toast.makeText(ctx, "Ruta importada", Toast.LENGTH_SHORT).show()
                onImported(id)
            } catch (e: Exception) {
                Toast.makeText(ctx, e.message ?: "No se pudo importar", Toast.LENGTH_LONG).show()
            } finally {
                importing = false
            }
        }
    }

    fun nativeDownload(dlUrl: String, userAgent: String?, referer: String?) {
        scope.launch {
            importing = true
            try {
                val bytes = download(dlUrl, userAgent, referer)
                importing = false
                handleBytes(bytes)
            } catch (e: Exception) {
                importing = false
                state.log("descarga desde la app: ${e.message}")
                irAChrome("la web no ha entregado el archivo")
            }
        }
    }


    DisposableEffect(web) {
        // Puente con la página: la web entrega el archivo dentro de su propia sesión y Ivaruta lo recoge aquí
        web.addJavascriptInterface(object {
            @JavascriptInterface
            fun started() { state.awaitingData = true; state.watchStart = System.currentTimeMillis(); web.post { importing = true } }

            /** Mensajes de diagnóstico desde la página */
            @JavascriptInterface
            fun trace(msg: String) { state.log("página: " + msg.take(200)) }

            @JavascriptInterface
            fun deliver(base64: String) {
                if (!state.awaitingData) return
                state.awaitingData = false
                state.pendingUrl = null
                val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull()
                web.post {
                    importing = false
                    if (bytes != null) handleBytes(bytes)
                }
            }

            /** La página de la ruta enlaza a su descarga: se va directamente a ella (una sola vez) */
            @JavascriptInterface
            fun downloadLink(link: String) {
                if (!link.startsWith("http")) return
                if (state.downloadPage == null) state.downloadPage = link
                if (state.autoSalto || state.done) return
                state.autoSalto = true
                state.log("salto directo a la descarga: ${corta(link)}")
                web.post { web.loadUrl(link) }
            }

            /** Esta página es la de descarga de la ruta */
            @JavascriptInterface
            fun downloadPage(pageUrl: String) {
                if (pageUrl.startsWith("http") && state.downloadPage != pageUrl) {
                    state.downloadPage = pageUrl
                    state.log("página de descarga: ${corta(pageUrl)}")
                }
            }

            @JavascriptInterface
            fun notAFile() { state.awaitingData = false; web.post { importing = false } }

            /** La respuesta del formulario es una página: se carga tal cual en el navegador, sin repetir el envío. */
            @JavascriptInterface
            fun showPage(pageUrl: String, html: String) {
                state.awaitingData = false
                state.lastStep = "página tras el formulario: ${corta(pageUrl)} (${html.length} caracteres)"
                web.post {
                    importing = false
                    if (html.trim().length < 300) {
                        // Respuesta vacía: la web no entrega aquí el archivo → se descarga en Chrome
                        irAChrome("respuesta vacía al descargar")
                    } else {
                        state.watchStart = System.currentTimeMillis()
                        web.loadDataWithBaseURL(pageUrl, html, "text/html", "utf-8", pageUrl)
                    }
                }
            }

            @JavascriptInterface
            fun fail(message: String) {
                state.awaitingData = false
                val pending = state.pendingUrl
                state.pendingUrl = null
                web.post {
                    importing = false
                    if (pending != null) nativeDownload(pending, web.settings.userAgentString, web.url)
                    else { state.log("fallo: $message"); irAChrome(message) }
                }
            }
        }, "MaprogBridge")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val u = request?.url ?: return false
                if (u.scheme == "http" || u.scheme == "https") return false
                // La web intenta abrir su propia app: se queda en el navegador integrado
                if (u.scheme == "intent") {
                    val alternativa = runCatching { android.content.Intent.parseUri(u.toString(), android.content.Intent.URI_INTENT_SCHEME) }
                        .getOrNull()?.getStringExtra("browser_fallback_url")
                    if (alternativa != null && alternativa.startsWith("http")) { view?.loadUrl(alternativa); return true }
                }
                state.log("la web quería abrir otra app (${u.scheme}:): se sigue en el navegador")
                return true
            }

            // Si a la página le falta memoria, Android cierra el navegador integrado, y sin esto se llevaba la app entera
            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean { irAChrome("el navegador integrado se ha cerrado"); return true }

            override fun onPageFinished(view: WebView?, url: String?) {
                state.log("página cargada: ${corta(url)}")
                view?.evaluateJavascript(CAPTURE_SCRIPT, null)
            }
        }

        web.setDownloadListener { dlUrl, _, disposition, mime, length ->
            if (state.done) return@setDownloadListener
            state.lastStep = "descarga del navegador: ${corta(dlUrl)} ($mime, $length B, ${disposition.take(60)})"
            state.watchStart = System.currentTimeMillis()
            if (dlUrl.startsWith("data:")) {
                val b64 = dlUrl.substringAfter("base64,", "")
                val bytes = if (b64.isNotEmpty()) runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                else Uri.decode(dlUrl.substringAfter(",")).toByteArray()
                if (bytes != null) handleBytes(bytes)
            } else {
                // Se descarga desde la propia página (misma sesión que el usuario); si no se puede, se intenta desde la app
                state.pendingUrl = if (dlUrl.startsWith("blob:")) null else dlUrl
                state.awaitingData = true
                importing = true
                web.evaluateJavascript(CAPTURE_SCRIPT, null)
                web.evaluateJavascript("window.__maprogFetch(" + org.json.JSONObject.quote(dlUrl) + ");", null)
            }
        }
        web.loadUrl(EnlacesRuta.startUrl(url))
        onDispose {
            web.stopLoading()
            web.removeJavascriptInterface("MaprogBridge")
            web.destroy()
        }
    }

    BackHandler { if (web.canGoBack()) web.goBack() else onBack() }

    // Vigilante: si tras pulsar «Descarga» pasan 20 s sin que llegue la ruta, se ofrece el plan B
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            val inicio = state.watchStart
            if (inicio > 0 && !state.done && errorText == null && System.currentTimeMillis() - inicio > 20_000) {
                state.log("20 s sin recibir la ruta")
                irAChrome("20 s sin recibir la ruta")
            }
        }
    }

    fun buscarEnDescargas() {
        if (!enChrome || state.done || chromeDesde == 0L || !tieneAccesoDescargas(ctx)) return
        scope.launch {
            val f = withContext(Dispatchers.IO) { gpxNuevoEnDescargas(chromeDesde - 15_000, state.probados) } ?: return@launch
            state.probados.add(f.path)
            state.log("GPX encontrado en Descargas: ${f.name}")
            val bytes = runCatching { withContext(Dispatchers.IO) { f.readBytes() } }.getOrNull() ?: return@launch
            handleBytes(bytes)
        }
    }

    // Al volver de Chrome (y mientras estás aquí), se mira si ya está el GPX en Descargas
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                accesoDescargas = tieneAccesoDescargas(ctx)
                buscarEnDescargas()
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(enChrome, accesoDescargas) {
        while (enChrome && accesoDescargas && !state.done) {
            buscarEnDescargas()
            kotlinx.coroutines.delay(3000)
        }
    }
    val pedirLectura = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { ok -> accesoDescargas = ok; if (ok) buscarEnDescargas() }

    val elegir = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = runCatching {
                withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
            }.getOrNull()
            if (bytes == null) Toast.makeText(ctx, "No se pudo abrir el archivo", Toast.LENGTH_LONG).show() else handleBytes(bytes)
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (enChrome) Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (accesoDescargas) "Descarga el GPX en Chrome y vuelve: Ivaruta lo importará solo en cuanto aparezca en Descargas."
                    else if (BuildConfig.FLAVOR != "web") "Descarga el GPX en Chrome, vuelve aquí y pulsa «Elegir el GPX descargado»."
                    else "Descarga el GPX en Chrome. Para que Ivaruta lo importe solo al volver, permite que lea la carpeta Descargas:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                if (!accesoDescargas && BuildConfig.FLAVOR == "web") BotonPrincipal(onClick = { pedirAccesoDescargas(ctx) { pedirLectura.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE) } }) {
                    Text("Importar automáticamente")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotonPrincipal(onClick = { elegir.launch(arrayOf("*/*")) }) { Text("Elegir el GPX descargado") }
                    androidx.compose.material3.TextButton(onClick = { irAChrome("pulsado de nuevo") }) { Text("Abrir Chrome") }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Inicia sesión si te lo pide y pulsa «Descargar» → formato GPX. Ivaruta lo importará solo.",
                    Modifier.weight(1f).padding(10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                androidx.compose.material3.TextButton(onClick = { errorText = "Registro de la descarga hasta ahora." }) { Text("Registro") }
            }
        }
        if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
        Box(Modifier.fillMaxSize()) {
            AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
            errorText?.let { msg ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { errorText = null },
                    title = { Text("No se pudo importar") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(msg)
                            Spacer(Modifier.height(8.dp))
                            Text("Plan B: pulsa «Abrir en Chrome», descarga allí el GPX y, al abrir el archivo descargado, elige Ivaruta: se importará igual.")
                            Spacer(Modifier.height(10.dp))
                            Text("Registro (mándaselo a quien mantiene la app):", style = MaterialTheme.typography.labelMedium)
                            androidx.compose.foundation.text.selection.SelectionContainer {
                                Text(state.logText(), style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                            }
                        }
                    },
                    confirmButton = {
                        androidx.compose.material3.TextButton(onClick = {
                            errorText = null
                            // Plan B: la misma ruta en el navegador del móvil; el GPX descargado se abre con Ivaruta
                            irAChrome("pulsado «Abrir en Chrome»")
                        }) { Text("Abrir en Chrome") }
                    },
                    dismissButton = {
                        Row {
                            androidx.compose.material3.TextButton(onClick = {
                                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Registro Ivaruta", state.logText()))
                                Toast.makeText(ctx, "Registro copiado", Toast.LENGTH_SHORT).show()
                            }) { Text("Copiar registro") }
                            androidx.compose.material3.TextButton(onClick = { errorText = null }) { Text("Cerrar") }
                        }
                    },
                )
            }
            if (importing) {
                Surface(Modifier.align(Alignment.Center), shape = MaterialTheme.shapes.large, tonalElevation = 6.dp, shadowElevation = 6.dp) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator()
                        Text("Importando ruta…")
                    }
                }
            }
        }
    }
}

private class BrowserState {
    @Volatile var awaitingData = false
    @Volatile var pendingUrl: String? = null
    /** Página de descarga de la ruta (donde se elige el GPX); es el enlace que se abre en Chrome si aquí no se puede */
    @Volatile var downloadPage: String? = null
    /** Ya se ha saltado solo a la página de descarga (una vez) */
    @Volatile var autoSalto = false
    /** Archivos de Descargas ya probados (para no repetir) */
    val probados = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** Ya se ha importado la ruta (para no importarla dos veces) */
    @Volatile var done = false
    /** Desde que se ha visto una página de descarga, se vigila cualquier petición por si trae el archivo */
    @Volatile var armed = false
    /** Último paso por el que ha pasado la descarga (para el aviso de error) */
    @Volatile var lastStep = "inicio"
        set(v) { field = v; log(v) }
    /** Momento en que empezó la descarga (0 = no hay ninguna en curso); si pasa mucho sin llegar la ruta, se avisa */
    @Volatile var watchStart = 0L
    /** Registro de diagnóstico: qué ha respondido la web en cada paso (se muestra si algo falla) */
    val logLines = java.util.concurrent.CopyOnWriteArrayList<String>()
    fun log(msg: String) {
        val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        logLines.add("$t  $msg")
        while (logLines.size > 40) logLines.removeAt(0)
    }
    fun logText() = logLines.joinToString("\n")
}

/** Dirección acortada para el registro (sin parámetros privados). */
private fun corta(u: String?): String = u?.let {
    val sinQuery = it.substringBefore('?')
    val q = it.substringAfter('?', "").split('&').filter { p -> p.startsWith("id=") || p.startsWith("event=") }.joinToString("&")
    sinQuery.take(70) + if (q.isNotEmpty()) "?$q" else ""
} ?: "?"

/**
 * Se inyecta en cada página. No hace nada por sí solo: solo actúa cuando el usuario pulsa
 * el botón de descarga de la web, y recoge el archivo que la página le entrega.
 */
private const val CAPTURE_SCRIPT = """
(function () {
  if (window.__maprogHook) return;
  window.__maprogHook = true;
  function entregar(resp) {
    var ct = resp.headers.get('content-type') || '';
    var cd = resp.headers.get('content-disposition') || '';
    if (!resp.ok) throw new Error('HTTP ' + resp.status);
    if (/text\/html/i.test(ct) && !/attachment/i.test(cd)) return null;
    return resp.blob();
  }
  function leer(b) {
    var fr = new FileReader();
    fr.onload = function () { MaprogBridge.deliver(String(fr.result).split(',')[1] || ''); };
    fr.readAsDataURL(b);
  }
  // En la página de descarga: abre la pestaña «Archivo» (descarga de fichero) y deja elegido el formato GPX.
  // Solo cambia la pestaña visible; la descarga la sigue pulsando el usuario.
  function abrirPestanaArchivo() {
    var intentos = 0;
    (function probar() {
      intentos++;
      var nombres = /^\s*(archivo|fichero|file|gpx)\s*$/i;
      var pestana = [].slice.call(document.querySelectorAll('[role=tab], .nav a, .nav li, .tabs a, .tabs li, li a, button, a'))
        .filter(function (el) { return nombres.test(el.textContent || '') && el.offsetParent !== null; })[0];
      if (pestana && !window.__maprogPestana) {
        window.__maprogPestana = true;
        pestana.click();
        MaprogBridge.trace('pestaña «' + pestana.textContent.trim() + '» abierta');
      }
      // Formato GPX preseleccionado si hay un selector o casillas de formato
      [].slice.call(document.querySelectorAll('select')).forEach(function (sel) {
        [].slice.call(sel.options).forEach(function (o) {
          if (/gpx/i.test(o.value + ' ' + o.text) && !sel.__maprogGpx) { sel.value = o.value; sel.__maprogGpx = true; sel.dispatchEvent(new Event('change', { bubbles: true })); }
        });
      });
      [].slice.call(document.querySelectorAll('input[type=radio]')).forEach(function (r) {
        if (/gpx/i.test(r.value) && !r.checked && !r.__maprogGpx) { r.__maprogGpx = true; r.click(); }
      });
      if (!window.__maprogPestana && intentos < 15) setTimeout(probar, 400);
    })();
  }
  // ¿Esta página es (o enlaza a) la descarga de la ruta? Se guarda para abrirla en Chrome si hace falta
  try {
    if (/download|descarg/i.test(location.pathname) && document.querySelector('form')) {
      MaprogBridge.downloadPage(location.href);
      abrirPestanaArchivo();
    } else {
      var enlace = [].slice.call(document.querySelectorAll('a[href]')).map(function (a) { return a.href; })
        .filter(function (h) { return /^https?:/.test(h) && /download|descarg/i.test(h.split('#')[0]) && /[?&]id=\d+/.test(h); })[0];
      if (enlace) MaprogBridge.downloadLink(enlace);
    }
  } catch (x) {}
  window.__maprogFetch = function (url) {
    fetch(url, { credentials: 'include' })
      .then(entregar)
      .then(function (b) { if (b) leer(b); else MaprogBridge.fail('no es un archivo'); })
      .catch(function (e) { MaprogBridge.fail(String(e)); });
  };
  // Al pulsar «Descargar», el formulario se envía UNA vez desde la página (misma sesión, mismos datos
  // y misma codificación que el navegador). Si la web entrega el archivo, se importa; si no, se pasa a Chrome.
  var envioOriginal = HTMLFormElement.prototype.submit;
  function capturar(f, submitter) {
    if (!f || f.__maprogPass) return false;
    var act = f.getAttribute('action') || location.href;
    if (!/download|descarg|tofile/i.test(act)) return false;
    var fd;
    try { fd = new FormData(f, submitter); } catch (x) {
      fd = new FormData(f);
      if (submitter && submitter.name) fd.append(submitter.name, submitter.value);
    }
    var metodo = (f.getAttribute('method') || 'GET').toUpperCase();
    var enctype = (f.getAttribute('enctype') || '').toLowerCase();
    var url = new URL(act, location.href);
    var opciones = { method: metodo, credentials: 'include' };
    if (metodo === 'GET') fd.forEach(function (v, k) { url.searchParams.append(k, v); });
    else if (enctype === 'multipart/form-data') opciones.body = fd;
    else {
      var p = new URLSearchParams();
      fd.forEach(function (v, k) { if (typeof v === 'string') p.append(k, v); });
      opciones.body = p; // application/x-www-form-urlencoded, como un envío normal
    }
    MaprogBridge.downloadPage(location.href);
    MaprogBridge.started();
    var claves = []; fd.forEach(function (v, k) { claves.push(k); });
    MaprogBridge.trace('formulario ' + metodo + ' ' + url.pathname + ' (' + claves.join(',') + ')');
    fetch(url.toString(), opciones)
      .then(function (resp) {
        var ct = resp.headers.get('content-type') || '';
        var cd = resp.headers.get('content-disposition') || '';
        MaprogBridge.trace('respuesta ' + resp.status + ' ' + ct + ' ' + cd);
        if (!resp.ok) throw new Error('HTTP ' + resp.status);
        if (/text\/html/i.test(ct) && !/attachment/i.test(cd)) {
          return resp.text().then(function (html) { MaprogBridge.showPage(resp.url, html); });
        }
        return resp.blob().then(leer);
      })
      .catch(function (err) { MaprogBridge.fail(String(err)); });
    return true;
  }
  HTMLFormElement.prototype.submit = function () {
    if (!capturar(this, null)) return envioOriginal.call(this);
  };
  document.addEventListener('submit', function (e) {
    if (capturar(e.target, e.submitter)) { e.preventDefault(); e.stopImmediatePropagation(); }
  }, true);
})();
"""

/** Descarga el archivo con la misma sesión (cookies) del navegador integrado. */
private suspend fun download(url: String, userAgent: String?, referer: String?): ByteArray = withContext(Dispatchers.IO) {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.instanceFollowRedirects = true
    conn.connectTimeout = 20_000
    conn.readTimeout = 30_000
    CookieManager.getInstance().getCookie(url)?.let { conn.setRequestProperty("Cookie", it) }
    if (!userAgent.isNullOrBlank()) conn.setRequestProperty("User-Agent", userAgent)
    if (!referer.isNullOrBlank()) conn.setRequestProperty("Referer", referer)
    try {
        if (conn.responseCode !in 200..299) error("el servidor respondió ${conn.responseCode}")
        conn.inputStream.use { it.readBytes() }
    } finally {
        conn.disconnect()
    }
}

/** Comprueba que sea un GPX (o un ZIP con un GPX dentro), lo guarda y lo importa como ruta local. */
private suspend fun importGpxBytes(ctx: Context, data: ByteArray): Long {
    val gpx = withContext(Dispatchers.IO) {
        val isZip = data.size > 4 && data[0] == 'P'.code.toByte() && data[1] == 'K'.code.toByte()
        val bytes = if (isZip) {
            ZipInputStream(ByteArrayInputStream(data)).use { zip ->
                generateSequence { zip.nextEntry }
                    .firstOrNull { it.name.endsWith(".gpx", ignoreCase = true) }
                    ?.let { zip.readBytes() }
            } ?: error("El archivo descargado no contiene un GPX")
        } else data
        val head = String(bytes, 0, minOf(bytes.size, 2000), Charsets.UTF_8)
        if (!head.contains("<gpx", ignoreCase = true)) {
            error("Eso no es un archivo GPX. Elige el formato GPX al descargar.")
        }
        val file = File(ctx.cacheDir, "importada_${System.currentTimeMillis()}.gpx")
        file.writeBytes(bytes)
        file
    }
    return MaprogApp.instance.repo.importGpx(Uri.fromFile(gpx))
}

/** ¿Puede Ivaruta leer la carpeta Descargas? (para importar solo el GPX bajado con Chrome) */
private fun tieneAccesoDescargas(ctx: Context): Boolean =
    if (BuildConfig.FLAVOR != "web") false
    else if (android.os.Build.VERSION.SDK_INT >= 30) android.os.Environment.isExternalStorageManager()
    else androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

/** Pide el permiso: en Android 11+ se abre el ajuste «Acceso a todos los archivos» de Ivaruta. */
private fun pedirAccesoDescargas(ctx: Context, pedirLecturaClasica: () -> Unit) {
    if (android.os.Build.VERSION.SDK_INT >= 30) {
        Toast.makeText(ctx, "Activa «Permitir acceso a todos los archivos» y vuelve atrás", Toast.LENGTH_LONG).show()
        val app = android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName))
        runCatching { ctx.startActivity(app) }.onFailure {
            runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
    } else pedirLecturaClasica()
}

/** El GPX (o ZIP) más reciente de Descargas creado después de [desde] que aún no se haya probado. */
private fun gpxNuevoEnDescargas(desde: Long, probados: Set<String>): File? {
    val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
    val archivos = runCatching { dir.listFiles()?.toList() }.getOrNull() ?: return null
    return archivos
        .filter { it.isFile && it.lastModified() >= desde && it.path !in probados }
        .filter { it.name.endsWith(".gpx", true) || it.name.endsWith(".zip", true) }
        // Que haya terminado de bajar: tamaño estable y sin extensión temporal
        .filter { it.length() > 0 && !it.name.endsWith(".crdownload", true) }
        .maxByOrNull { it.lastModified() }
}
