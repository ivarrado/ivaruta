package com.iparsan.maprog.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iparsan.maprog.R
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.recording.Tema

// ---- Colores de la marca ----
/** Color principal. También es el del trazado: el morado rojizo que usan los mapas de orientación porque no se confunde con nada del mapa. */
val Granada = Color(0xFFC21858)
val GranadaOscuro = Color(0xFF9A0F43)
/** Verde del pinsapo: fondos de marca y paneles de la grabación. */
val Pinsapo = Color(0xFF0F3D3A)
val PinsapoMedio = Color(0xFF1C5A55)
/** Amarillo de la retama: el sol del logo y los avisos. */
val Retama = Color(0xFFFFC42E)
val PositionBlue = Color(0xFF1A73E8)
/** Tu grabación sobre el mapa, distinta de la ruta que sigues. */
val TrackPropio = Color(0xFF0B7F78)

private val Light = lightColorScheme(
    primary = Granada, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9E3), onPrimaryContainer = Color(0xFF3F0018),
    secondary = PinsapoMedio, onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3E9E5), onSecondaryContainer = Color(0xFF0A2F2C),
    tertiary = Color(0xFF7A5700), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE7AE), onTertiaryContainer = Color(0xFF2A1D00),
    background = Color(0xFFFBFCFC), onBackground = Color(0xFF14211F),
    surface = Color(0xFFFBFCFC), onSurface = Color(0xFF14211F),
    surfaceVariant = Color(0xFFE6EDEB), onSurfaceVariant = Color(0xFF4C5F5C),
    surfaceTint = Color(0xFFFBFCFC),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF4F7F6), surfaceContainer = Color(0xFFEDF2F1),
    surfaceContainerHigh = Color(0xFFE6EDEB), surfaceContainerHighest = Color(0xFFDFE7E5),
    outline = Color(0xFF768986), outlineVariant = Color(0xFFCBD6D4),
    inverseSurface = Pinsapo, inverseOnSurface = Color.White, inversePrimary = Color(0xFFFF8FB3),
    error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF8FB3), onPrimary = Color(0xFF5E0028),
    primaryContainer = Color(0xFF8E0F42), onPrimaryContainer = Color(0xFFFFD9E3),
    secondary = Color(0xFF9BD0C9), onSecondary = Color(0xFF00372F),
    secondaryContainer = Color(0xFF1F4A46), onSecondaryContainer = Color(0xFFD3E9E5),
    tertiary = Color(0xFFFFCF5C), onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFF5B4300), onTertiaryContainer = Color(0xFFFFE7AE),
    background = Color(0xFF0C1716), onBackground = Color(0xFFE3ECEA),
    surface = Color(0xFF0C1716), onSurface = Color(0xFFE3ECEA),
    surfaceVariant = Color(0xFF273A37), onSurfaceVariant = Color(0xFFAFC0BD),
    surfaceTint = Color(0xFF0C1716),
    surfaceContainerLowest = Color(0xFF081110), surfaceContainerLow = Color(0xFF13211F), surfaceContainer = Color(0xFF182826),
    surfaceContainerHigh = Color(0xFF1F312E), surfaceContainerHighest = Color(0xFF273A37),
    outline = Color(0xFF859894), outlineVariant = Color(0xFF334744),
    inverseSurface = Color(0xFFE3ECEA), inverseOnSurface = Color(0xFF14211F), inversePrimary = Granada,
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410), errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
)

// ---- Letra ----
/** Barlow: nació de las señales de carretera. Se lee bien de lejos y con el móvil en la mano. */
val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal), Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold), Font(R.font.barlow_bold, FontWeight.Bold),
)
/** Para las cifras: caben más grandes en el mismo sitio. */
val BarlowCond = FontFamily(Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold), Font(R.font.barlow_condensed_bold, FontWeight.Bold))

private fun t(size: Int, line: Int, w: FontWeight, track: Double = 0.0) =
    TextStyle(fontFamily = Barlow, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = track.sp)

private val Letra = Typography(
    displayLarge = t(52, 54, FontWeight.Bold, -1.0), displayMedium = t(42, 45, FontWeight.Bold, -0.8), displaySmall = t(34, 38, FontWeight.Bold, -0.5),
    headlineLarge = t(30, 34, FontWeight.Bold, -0.4), headlineMedium = t(26, 30, FontWeight.Bold, -0.3), headlineSmall = t(22, 27, FontWeight.Bold, -0.2),
    titleLarge = t(20, 25, FontWeight.SemiBold), titleMedium = t(17, 22, FontWeight.SemiBold), titleSmall = t(15, 20, FontWeight.SemiBold),
    bodyLarge = t(17, 25, FontWeight.Normal), bodyMedium = t(15, 21, FontWeight.Normal), bodySmall = t(13, 18, FontWeight.Normal),
    labelLarge = t(15, 20, FontWeight.SemiBold), labelMedium = t(13, 17, FontWeight.Medium), labelSmall = t(12, 16, FontWeight.Medium),
)

/** Cifras grandes (distancia, desnivel, tiempo). */
fun cifra(size: Int) = TextStyle(fontFamily = BarlowCond, fontSize = size.sp, lineHeight = (size * 1.02).sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")

private val Formas = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun esOscuro(): Boolean {
    val a by Ajustes.estado.collectAsStateWithLifecycle()
    return when (a.tema) { Tema.SISTEMA -> isSystemInDarkTheme(); Tema.CLARO -> false; Tema.OSCURO -> true }
}

@Composable
fun IvarutaTheme(oscuro: Boolean = esOscuro(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (oscuro) Dark else Light, typography = Letra, shapes = Formas, content = content)
}
