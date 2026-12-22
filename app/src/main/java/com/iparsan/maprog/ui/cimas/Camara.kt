package com.iparsan.maprog.ui.cimas

import android.hardware.camera2.CameraCharacteristics
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.atan

/** Imagen de la cámara trasera a pantalla completa. Avisa de los grados que abarca a lo ancho, para casar los nombres con las montañas. */
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun CamaraDeFondo(modifier: Modifier, onCampo: (Double) -> Unit) {
    val ctx = LocalContext.current; val dueno = LocalLifecycleOwner.current
    val vista = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    DisposableEffect(dueno) {
        val futuro = ProcessCameraProvider.getInstance(ctx); var proveedor: ProcessCameraProvider? = null
        futuro.addListener({
            runCatching {
                val p = futuro.get(); proveedor = p; p.unbindAll()
                val previa = Preview.Builder().build().also { it.surfaceProvider = vista.surfaceProvider }
                val camara = p.bindToLifecycle(dueno, CameraSelector.DEFAULT_BACK_CAMERA, previa)
                val info = Camera2CameraInfo.from(camara.cameraInfo)
                val foco = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                val sensor = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val res = previa.resolutionInfo?.resolution
                if (foco != null && sensor != null && res != null && vista.width > 0) {
                    // El sensor está apaisado. La imagen llena la pantalla, así que de alto se ve entera y de ancho se recorta
                    val alto = sensor.width.toDouble(); val ancho = minOf(sensor.height.toDouble(), alto * res.height / res.width)
                    val recorte = alto * vista.width / vista.height
                    onCampo(Math.toDegrees(2 * atan(minOf(ancho, recorte) / 2 / foco)))
                }
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { runCatching { proveedor?.unbindAll() } }
    }
    AndroidView({ vista }, modifier)
}
