package com.iparsan.maprog.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.iparsan.maprog.remote.RemoteTrail
import com.iparsan.maprog.ui.theme.Pinsapo
import com.iparsan.maprog.util.Nombres

/**
 * De quién es cada ruta. Los colores de los senderos oficiales son los de sus marcas pintadas en el monte:
 * rojo los GR, amarillo los PR y verde los SL (con el blanco que llevan al lado). Los Caminos de Santiago, azul
 * con letras amarillas, como sus mojones.
 */
enum class TipoRuta(val etiqueta: String, val color: Color, val encima: Color = Color.White) {
    GR("GR", Color(0xFFD62828)),
    PR("PR", Color(0xFFFFC400), Pinsapo),
    SL("SL", Color(0xFF2B9A46)),
    CS("Camino", Color(0xFF1F5AB8), Color(0xFFFFD84A)),
    COMUNIDAD("Comunidad", Color(0xFF7A3FE0));

    /** Cómo se llama en el servidor (trail_kind) */
    val clave: String get() = if (this == COMUNIDAD) "USUARIO" else name

    companion object {
        /** Por la matrícula: «PR-A 84» es un PR. */
        fun de(matricula: String?): TipoRuta? = Nombres.tipo(matricula)?.let(::valueOf)
        fun de(r: RemoteTrail): TipoRuta = if (!r.official) COMUNIDAD else if (r.trailType == CS.name) CS else de(r.trailType) ?: de(r.ref) ?: de(r.name) ?: COMUNIDAD
    }
}

/** Qué significa cada color, para encima del mapa. Al tocar uno se ven solo esas rutas; [elegidos] vacío son todas. */
@Composable
fun LeyendaTipos(elegidos: Set<String>, modifier: Modifier = Modifier, onToca: (TipoRuta) -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 3.dp) {
        // Con la letra grande no caben las cinco: se deslizan
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TipoRuta.entries.forEach { t ->
                val si = elegidos.isEmpty() || t.clave in elegidos
                Row(Modifier.toggleable(t.clave in elegidos, role = Role.Checkbox) { onToca(t) }.heightIn(min = 40.dp).padding(horizontal = 7.dp).alpha(if (si) 1f else 0.38f), verticalAlignment = Alignment.CenterVertically) {
                    PuntoTipo(t)
                    Text(t.etiqueta, Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun PuntoTipo(t: TipoRuta, modifier: Modifier = Modifier.size(11.dp)) = Box(modifier.clip(CircleShape).background(t.color))
