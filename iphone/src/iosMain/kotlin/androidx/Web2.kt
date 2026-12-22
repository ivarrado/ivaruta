@file:Suppress("UNUSED_PARAMETER")
package androidx.webkit
/** Los archivos de la app se los sirve a la página [android.webkit.WebView]; aquí no hay nada que hacer. */
class WebViewAssetLoader { fun shouldInterceptRequest(u: android.net.Uri): android.webkit.WebResourceResponse? = null
    class AssetsPathHandler(c: android.content.Context)
    class Builder { fun addPathHandler(p: String, h: AssetsPathHandler) = this; fun build() = WebViewAssetLoader() } }
