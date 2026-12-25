package com.iparsan.maprog

import android.app.NotificationManager
import android.app.job.JobScheduler
import androidx.test.core.app.ApplicationProvider
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.recording.Recorder
import com.iparsan.maprog.remote.RevisaVersion
import com.iparsan.maprog.remote.Versiones
import com.iparsan.maprog.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException

/** El aviso de que hay una versión nueva: cuándo sale, cuándo no, y que solo sale una vez. */
@RunWith(RobolectricTestRunner::class)
@Config(application = MaprogApp::class, sdk = [34])
class VersionesTest {
    private val app get() = ApplicationProvider.getApplicationContext<MaprogApp>()
    private val nm get() = app.getSystemService(NotificationManager::class.java)
    private val deVerdad = Versiones.pide
    private fun publica(v: String) { Versiones.pide = { _, _ -> """{"version":"$v","cambios":"Cosas nuevas","otra":1}""" } }
    private fun prefs() = app.getSharedPreferences("versiones", 0)

    @Before fun limpia() { prefs().edit().clear().commit(); Versiones.instalada = "2.3.0"; Ajustes.cambia { it.copy(avisarVersion = true) }; Recorder.reset(); nm.cancelAll(); Versiones.init(app) }
    @After fun deja() { Versiones.pide = deVerdad; Versiones.instalada = BuildConfig.VERSION_NAME }

    @Test fun `compara versiones por numeros y no por letras`() {
        assertTrue(Versiones.esMayor("2.10.0", "2.9.1")); assertTrue(Versiones.esMayor("2.3.1", "2.3")); assertTrue(Versiones.esMayor("3.0", "2.9.9"))
        assertFalse(Versiones.esMayor("2.3.0", "2.3")); assertFalse(Versiones.esMayor("2.2.9", "2.3.0")); assertFalse(Versiones.esMayor("2.3.0", "2.3.0-pruebas"))
        assertFalse(Versiones.esMayor("", "2.3.0")); assertFalse(Versiones.esMayor("build-47", "2.3.0"))
    }

    @Test fun `avisa una sola vez de cada version`() = runBlocking {
        publica("2.4.0"); assertTrue(Versiones.mira()); Versiones.avisa(app)
        val n = shadowOf(nm).allNotifications.single()
        assertEquals("Hay una versión nueva de Ivaruta", n.extras.getString("android.title")); assertTrue("2.4.0" in n.extras.getString("android.text")!!)
        assertEquals(MainActivity.ACTION_VERSION, shadowOf(n.contentIntent).savedIntent.action)
        nm.cancelAll(); Versiones.avisa(app); assertEquals(0, shadowOf(nm).allNotifications.size)
        publica("2.5.0"); assertTrue(Versiones.mira(ya = true)); Versiones.avisa(app); assertEquals(1, shadowOf(nm).allNotifications.size)
    }

    @Test fun `con la ultima puesta no dice nada`() = runBlocking {
        publica("2.3.0"); assertTrue(Versiones.mira()); Versiones.avisa(app)
        assertNull(Versiones.nueva.value); assertEquals(0, shadowOf(nm).allNotifications.size)
    }

    @Test fun `al actualizar se olvida del aviso`() = runBlocking {
        publica("2.4.0"); Versiones.mira(); Versiones.avisa(app); Versiones.init(app)
        assertEquals("2.4.0", Versiones.nueva.value?.version); assertEquals("Cosas nuevas", Versiones.nueva.value?.cambios)
        Versiones.instalada = "2.4.0"; Versiones.init(app)
        assertNull(Versiones.nueva.value); assertEquals(0, shadowOf(nm).allNotifications.size)
    }

    @Test fun `sin conexion conserva lo que sabia y lo vuelve a intentar`() = runBlocking {
        Versiones.pide = { _, _ -> throw IOException() }; assertFalse(Versiones.mira())
        Versiones.pide = { _, _ -> null }; assertFalse(Versiones.mira())
        publica("2.4.0"); assertTrue(Versiones.mira()); Versiones.pide = { _, _ -> throw IOException() }
        assertFalse(Versiones.mira(ya = true)); assertEquals("2.4.0", Versiones.nueva.value?.version)
    }

    @Test fun `no pregunta cada vez que se abre la app`() = runBlocking {
        var n = 0; Versiones.pide = { _, _ -> n++; """{"version":"2.3.0"}""" }
        repeat(3) { Versiones.mira() }; assertEquals(1, n)
        Versiones.mira(ya = true); assertEquals(2, n)
    }

    @Test fun `quitado en ajustes ni pregunta ni avisa`() = runBlocking {
        val js = app.getSystemService(JobScheduler::class.java)
        RevisaVersion.programa(app); assertEquals(1, js.allPendingJobs.size); assertTrue(js.allPendingJobs[0].isPersisted)
        var n = 0; Versiones.pide = { _, _ -> n++; """{"version":"2.4.0"}""" }
        Ajustes.cambia { it.copy(avisarVersion = false) }; RevisaVersion.programa(app)
        assertFalse(Versiones.mira()); Versiones.avisa(app)
        assertEquals(0, n); assertEquals(0, js.allPendingJobs.size); assertEquals(0, shadowOf(nm).allNotifications.size)
        assertTrue(Versiones.mira(ya = true)); assertEquals("2.4.0", Versiones.nueva.value?.version)
    }

    @Test fun `en el iPhone espera a que el archivo se pueda descargar`() {
        val ficha = """{"name":"Ivaruta","apps":[{"name":"Ivaruta","versions":[{"version":"2.4.0","buildVersion":"20","localizedDescription":"Más","downloadURL":"https://ejemplo/Ivaruta.ipa","size":3},{"version":"2.3.0","downloadURL":"https://ejemplo/v.ipa"}]}]}"""
        Versiones.pide = { u, _ -> if (u == Versiones.PARA_IPHONE) ficha else null }; assertNull(Versiones.publicada(iphone = true))
        var trozo: String? = null; Versiones.pide = { u, t -> if (u == Versiones.PARA_IPHONE) ficha else { trozo = t; "P" } }
        assertEquals("2.4.0", Versiones.publicada(iphone = true)?.version); assertEquals("bytes=0-0", trozo)
    }
}
