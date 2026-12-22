@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package java.util.zip

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import okio.Buffer
import okio.Deflater
import okio.GzipSource
import okio.Inflater
import okio.InflaterSource
import okio.buffer

private fun <T> zip(f: () -> T): T = try { f() } catch (e: okio.IOException) { throw IOException(e.message, e) }

class GZIPInputStream(e: InputStream) : InputStream() {
    private val d = ByteArrayInputStream(zip { GzipSource(Buffer().write(e.readBytes())).buffer().readByteArray() })
    override fun read() = d.read()
    override fun read(b: ByteArray, desde: Int, n: Int) = d.read(b, desde, n)
    override fun readBytes() = d.readBytes()
}

class ZipEntry(val name: String) { val isDirectory get() = name.endsWith("/"); internal var metodo = 8; internal var desde = 0; internal var comprimido = 0; internal var total = 0 }

/** Lee un ZIP por su índice (al final del archivo), que es donde está el tamaño bueno de cada cosa. */
class ZipInputStream(e: InputStream) : InputStream() {
    private val a = e.readBytes()
    private val entradas: Iterator<ZipEntry>
    private var actual: ByteArrayInputStream? = null
    private fun u16(i: Int) = (a[i].toInt() and 255) or (a[i + 1].toInt() and 255 shl 8)
    private fun u32(i: Int) = u16(i).toLong() or (u16(i + 2).toLong() shl 16)
    init {
        var i = a.size - 22; while (i >= 0 && u32(i) != 0x06054b50L) i--
        if (i < 0) throw IOException("ZIP sin índice")
        val n = u16(i + 10); var k = u32(i + 16).toInt(); val l = ArrayList<ZipEntry>()
        try {
            repeat(n) {
                if (u32(k) != 0x02014b50L) throw IOException("Índice del ZIP dañado")
                val ln = u16(k + 28)
                l += ZipEntry(a.decodeToString(k + 46, k + 46 + ln)).apply { metodo = u16(k + 10); comprimido = u32(k + 20).toInt(); total = u32(k + 24).toInt(); desde = u32(k + 42).toInt() }
                k += 46 + ln + u16(k + 30) + u16(k + 32)
            }
        } catch (x: IndexOutOfBoundsException) { throw IOException("ZIP dañado") }
        entradas = l.iterator()
    }
    val nextEntry: ZipEntry? get() {
        if (!entradas.hasNext()) return null
        val e = entradas.next(); actual = null
        if (!e.isDirectory) try {
            val d = e.desde + 30 + u16(e.desde + 26) + u16(e.desde + 28); val b = a.copyOfRange(d, d + e.comprimido)
            actual = ByteArrayInputStream(if (e.metodo == 0) b else zip { InflaterSource(Buffer().write(b), Inflater(true)).buffer().readByteArray() })
        } catch (x: IndexOutOfBoundsException) { throw IOException("ZIP dañado") } catch (x: IllegalArgumentException) { throw IOException("ZIP dañado") }
        return e
    }
    override fun read() = actual?.read() ?: -1
    override fun read(b: ByteArray, desde: Int, n: Int) = actual?.read(b, desde, n) ?: -1
}

class ZipOutputStream(private val o: OutputStream) : OutputStream() {
    private class Hecha(val e: ZipEntry, val crc: Long)
    private var escrito = 0; private val hechas = ArrayList<Hecha>(); private var actual: ZipEntry? = null; private var datos = ByteArrayOutputStream()
    private fun Buffer.u16(v: Int) = writeShortLe(v)
    private fun Buffer.u32(v: Long) = writeIntLe(v.toInt())
    private fun saca(b: ByteArray) { o.write(b); escrito += b.size }
    fun putNextEntry(e: ZipEntry) { if (actual != null) closeEntry(); actual = e; datos = ByteArrayOutputStream() }
    override fun write(b: ByteArray, desde: Int, n: Int) = datos.write(b, desde, n)
    fun closeEntry() {
        val e = actual ?: return; actual = null; val d = datos.toByteArray(); val crc = crc32(d)
        val c = Buffer(); okio.DeflaterSink(c, Deflater(-1, true)).buffer().let { it.write(d); it.close() }
        val z = c.readByteArray(); val n = e.name.encodeToByteArray(); e.desde = escrito; e.comprimido = z.size; e.total = d.size
        saca(Buffer().apply { u32(0x04034b50); u16(20); u16(0x0800); u16(8); u16(0); u16(0x21); u32(crc); u32(z.size.toLong()); u32(d.size.toLong()); u16(n.size); u16(0); write(n) }.readByteArray()); saca(z)
        hechas += Hecha(e, crc)
    }
    override fun close() {
        closeEntry(); val ini = escrito
        for (h in hechas) { val n = h.e.name.encodeToByteArray(); saca(Buffer().apply { u32(0x02014b50); u16(20); u16(20); u16(0x0800); u16(8); u16(0); u16(0x21); u32(h.crc); u32(h.e.comprimido.toLong()); u32(h.e.total.toLong()); u16(n.size); u16(0); u16(0); u16(0); u16(0); u32(0); u32(h.e.desde.toLong()); write(n) }.readByteArray()) }
        val l = escrito - ini
        saca(Buffer().apply { u32(0x06054b50); u16(0); u16(0); u16(hechas.size); u16(hechas.size); u32(l.toLong()); u32(ini.toLong()); u16(0) }.readByteArray()); o.close()
    }
    private companion object {
        val TABLA = LongArray(256) { n -> var c = n.toLong(); repeat(8) { c = if (c and 1L != 0L) 0xEDB88320L xor (c shr 1) else c shr 1 }; c }
        fun crc32(b: ByteArray): Long { var c = 0xFFFFFFFFL; for (x in b) c = TABLA[((c xor x.toLong()) and 255).toInt()] xor (c shr 8); return c xor 0xFFFFFFFFL }
    }
}
