@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER")
package okhttp3

import compat.enBytes
import java.io.IOException
import java.util.concurrent.TimeUnit
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setValue
import platform.darwin.DISPATCH_TIME_FOREVER
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait

/** Descargas con la forma de OkHttp, hechas con el sistema de red del iPhone. */
class OkHttpClient private constructor(private val leeS: Double) {
    class Builder { private var lee = 30.0
        fun connectTimeout(n: Long, u: TimeUnit) = this
        fun readTimeout(n: Long, u: TimeUnit): Builder { lee = u.toMillis(n) / 1000.0; return this }
        fun addInterceptor(f: (Chain) -> Response) = this
        fun build() = OkHttpClient(lee) }
    interface Chain { fun request(): Request; fun proceed(r: Request): Response }
    fun newCall(r: Request) = Call(r, leeS)
}
class Request internal constructor(val url: String, val cabeceras: Map<String, String>) {
    fun newBuilder() = Builder(url, HashMap(cabeceras))
    class Builder(private var u: String = "", private val c: HashMap<String, String> = HashMap()) { fun url(s: String): Builder { u = s; return this }; fun header(k: String, v: String): Builder { c[k] = v; return this }; fun build() = Request(u, c) }
}
class ResponseBody internal constructor(private val d: ByteArray) { fun bytes() = d; fun string() = d.decodeToString() }
class Response internal constructor(val code: Int, val body: ResponseBody?) : AutoCloseable { val isSuccessful get() = code in 200..299; override fun close() {} }

private val sesion: NSURLSession by lazy { NSURLSession.sessionWithConfiguration(NSURLSessionConfiguration.defaultSessionConfiguration.apply { HTTPMaximumConnectionsPerHost = 8 }) }

class Call internal constructor(private val r: Request, private val leeS: Double) {
    /** Espera a la respuesta: solo se llama desde hilos de fondo. */
    fun execute(): Response {
        val u = NSURL.URLWithString(r.url) ?: throw IOException("Dirección mal escrita")
        val q = NSMutableURLRequest(uRL = u).apply { setTimeoutInterval(leeS); r.cabeceras.forEach { (k, v) -> setValue(v, forHTTPHeaderField = k) } }
        val s = dispatch_semaphore_create(0); var datos: NSData? = null; var resp: NSHTTPURLResponse? = null; var err: NSError? = null
        sesion.dataTaskWithRequest(q) { d, h, e -> datos = d; resp = h as? NSHTTPURLResponse; err = e; dispatch_semaphore_signal(s) }.resume()
        dispatch_semaphore_wait(s, DISPATCH_TIME_FOREVER)
        val h = resp; if (err != null || h == null) throw IOException(err?.localizedDescription ?: "Sin respuesta")
        return Response(h.statusCode.toInt(), datos?.let { ResponseBody(it.enBytes()) })
    }
}
