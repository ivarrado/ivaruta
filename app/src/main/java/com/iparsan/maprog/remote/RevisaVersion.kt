package com.iparsan.maprog.remote

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.iparsan.maprog.recording.Ajustes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Mira si hay una versión nueva con la app cerrada, un par de veces al día y cuando hay conexión. (En el iPhone: iphone/…/ivaruta/Version.kt) */
class RevisaVersion : JobService() {
    private var tarea: Job? = null

    override fun onStartJob(p: JobParameters): Boolean {
        tarea = CoroutineScope(Dispatchers.Main).launch {
            val si = Versiones.mira()
            Versiones.avisa(this@RevisaVersion)
            jobFinished(p, !si && Ajustes.actual.avisarVersion)
        }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { tarea?.cancel(); return true }

    companion object {
        private const val ID = 7
        private const val CADA_MS = 12 * 3_600_000L

        /** Deja puesta la revisión, o la quita si el usuario no quiere avisos. */
        fun programa(ctx: Context) {
            val s = ctx.getSystemService(JobScheduler::class.java)
            if (!Ajustes.actual.avisarVersion) { s.cancel(ID); return }
            if (s.getPendingJob(ID) == null) s.schedule(
                JobInfo.Builder(ID, ComponentName(ctx, RevisaVersion::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(CADA_MS).setPersisted(true).build(),
            )
        }

        /** Descarga el APK con el navegador, que al terminar deja abrirlo e instalarlo encima. */
        fun actualiza(ctx: Context) = ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Versiones.APK)))
    }
}
