@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package compat

import android.Manifest
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType

object Permisos {
    private var avisos = false
    fun tiene(p: String): Boolean = when (p) {
        Manifest.permission.ACCESS_FINE_LOCATION -> Servicios.gps.exacta
        Manifest.permission.ACCESS_COARSE_LOCATION -> Servicios.gps.conPermiso
        Manifest.permission.CAMERA -> AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized
        Manifest.permission.POST_NOTIFICATIONS -> avisos
        else -> false
    }
    /** Los pide de uno en uno: iOS no deja enseñar dos preguntas a la vez. */
    fun pide(l: List<String>, f: (Map<String, Boolean>) -> Unit) {
        val cosas = l.map { if (it.startsWith("sitio")) "sitio" else it }.distinct().toMutableList()
        fun sigue() {
            when (cosas.removeFirstOrNull()) {
                null -> enPantalla { f(l.associateWith { tiene(it) }) }
                "sitio" -> Servicios.gps.pide { sigue() }
                Manifest.permission.CAMERA -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { enPantalla { sigue() } }
                Manifest.permission.POST_NOTIFICATIONS -> Avisos.pide { avisos = it; sigue() }
                else -> sigue()
            }
        }
        sigue()
    }
}
