package java.util.zip
class ZipFile(f: java.io.File) : AutoCloseable { private val l = ZipInputStream(f.inputStream()).let { z -> generateSequence { z.nextEntry }.toList() }; fun size() = l.size; fun entries() = l; override fun close() {} }
