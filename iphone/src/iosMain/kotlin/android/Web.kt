@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER", "unused", "PARAMETER_NAME_CHANGED_ON_OVERRIDE")
package android.webkit

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.viewinterop.Vista
import compat.nsData
import java.io.File
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSError
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorFileDoesNotExist
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLRequest
import platform.UIKit.UIColor
import platform.WebKit.WKFrameInfo
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationResponse
import platform.WebKit.WKNavigationResponsePolicy
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUIDelegateProtocol
import platform.WebKit.WKURLSchemeHandlerProtocol
import platform.WebKit.WKURLSchemeTaskProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.WebKit.WKWindowFeatures
import platform.darwin.NSObject

/** Lo que una página puede pedirle a la app. En Android son funciones marcadas con @JavascriptInterface. */
interface Puente3D { fun puntos(): String; fun avisa(m: Double, e: Double, volando: Boolean); fun listo(); fun falla(e: String) }
interface PuenteImportar { fun started(); fun trace(msg: String); fun deliver(base64: String); fun downloadLink(link: String); fun downloadPage(pageUrl: String); fun notAFile(); fun showPage(pageUrl: String, html: String); fun fail(message: String) }

class WebResourceRequest internal constructor(val url: Uri)
class WebResourceResponse
class RenderProcessGoneDetail
open class WebViewClient { open fun shouldInterceptRequest(v: WebView, q: WebResourceRequest): WebResourceResponse? = null; open fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false; open fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean = false; open fun onPageFinished(view: WebView?, url: String?) {} }
open class WebChromeClient { open fun onProgressChanged(view: WebView?, newProgress: Int) {} }
class WebSettings internal constructor(private val w: WebView) {
    var javaScriptEnabled = true; var domStorageEnabled = true; var loadWithOverviewMode = true; var useWideViewPort = true; var allowFileAccess = false; var allowContentAccess = false
    var userAgentString: String = SAFARI; set(v) { field = v; w.wk.customUserAgent = v }
    internal companion object { val SAFARI = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Mobile/15E148 Safari/604.1" }
}

/** Las cookies de las páginas abiertas en la app. */
class CookieManager private constructor() {
    fun setAcceptCookie(si: Boolean) {}; fun setAcceptThirdPartyCookies(w: WebView, si: Boolean) {}
    /** Se llama desde un hilo de fondo: WebKit las da en el de la pantalla. */
    fun getCookie(u: String): String? {
        val h = Uri.parse(u).host ?: return null; val s = platform.darwin.dispatch_semaphore_create(0); var r: String? = null
        compat.enPantalla { WKWebsiteDataStore.defaultDataStore().httpCookieStore.getAllCookies { l -> r = l?.mapNotNull { it as? NSHTTPCookie }?.filter { c -> c.domain.removePrefix(".").let { h == it || h.endsWith(".$it") } }?.joinToString("; ") { "${it.name}=${it.value}" }; platform.darwin.dispatch_semaphore_signal(s) } }
        platform.darwin.dispatch_semaphore_wait(s, platform.darwin.dispatch_time(platform.darwin.DISPATCH_TIME_NOW, 5_000_000_000)); return r?.ifEmpty { null }
    }
    companion object { private val uno = CookieManager(); fun getInstance() = uno }
}

/** Una página web dentro de la app, con el motor de Safari. */
class WebView(c: Context) : Vista {
    var webViewClient: WebViewClient = WebViewClient(); var webChromeClient: WebChromeClient = WebChromeClient()
    private var descarga: ((String, String?, String, String?, Long) -> Unit)? = null; private val puentes = HashMap<String, Any>(); private var destruida = false

    private val mensajes = object : NSObject(), WKScriptMessageHandlerProtocol {
        override fun userContentController(userContentController: WKUserContentController, didReceiveScriptMessage: WKScriptMessage) {
            val l = didReceiveScriptMessage.body as? List<*> ?: return
            fun t(i: Int) = l.getOrNull(i)?.toString().orEmpty()
            fun n(i: Int) = (l.getOrNull(i) as? Number)?.toDouble() ?: 0.0
            when (val p = puentes[didReceiveScriptMessage.name]) {
                is Puente3D -> when (t(0)) { "avisa" -> p.avisa(n(1), n(2), l.getOrNull(3).let { it == true || (it as? Number)?.toInt() == 1 }); "listo" -> p.listo(); "falla" -> p.falla(t(1)) }
                is PuenteImportar -> when (t(0)) { "started" -> p.started(); "trace" -> p.trace(t(1)); "deliver" -> p.deliver(t(1)); "downloadLink" -> p.downloadLink(t(1)); "downloadPage" -> p.downloadPage(t(1)); "notAFile" -> p.notAFile(); "showPage" -> p.showPage(t(1), t(2)); "fail" -> p.fail(t(1)) }
            }
        }
    }
    private val control = WKUserContentController()
    internal val wk = WKWebView(CGRectZero.readValue(), WKWebViewConfiguration().apply { userContentController = control; setURLSchemeHandler(propios, ESQUEMA); allowsInlineMediaPlayback = true })
    val settings = WebSettings(this)

    private val nav = object : NSObject(), WKNavigationDelegateProtocol, WKUIDelegateProtocol {
        override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
            val u = decidePolicyForNavigationAction.request.URL?.absoluteString.orEmpty(); val aqui = decidePolicyForNavigationAction.targetFrame?.mainFrame != false
            if (decidePolicyForNavigationAction.shouldPerformDownload) { decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel); descarga?.invoke(u, settings.userAgentString, "attachment", null, -1); return }
            val para = aqui && !u.startsWith("$ESQUEMA:") && !u.startsWith("about:") && !u.startsWith("blob:") && !u.startsWith("data:") && webViewClient.shouldOverrideUrlLoading(this@WebView, WebResourceRequest(Uri.parse(u)))
            decisionHandler(if (para) WKNavigationActionPolicy.WKNavigationActionPolicyCancel else WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
        }
        override fun webView(webView: WKWebView, decidePolicyForNavigationResponse: WKNavigationResponse, decisionHandler: (WKNavigationResponsePolicy) -> Unit) {
            val r = decidePolicyForNavigationResponse.response; val cd = (r as? NSHTTPURLResponse)?.valueForHTTPHeaderField("Content-Disposition").orEmpty(); val m = r.MIMEType.orEmpty()
            if (decidePolicyForNavigationResponse.forMainFrame && (cd.contains("attachment", true) || !decidePolicyForNavigationResponse.canShowMIMEType || "gpx" in m) && descarga != null) {
                decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyCancel); descarga?.invoke(r.URL?.absoluteString.orEmpty(), settings.userAgentString, cd, m, r.expectedContentLength)
            } else decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyAllow)
        }
        @ObjCSignatureOverride override fun webView(webView: WKWebView, didStartProvisionalNavigation: WKNavigation?) { miraAvance() }
        @ObjCSignatureOverride override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) { webChromeClient.onProgressChanged(this@WebView, 100); webViewClient.onPageFinished(this@WebView, webView.URL?.absoluteString) }
        override fun webViewWebContentProcessDidTerminate(webView: WKWebView) { webViewClient.onRenderProcessGone(this@WebView, RenderProcessGoneDetail()) }
        /** Un enlace que quiere otra pestaña se abre en esta */
        override fun webView(webView: WKWebView, createWebViewWithConfiguration: WKWebViewConfiguration, forNavigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures): WKWebView? { webView.loadRequest(forNavigationAction.request); return null }
    }
    init { wk.navigationDelegate = nav; wk.UIDelegate = nav; wk.customUserAgent = WebSettings.SAFARI; if (compat.App.enPruebas) wk.inspectable = true }

    private fun miraAvance() { if (destruida) return; webChromeClient.onProgressChanged(this, (wk.estimatedProgress * 100).toInt()); if (wk.loading) compat.luego(200) { miraAvance() } }

    val url: String? get() = wk.URL?.absoluteString
    fun post(f: () -> Unit) { compat.luego(0) { if (!destruida) f() } }
    fun setBackgroundColor(c: Int) { wk.setOpaque(false); val u = UIColor(red = (c shr 16 and 255) / 255.0, green = (c shr 8 and 255) / 255.0, blue = (c and 255) / 255.0, alpha = 1.0); wk.backgroundColor = u; wk.scrollView.backgroundColor = u }
    fun setDownloadListener(f: (String, String?, String, String?, Long) -> Unit) { descarga = f }
    /** En la página queda un objeto con el nombre dado y esas funciones. */
    fun addJavascriptInterface(o: Any, n: String) {
        puentes[n] = o; control.addScriptMessageHandler(mensajes, n); val m = "window.webkit.messageHandlers.$n.postMessage"
        val js = if (o is Puente3D) "{puntos:()=>${org.json.JSONObject.quote(o.puntos())},avisa:(m,e,s)=>$m(['avisa',m,e,!!s]),listo:()=>$m(['listo']),falla:(e)=>$m(['falla',String(e)])}"
        else "new Proxy({},{get:(_,k)=>(...a)=>{$m([k,...a.map(x=>x==null?'':x)])}})"
        control.addUserScript(WKUserScript("window.$n=$js;", WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, true))
    }
    fun removeJavascriptInterface(n: String) { puentes.remove(n); control.removeScriptMessageHandlerForName(n) }
    fun loadUrl(u: String) { val d = if (u.startsWith(DE_ANDROID)) "$ESQUEMA://app/" + u.removePrefix(DE_ANDROID) else u; NSURL.URLWithString(d)?.let { wk.loadRequest(NSURLRequest(uRL = it)) } }
    fun loadDataWithBaseURL(base: String?, html: String, tipo: String, cs: String, h: String?) { wk.loadHTMLString(html, base?.let { NSURL.URLWithString(it) }) }
    fun evaluateJavascript(js: String, f: ((String?) -> Unit)?) { if (!destruida) wk.evaluateJavaScript(js) { r, _ -> f?.invoke(r?.toString()) } }
    fun canGoBack() = wk.canGoBack; fun goBack() { wk.goBack() }; fun stopLoading() = wk.stopLoading()
    fun destroy() { destruida = true; wk.stopLoading(); wk.navigationDelegate = null; wk.UIDelegate = null; control.removeAllUserScripts(); puentes.keys.toList().forEach { removeJavascriptInterface(it) } }

    @Composable override fun Pinta(modifier: Modifier) = UIKitView(factory = { wk }, modifier = modifier)

    companion object { const val ESQUEMA = "ivaruta-app"; private const val DE_ANDROID = "https://appassets.androidplatform.net/" }
}

/** Sirve a la vista 3D sus archivos, que van dentro de la app. */
private val propios by lazy { Propios() }
private class Propios : NSObject(), WKURLSchemeHandlerProtocol {
    private fun tipo(n: String) = when (n.substringAfterLast('.')) { "html" -> "text/html"; "js" -> "text/javascript"; "css" -> "text/css"; else -> "application/octet-stream" }
    @ObjCSignatureOverride override fun webView(webView: WKWebView, startURLSchemeTask: WKURLSchemeTaskProtocol) {
        val u = startURLSchemeTask.request.URL!!; val f = File(compat.rutaDentro(".", u.path.orEmpty().trimStart('/')))
        if (!f.exists() || ".." in u.path.orEmpty()) { startURLSchemeTask.didFailWithError(NSError.errorWithDomain(NSURLErrorDomain, NSURLErrorFileDoesNotExist, null)); return }
        val b = f.readBytes()
        startURLSchemeTask.didReceiveResponse(NSHTTPURLResponse(u, 200, "HTTP/1.1", mapOf<Any?, Any>("Content-Type" to tipo(f.name) + "; charset=utf-8", "Content-Length" to b.size.toString(), "Access-Control-Allow-Origin" to "*")))
        startURLSchemeTask.didReceiveData(b.nsData()); startURLSchemeTask.didFinish()
    }
    @ObjCSignatureOverride override fun webView(webView: WKWebView, stopURLSchemeTask: WKURLSchemeTaskProtocol) {}
}
