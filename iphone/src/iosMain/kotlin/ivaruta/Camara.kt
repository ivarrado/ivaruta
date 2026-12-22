@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.iparsan.maprog.ui.cimas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import compat.IO
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.min
import kotlin.math.tan
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPresetHigh
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.CoreGraphics.CGRectMake
import platform.CoreMedia.CMVideoFormatDescriptionGetDimensions
import platform.QuartzCore.CATransaction
import platform.UIKit.UIView

private class VistaCamara(private val s: AVCaptureSession, private val alMedir: (Double, Double) -> Unit) : UIView(CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    private val capa = AVCaptureVideoPreviewLayer(session = s).also { it.videoGravity = AVLayerVideoGravityResizeAspectFill; layer.addSublayer(it) }
    override fun layoutSubviews() { super.layoutSubviews(); CATransaction.begin(); CATransaction.setDisableActions(true); capa.setFrame(bounds); CATransaction.commit(); bounds.useContents { if (size.width > 0) alMedir(size.width, size.height) } }
}

/** Imagen de la cámara trasera a pantalla completa. Avisa de los grados que abarca a lo ancho, para casar los nombres con las montañas. */
@Composable
fun CamaraDeFondo(modifier: Modifier, onCampo: (Double) -> Unit) {
    val s = remember { AVCaptureSession().apply { sessionPreset = AVCaptureSessionPresetHigh } }
    val d = remember { AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)?.also { d -> (AVCaptureDeviceInput.deviceInputWithDevice(d, null))?.let { if (s.canAddInput(it)) s.addInput(it) } } }
    DisposableEffect(Unit) {
        val a = CoroutineScope(Dispatchers.IO); a.launch { s.startRunning() }
        onDispose { a.launch { s.stopRunning() } }
    }
    UIKitView(factory = {
        VistaCamara(s) { w, h ->
            val f = d?.activeFormat ?: return@VistaCamara
            // El campo que da iOS es el del lado largo de la imagen, que con el móvil de pie es el alto y se ve entero
            val largo = tan(f.videoFieldOfView / 2.0 / 180 * PI); val prop = CMVideoFormatDescriptionGetDimensions(f.formatDescription).useContents { height.toDouble() / width }
            onCampo(2 * atan(largo * min(w / h, prop)) * 180 / PI)
        }
    }, modifier = modifier)
}
