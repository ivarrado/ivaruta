package com.iparsan.maprog.ui.record

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iparsan.maprog.recording.RecState
import com.iparsan.maprog.remote.EnVivo
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.components.BotonPrincipal
import com.iparsan.maprog.util.Fmt
import kotlinx.coroutines.launch

/** Compartir con un enlace por dónde vas mientras grabas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HojaEnVivo(rec: RecState, onCerrar: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val v by EnVivo.estado.collectAsStateWithLifecycle(); var ocupado by remember { mutableStateOf(false) }
    fun manda(e: String) = ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Voy de ruta. Puedes ver por dónde ando aquí: $e"), "Enviar el enlace"))
    ModalBottomSheet(onCerrar) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding()) {
            val s = v
            Text(if (s == null) "Compartir dónde estoy" else "Compartiendo dónde estás", style = MaterialTheme.typography.headlineMedium)
            if (s == null) {
                Text("Quien tenga el enlace verá en un mapa por dónde vas, los kilómetros y la batería del móvil. No necesita la app ni una cuenta.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge)
                Text("Se apaga al terminar la grabación y se borra a las 6 horas. Donde no hay cobertura, se actualiza en cuanto vuelve.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BotonPrincipal({
                    ocupado = true
                    scope.launch {
                        try { val n = EnVivo.empieza(ctx.applicationContext, rec.follow?.name ?: "Mi ruta", rec.follow?.points.orEmpty()); launch { EnVivo.avanza(ctx.applicationContext, rec, ya = true) }; manda(n.enlace) }
                        catch (e: Exception) { Toast.makeText(ctx, if ("Inicia sesión" in e.message.orEmpty()) e.message else Social.explica(e), Toast.LENGTH_LONG).show() }
                        ocupado = false
                    }
                }, Modifier.fillMaxWidth().padding(vertical = 18.dp).height(54.dp), enabled = !ocupado) { Text("Crear el enlace") }
            } else {
                Text(if (s.fallo) "Sin cobertura ahora mismo. Se enviará en cuanto vuelva." else if (s.ultimo == 0L) "Enviando tu posición." else "Última posición enviada a las ${Fmt.horaCorta(s.ultimo)}.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge)
                BotonPrincipal({ manda(s.enlace) }, Modifier.fillMaxWidth().padding(top = 18.dp).height(54.dp)) { Text("Enviar el enlace otra vez") }
                TextButton({ scope.launch { EnVivo.termina(ctx.applicationContext); onCerrar() } }, Modifier.fillMaxWidth().padding(vertical = 10.dp)) { Text("Dejar de compartir") }
            }
        }
    }
}
