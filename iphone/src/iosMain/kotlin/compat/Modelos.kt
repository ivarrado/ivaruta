package compat

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import kotlin.reflect.KClass

/** En Android los modelos de cada pantalla se crean solos por su clase; aquí hay que decir cómo. */
object Modelos { val fabrica = HashMap<KClass<*>, (Application) -> ViewModel>(); fun crea(c: KClass<*>): ViewModel = (fabrica[c] ?: error("Falta el modelo ${c.simpleName}"))(Application.actual) }
@Composable inline fun <reified T : ViewModel> viewModel(): T = androidx.lifecycle.viewmodel.compose.viewModel { Modelos.crea(T::class) as T }
