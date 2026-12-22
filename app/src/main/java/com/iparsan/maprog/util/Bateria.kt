package com.iparsan.maprog.util

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import com.iparsan.maprog.BuildConfig

/** Permiso para que el ahorro de batería de Android no cierre la app a mitad de una grabación. */
object Bateria {
    fun exenta(ctx: Context): Boolean = ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true

    /** Abre la pregunta de Android. Donde no se puede (edición de Google Play), la ficha de la app en los ajustes del móvil. */
    @SuppressLint("BatteryLife")
    fun pide(ctx: Context) {
        val app = Uri.parse("package:" + ctx.packageName)
        val ficha = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
        val intentos = if (BuildConfig.FLAVOR == "web") listOf(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app), ficha) else listOf(ficha)
        for (i in intentos) if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}
