package org.osmdroid.config
/** Ajustes del mapa. El tamaño máximo de lo guardado lo usa [org.osmdroid.tileprovider.modules.SqlTileWriter]. */
class Configuration private constructor() {
    var userAgentValue = "Ivaruta"; var osmdroidBasePath: java.io.File? = null; var osmdroidTileCache: java.io.File? = null
    var tileFileSystemCacheMaxBytes = 1500L * 1024 * 1024; var tileFileSystemCacheTrimBytes = 1200L * 1024 * 1024
    companion object { private val uno = Configuration(); fun getInstance() = uno }
}
