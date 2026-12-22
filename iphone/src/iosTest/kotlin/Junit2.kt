package org.junit.rules
import java.io.File
class TemporaryFolder { private var n = 0; val root: File by lazy { newFolder() }; fun newFolder() = File(platform.Foundation.NSTemporaryDirectory() + "pruebas_${kotlin.random.Random.nextInt(1 shl 30)}_${n++}").also { it.mkdirs() } }
