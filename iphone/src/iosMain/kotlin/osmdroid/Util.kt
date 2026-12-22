package org.osmdroid.util

import kotlin.math.max
import kotlin.math.min

data class GeoPoint(var latitude: Double, var longitude: Double)

class BoundingBox(val latNorth: Double, val lonEast: Double, val latSouth: Double, val lonWest: Double) {
    val centerLatitude get() = (latNorth + latSouth) / 2
    val centerLongitude get() = (lonEast + lonWest) / 2
    fun increaseByScale(k: Float): BoundingBox { val a = (latNorth - latSouth) / 2 * k; val b = (lonEast - lonWest) / 2 * k; return BoundingBox(min(85.05, centerLatitude + a), centerLongitude + b, max(-85.05, centerLatitude - a), centerLongitude - b) }
    companion object { fun fromGeoPoints(l: List<GeoPoint>) = BoundingBox(l.maxOf { it.latitude }, l.maxOf { it.longitude }, l.minOf { it.latitude }, l.minOf { it.longitude }) }
}

/** Número de cada tesela: nivel, columna y fila en un solo Long. */
object MapTileIndex {
    fun getTileIndex(z: Int, x: Int, y: Int): Long = (z.toLong() shl 58) or (x.toLong() shl 29) or y.toLong()
    fun getZoom(i: Long) = (i ushr 58).toInt()
    fun getX(i: Long) = ((i ushr 29) and MASCARA).toInt()
    fun getY(i: Long) = (i and MASCARA).toInt()
    private const val MASCARA = (1L shl 29) - 1
}
