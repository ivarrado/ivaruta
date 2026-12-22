package com.iparsan.maprog.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File

object Fotos {
    /**
     * Deja la foto lista para publicarla: derecha, a unos 1600 px y sin los datos ocultos que guarda la cámara
     * (dónde y cuándo se hizo, modelo de móvil). Al volver a comprimirla desaparecen todos.
     */
    fun prepara(file: File, lado: Int = 1600): ByteArray {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / (sample * 2) >= lado) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("No se puede leer la foto ${file.name}")
        val giro = when (runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val escala = minOf(1f, lado.toFloat() / maxOf(bmp.width, bmp.height))
        val m = Matrix().apply { postScale(escala, escala); postRotate(giro) }
        val lista = if (giro == 0f && escala == 1f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        return ByteArrayOutputStream().also { lista.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
    }
}
