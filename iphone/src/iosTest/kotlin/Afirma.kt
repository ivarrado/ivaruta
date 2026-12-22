package pruebas

import android.app.Application
import android.content.Context
import kotlin.test.assertTrue as si

fun assertEquals(a: Any?, b: Any?) = kotlin.test.assertEquals(a, b)
fun assertEquals(a: Long, b: Long) = kotlin.test.assertEquals(a, b)
fun assertEquals(m: String, a: Any?, b: Any?) = kotlin.test.assertEquals(a, b, m)
fun assertEquals(a: Double, b: Double, d: Double) = kotlin.test.assertEquals(a, b, d)
fun assertEquals(m: String, a: Double, b: Double, d: Double) = kotlin.test.assertEquals(a, b, d, m)
fun assertEquals(a: Float, b: Float, d: Float) = kotlin.test.assertEquals(a, b, d)
fun assertNotEquals(a: Any?, b: Any?) = kotlin.test.assertNotEquals(a, b)
fun assertTrue(x: Boolean) = si(x)
fun assertTrue(m: String?, x: Boolean) = si(x, m)
fun assertFalse(x: Boolean) = kotlin.test.assertFalse(x)
fun assertFalse(m: String, x: Boolean) = kotlin.test.assertFalse(x, m)
fun assertNull(x: Any?) = kotlin.test.assertNull(x)
fun assertNull(m: String, x: Any?) = kotlin.test.assertNull(x, m)
fun assertNotNull(x: Any?) { kotlin.test.assertNotNull(x) }
fun assertNotNull(m: String, x: Any?) { kotlin.test.assertNotNull(x, m) }
fun fail(m: String = "") { kotlin.test.fail(m) }

/** Sin la app alrededor no hay recursos dentro: se leen de la carpeta de Android. */
@OptIn(ExperimentalStdlibApi::class) @EagerInitialization @Suppress("unused") private val recursos = run { compat.raizDePruebas = RAIZ_ANDROID }

private val app by lazy { Application() }
object ApplicationProvider { @Suppress("UNCHECKED_CAST") fun <T : Context> getApplicationContext(): T { app; return Application.actual as T } }
object Hilo { fun sleep(ms: Long) { platform.posix.usleep((ms * 1000).toUInt()) } }
fun String.byteInputStream() = java.io.ByteArrayInputStream(encodeToByteArray())
