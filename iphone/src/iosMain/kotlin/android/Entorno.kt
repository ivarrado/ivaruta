package android.os
/** El iPhone no tiene una carpeta de descargas que puedan leer las apps: el archivo se elige a mano. */
object Environment { const val DIRECTORY_DOWNLOADS = "Descargas"; fun isExternalStorageManager() = false; fun getExternalStoragePublicDirectory(n: String) = java.io.File("/no/hay/$n") }
