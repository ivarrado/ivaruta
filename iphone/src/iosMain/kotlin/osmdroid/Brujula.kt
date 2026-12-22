@file:Suppress("UNUSED_PARAMETER")
package org.osmdroid.views.overlay.compass
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
class InternalCompassOrientationProvider(c: android.content.Context)
/** Ninguna pantalla la usa ahora: la brújula de Ivaruta es el botón que sale con el mapa girado. */
class CompassOverlay(c: android.content.Context, p: InternalCompassOrientationProvider, m: MapView) : Overlay() { override fun pinta(c: org.jetbrains.skia.Canvas, m: MapView) {}; fun enableCompass() = true; fun disableCompass() {} }
