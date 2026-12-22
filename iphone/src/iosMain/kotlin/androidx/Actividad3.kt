@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("FunctionName")
package androidx.activity.result.contract

import android.net.Uri
import compat.Abre
import compat.Permisos
import compat.enBytes
import java.io.File
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

abstract class ActivityResultContract<I, O> { internal abstract fun lanza(i: I, f: (O) -> Unit) }

object ActivityResultContracts {
    class RequestPermission : ActivityResultContract<String, Boolean>() { override fun lanza(i: String, f: (Boolean) -> Unit) = Permisos.pide(listOf(i)) { f(it[i] == true) } }
    class RequestMultiplePermissions : ActivityResultContract<Array<String>, Map<String, Boolean>>() { override fun lanza(i: Array<String>, f: (Map<String, Boolean>) -> Unit) = Permisos.pide(i.toList(), f) }
    class OpenDocument : ActivityResultContract<Array<String>, Uri?>() { override fun lanza(i: Array<String>, f: (Uri?) -> Unit) = Elige.archivos(false) { f(it.firstOrNull()) } }
    class OpenMultipleDocuments : ActivityResultContract<Array<String>, List<Uri>>() { override fun lanza(i: Array<String>, f: (List<Uri>) -> Unit) = Elige.archivos(true, f) }
    /** La cámara guarda la foto en el archivo que se le da. */
    class TakePicture : ActivityResultContract<Uri, Boolean>() { override fun lanza(i: Uri, f: (Boolean) -> Unit) = Elige.foto(File(i.path!!), f) }
}

private object Elige {
    /** iOS no guarda a quien escucha: hay que tenerlo aquí hasta que conteste */
    private var oye: Any? = null

    fun archivos(varios: Boolean, f: (List<Uri>) -> Unit) {
        val d = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) { oye = null; f(didPickDocumentsAtURLs.mapNotNull { (it as? NSURL)?.let { u -> Uri.de(u) } }) }
            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { oye = null; f(emptyList()) }
        }
        oye = d
        Abre.arriba()?.presentViewController(UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true).apply { allowsMultipleSelection = varios; delegate = d }, true, null)
    }

    fun foto(a: File, f: (Boolean) -> Unit) {
        val camara = UIImagePickerController.isSourceTypeAvailable(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera)
        val d = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
                oye = null; val i = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
                val ok = i != null && runCatching { a.parentFile?.mkdirs(); a.writeBytes(derecha(i, 2400.0)) }.isSuccess
                picker.dismissViewControllerAnimated(true) { f(ok) }
            }
            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) { oye = null; picker.dismissViewControllerAnimated(true) { f(false) } }
        }
        oye = d
        Abre.arriba()?.presentViewController(UIImagePickerController().apply { sourceType = if (camara) UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera else UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary; delegate = d }, true, null)
    }

    /** La foto girada como se hizo y sin los datos ocultos de la cámara. */
    private fun derecha(i: UIImage, lado: Double): ByteArray {
        val (w, h) = i.size.useContents { width to height }; val k = minOf(1.0, lado / maxOf(w, h))
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(w * k, h * k), true, 1.0); i.drawInRect(CGRectMake(0.0, 0.0, w * k, h * k))
        val r = UIGraphicsGetImageFromCurrentImageContext(); UIGraphicsEndImageContext()
        return UIImageJPEGRepresentation(r ?: i, 0.9)!!.enBytes()
    }
}
