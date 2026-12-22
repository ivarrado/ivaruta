@file:Suppress("UNUSED_PARAMETER", "unused")
package org.osmdroid.tileprovider

import android.content.Context
import org.osmdroid.tileprovider.modules.MapTileModuleProviderBase
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver

/** De dónde salen las teselas de una capa: de internet y de lo guardado, o calculadas en el móvil. */
abstract class MapTileProviderBase(var tileSource: ITileSource, internal val propio: MapTileModuleProviderBase?) { fun setTileRequestCompleteHandler(h: Any?) {}; fun detach() {} }
class MapTileProviderBasic(c: Context, s: ITileSource) : MapTileProviderBase(s, null)
class MapTileProviderArray(s: ITileSource, r: SimpleRegisterReceiver, m: Array<MapTileModuleProviderBase>) : MapTileProviderBase(s, m.first())
