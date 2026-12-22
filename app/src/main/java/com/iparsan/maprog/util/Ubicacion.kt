package com.iparsan.maprog.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

object Ubicacion {
    fun precisa(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun alguna(ctx: Context) = precisa(ctx) || ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun encendida(ctx: Context): Boolean = androidx.core.location.LocationManagerCompat.isLocationEnabled(ctx.getSystemService(LocationManager::class.java))

    /** La última posición conocida, si es de hace menos de diez minutos; si no, pide una (como mucho 8 segundos) y, si no llega, se queda con la vieja. */
    @SuppressLint("MissingPermission")
    suspend fun actual(ctx: Context): Location? {
        if (!alguna(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val proveedores = lm.getProviders(true)
        val ultima = proveedores.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (ultima != null && System.currentTimeMillis() - ultima.time < 600_000) return ultima
        val p = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { it in proveedores } ?: return ultima
        return withTimeoutOrNull(8000) {
            suspendCancellableCoroutine { c ->
                val l = object : LocationListener {
                    override fun onLocationChanged(loc: Location) { lm.removeUpdates(this); if (c.isActive) c.resume(loc) }
                    @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                try { lm.requestLocationUpdates(p, 0L, 0f, l, Looper.getMainLooper()) } catch (_: Exception) { if (c.isActive) c.resume(null) }
                c.invokeOnCancellation { lm.removeUpdates(l) }
            }
        } ?: ultima
    }
}
