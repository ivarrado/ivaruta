package java.net

import java.io.IOException

/** Errores de conexión. El cliente de red del iPhone da los suyos: aquí solo existen para que el código que pregunta por ellos compile. */
open class UnknownHostException(m: String? = null) : IOException(m)
open class ConnectException(m: String? = null) : IOException(m)
open class SocketTimeoutException(m: String? = null) : IOException(m)

object URLEncoder {
    fun encode(s: String, @Suppress("UNUSED_PARAMETER") cs: String): String = buildString {
        for (b in s.encodeToByteArray()) { val c = (b.toInt() and 255).toChar(); if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-_.*") append(c) else if (c == ' ') append('+') else append('%').append((b.toInt() and 255).toString(16).uppercase().padStart(2, '0')) }
    }
}

class URL(private val u: String) { fun openConnection(): Any = HttpURLConnection(u) }
class HttpURLConnection internal constructor(private val u: String) {
    var instanceFollowRedirects = true; var connectTimeout = 20_000; var readTimeout = 30_000
    private val c = HashMap<String, String>()
    fun setRequestProperty(k: String, v: String) { c[k] = v }
    private val r by lazy { okhttp3.OkHttpClient.Builder().readTimeout(readTimeout / 1000L, java.util.concurrent.TimeUnit.SECONDS).build().newCall(okhttp3.Request.Builder().url(u).also { b -> c.forEach { (k, v) -> b.header(k, v) } }.build()).execute() }
    val responseCode: Int get() = r.code
    val inputStream: java.io.InputStream get() = java.io.ByteArrayInputStream(r.body?.bytes() ?: ByteArray(0))
    fun disconnect() {}
}
