package java.util.stream

import platform.darwin.dispatch_apply
import platform.darwin.dispatch_get_global_queue

/** Repartir unas cuentas entre los núcleos del móvil. */
class IntStream private constructor(private val a: Int, private val b: Int) {
    fun parallel() = this
    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    fun forEach(f: (Int) -> Unit) { val trozos = 24; val n = b - a + 1; dispatch_apply(trozos.toULong(), dispatch_get_global_queue(platform.posix.QOS_CLASS_USER_INITIATED.toLong(), 0u)) { k -> for (i in a + n * k.toInt() / trozos until a + n * (k.toInt() + 1) / trozos) f(i) } }
    companion object { fun rangeClosed(a: Int, b: Int) = IntStream(a, b) }
}
