package java.nio

/** Lectura de números de un trozo de bytes, con el más significativo delante. */
class ByteBuffer private constructor(private val a: ByteArray, private var i: Int = 0) {
    fun position() = i
    fun position(n: Int): ByteBuffer { i = n; return this }
    fun remaining() = a.size - i
    fun duplicate() = ByteBuffer(a, i)
    fun get(): Byte = a[i++]
    fun get(b: ByteArray): ByteBuffer { a.copyInto(b, 0, i, i + b.size); i += b.size; return this }
    fun getShort(k: Int): Short = ((a[k].toInt() shl 8) or (a[k + 1].toInt() and 255)).toShort()
    val short: Short get() { val v = getShort(i); i += 2; return v }
    val int: Int get() = ((short.toInt() and 0xFFFF) shl 16) or (short.toInt() and 0xFFFF)
    val long: Long get() = (int.toLong() shl 32) or (int.toLong() and 0xFFFFFFFFL)
    companion object { fun wrap(a: ByteArray) = ByteBuffer(a) }
}
