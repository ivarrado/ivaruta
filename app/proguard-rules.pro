# R8 quita el código que no se usa: la app baja de unos 23 a unos 9 MB y abre antes.
# Las librerías traen sus propias reglas; aquí van solo las que faltan.

# El código es público: sin cambiar los nombres, los informes de errores se entienden tal cual.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Ktor busca su motor de red por reflexión
-keep class * implements io.ktor.client.HttpClientEngineContainer { *; }
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**

# El mapa de Google carga la mitad de su código desde los servicios de Google del móvil, que buscan estas clases
# por su cuenta: se dejan enteras. Ocupan poco y así no depende de qué versión de los servicios tenga cada uno.
-keep class com.google.android.gms.** { *; }
-keep interface com.google.android.gms.** { *; }
