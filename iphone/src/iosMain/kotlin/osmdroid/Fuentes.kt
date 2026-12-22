@file:Suppress("unused")
package org.osmdroid.tileprovider.tilesource

import org.osmdroid.util.MapTileIndex

interface ITileSource { fun name(): String; fun getMinimumZoomLevel(): Int; fun getMaximumZoomLevel(): Int }

abstract class OnlineTileSourceBase(private val nombre: String, private val zMin: Int, private val zMax: Int, val tamano: Int, val extension: String, private val bases: Array<String>, val copyright: String = "") : ITileSource {
    private var turno = 0
    val baseUrl: String get() = bases[(turno++).mod(bases.size)]
    override fun name() = nombre
    override fun getMinimumZoomLevel() = zMin
    override fun getMaximumZoomLevel() = zMax
    abstract fun getTileURLString(index: Long): String
    override fun toString() = nombre
}
open class XYTileSource(n: String, zMin: Int, zMax: Int, t: Int, ext: String, bases: Array<String>, c: String = "") : OnlineTileSourceBase(n, zMin, zMax, t, ext, bases, c) {
    override fun getTileURLString(index: Long) = baseUrl + MapTileIndex.getZoom(index) + "/" + MapTileIndex.getX(index) + "/" + MapTileIndex.getY(index) + extension
}
object TileSourceFactory {
    val MAPNIK = XYTileSource("Mapnik", 0, 19, 256, ".png", arrayOf("https://tile.openstreetmap.org/"), "© OpenStreetMap contributors")
    val OpenTopo = XYTileSource("OpenTopoMap", 0, 17, 256, ".png", arrayOf("https://a.tile.opentopomap.org/", "https://b.tile.opentopomap.org/", "https://c.tile.opentopomap.org/"), "© OpenTopoMap")
}
