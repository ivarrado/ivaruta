@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER", "unused")
package java.io

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.buffer
import okio.use
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.posix.O_APPEND
import platform.posix.O_CREAT
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.fsync

open class IOException(m: String? = null, c: Throwable? = null) : Exception(m, c)
class FileNotFoundException(m: String? = null) : IOException(m)

private val fs get() = FileSystem.SYSTEM
private inline fun <T> io(f: () -> T): T = try { f() } catch (e: okio.IOException) { throw IOException(e.message, e) }

interface Closeable : AutoCloseable

class File(ruta: String) : Comparable<File> {
    val path: String = compat.App.alDia(ruta)
    constructor(padre: File, hijo: String) : this(padre.path.trimEnd('/') + "/" + hijo.trimStart('/'))
    constructor(padre: String, hijo: String) : this(File(padre), hijo)
    private val p get() = path.toPath()
    val name: String get() = path.trimEnd('/').substringAfterLast('/')
    val nameWithoutExtension: String get() = name.substringBeforeLast('.')
    val extension: String get() = name.substringAfterLast('.', "")
    val absolutePath: String get() = path
    val parentFile: File? get() = path.trimEnd('/').substringBeforeLast('/', "").ifEmpty { null }?.let { File(it) }
    fun exists() = fs.exists(p)
    val isDirectory: Boolean get() = fs.metadataOrNull(p)?.isDirectory == true
    val isFile: Boolean get() = fs.metadataOrNull(p)?.isRegularFile == true
    fun length(): Long = fs.metadataOrNull(p)?.size ?: 0L
    fun lastModified(): Long = fs.metadataOrNull(p)?.lastModifiedAtMillis ?: 0L
    fun setLastModified(ms: Long): Boolean = NSFileManager.defaultManager.setAttributes(mapOf<Any?, Any?>(NSFileModificationDate to NSDate.dateWithTimeIntervalSince1970(ms / 1000.0)), path, null)
    fun mkdirs(): Boolean = runCatching { fs.createDirectories(p); true }.getOrDefault(false)
    fun mkdir() = mkdirs()
    fun delete(): Boolean = runCatching { if (!fs.exists(p)) false else { fs.delete(p); true } }.getOrDefault(false)
    fun deleteRecursively(): Boolean = runCatching { fs.deleteRecursively(p); true }.getOrDefault(false)
    /** Como en Android, pisa el archivo de destino si ya estaba. */
    fun renameTo(o: File): Boolean = runCatching { fs.atomicMove(p, o.p); true }.getOrDefault(false)
    fun listFiles(): Array<File>? = fs.listOrNull(p)?.map { File(it.toString()) }?.toTypedArray()
    fun listFiles(f: (File) -> Boolean): Array<File>? = listFiles()?.filter(f)?.toTypedArray()
    fun list(): Array<String>? = listFiles()?.map { it.name }?.toTypedArray()
    fun resolve(s: String) = File(this, s)
    fun walkTopDown(): Sequence<File> = sequence { yield(this@File); if (isDirectory) listFiles()?.forEach { yieldAll(it.walkTopDown()) } }
    fun readBytes(): ByteArray = io { fs.source(p).buffer().use { it.readByteArray() } }
    fun readText(): String = io { fs.source(p).buffer().use { it.readUtf8() } }
    fun readLines(): List<String> = readText().lines()
    fun <T> useLines(f: (Sequence<String>) -> T): T = f(readText().removeSuffix("\n").lineSequence())
    fun writeBytes(b: ByteArray) = io { fs.sink(p).buffer().use { it.write(b) }; Unit }
    fun writeText(s: String) = writeBytes(s.encodeToByteArray())
    fun appendText(s: String) = io { fs.appendingSink(p).buffer().use { it.writeUtf8(s) }; Unit }
    fun copyTo(o: File, overwrite: Boolean = false): File { if (!overwrite && o.exists()) throw IOException("Ya existe"); o.parentFile?.mkdirs(); io { fs.copy(p, o.p) }; return o }
    fun inputStream(): InputStream = ByteArrayInputStream(readBytes())
    fun outputStream(): OutputStream = FileOutputStream(this)
    override fun compareTo(other: File) = path.compareTo(other.path)
    override fun equals(other: Any?) = other is File && other.path == path
    override fun hashCode() = path.hashCode()
    override fun toString() = path
}

abstract class InputStream : Closeable {
    abstract fun read(): Int
    open fun read(b: ByteArray, desde: Int, n: Int): Int {
        if (n == 0) return 0
        var i = 0; while (i < n) { val c = read(); if (c < 0) break; b[desde + i++] = c.toByte() }
        return if (i == 0) -1 else i
    }
    fun read(b: ByteArray) = read(b, 0, b.size)
    open fun readBytes(): ByteArray { val o = ByteArrayOutputStream(); val b = ByteArray(16 * 1024); while (true) { val n = read(b); if (n < 0) return o.toByteArray(); o.write(b, 0, n) } }
    override fun close() {}
}

open class ByteArrayInputStream(private val a: ByteArray, private var i: Int = 0, n: Int = a.size - i) : InputStream() {
    private val fin = i + n
    override fun read() = if (i < fin) a[i++].toInt() and 255 else -1
    override fun read(b: ByteArray, desde: Int, n: Int): Int { if (n == 0) return 0; val k = minOf(n, fin - i); if (k <= 0) return -1; a.copyInto(b, desde, i, i + k); i += k; return k }
    override fun readBytes(): ByteArray { val r = a.copyOfRange(i, fin); i = fin; return r }
    /** Bytes que quedan, sin gastarlos */
    internal fun resto() = a.copyOfRange(i, fin)
}

abstract class OutputStream : Closeable {
    abstract fun write(b: ByteArray, desde: Int, n: Int)
    fun write(b: ByteArray) = write(b, 0, b.size)
    fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
    open fun flush() {}
    override fun close() {}
    fun buffered() = this
}

class ByteArrayOutputStream(n: Int = 1024) : OutputStream() {
    private var a = ByteArray(maxOf(n, 16)); private var k = 0
    override fun write(b: ByteArray, desde: Int, n: Int) { if (k + n > a.size) a = a.copyOf(maxOf(a.size * 2, k + n)); b.copyInto(a, k, desde, desde + n); k += n }
    fun size() = k
    fun toByteArray(): ByteArray = a.copyOf(k)
    override fun toString() = a.decodeToString(0, k)
}

/** El archivo abierto. [sync] lo asegura en el disco, para que un apagón no se lleve lo último. */
class FileDescriptor internal constructor(internal val n: Int) { fun sync() { fsync(n) } }

class FileOutputStream(f: File, anade: Boolean = false) : OutputStream() {
    constructor(ruta: String) : this(File(ruta))
    val fd: FileDescriptor
    private var abierto = true
    init {
        val n = platform.posix.open(f.path, O_WRONLY or O_CREAT or (if (anade) O_APPEND else O_TRUNC), 420 /* rw-r--r-- */)
        if (n < 0) throw FileNotFoundException(f.path)
        fd = FileDescriptor(n)
    }
    override fun write(b: ByteArray, desde: Int, n: Int) {
        if (n == 0) return
        b.usePinned { p -> var i = 0; while (i < n) { val k = platform.posix.write(fd.n, p.addressOf(desde + i), (n - i).convert()); if (k <= 0) throw IOException("No se ha podido escribir"); i += k.toInt() } }
    }
    override fun close() { if (abierto) { abierto = false; platform.posix.close(fd.n) } }
}

/** Solo lectura: la app la usa para mirar cómo acaba el diario. */
class RandomAccessFile(f: File, @Suppress("UNUSED_PARAMETER") modo: String) : Closeable {
    private val h = io { fs.openReadOnly(f.path.toPath()) }; private var i = 0L
    fun seek(n: Long) { i = n }
    fun length() = h.size()
    fun read(): Int { val b = ByteArray(1); val n = h.read(i, b, 0, 1); if (n <= 0) return -1; i++; return b[0].toInt() and 255 }
    override fun close() = h.close()
}
