package androidx.compose.ui.graphics
fun Path.asAndroidPath() = android.graphics.Path(asSkiaPath())
