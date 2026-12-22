package java.util
/** El generador de Java, número a número: las pruebas con azar dan lo mismo aquí que en Android. */
class Random(semilla: Long) {
    private var s = (semilla xor 0x5DEECE66DL) and ((1L shl 48) - 1); private var guardado: Double? = null
    private fun next(b: Int): Int { s = (s * 0x5DEECE66DL + 0xBL) and ((1L shl 48) - 1); return (s ushr (48 - b)).toInt() }
    fun nextInt(n: Int): Int { if (n and -n == n) return ((n * next(31).toLong()) shr 31).toInt(); var b: Int; var v: Int; do { b = next(31); v = b % n } while (b - v + (n - 1) < 0); return v }
    fun nextDouble() = ((next(26).toLong() shl 27) + next(27)) * (1.0 / (1L shl 53))
    fun nextGaussian(): Double { guardado?.let { guardado = null; return it }; while (true) { val a = 2 * nextDouble() - 1; val b = 2 * nextDouble() - 1; val q = a * a + b * b; if (q < 1 && q != 0.0) { val m = kotlin.math.sqrt(-2 * kotlin.math.ln(q) / q); guardado = b * m; return a * m } } }
}
