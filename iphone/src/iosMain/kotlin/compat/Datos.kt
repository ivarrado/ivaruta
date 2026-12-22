@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
package compat

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy

fun ByteArray.nsData(): NSData = memScoped { NSData.create(bytes = allocArrayOf(this@nsData), length = size.convert()) }
fun NSData.enBytes(): ByteArray { val n = length.toInt(); if (n == 0) return ByteArray(0); return ByteArray(n).also { b -> b.usePinned { memcpy(it.addressOf(0), bytes, length) } } }

/** Ruta de un archivo que va dentro de la app: los mismos «assets» y «res» que lleva la de Android. */
internal var raizDePruebas: String? = null
fun rutaDentro(carpeta: String, nombre: String): String = (raizDePruebas ?: NSBundle.mainBundle.resourcePath) + "/" + carpeta + "/" + nombre

/** Lo que tiene que pasar en el hilo de la pantalla. */
fun enPantalla(f: () -> Unit) { if (platform.Foundation.NSThread.isMainThread) f() else platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { f() } }
fun luego(ms: Long, f: () -> Unit) = platform.darwin.dispatch_after(platform.darwin.dispatch_time(platform.darwin.DISPATCH_TIME_NOW, ms * 1_000_000), platform.darwin.dispatch_get_main_queue()) { f() }
