package com.iparsan.maprog.recording

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.iparsan.maprog.ui.MainActivity
import com.iparsan.maprog.util.Fmt

/** Botón «Grabar ruta» para los ajustes rápidos de Android (los que salen al bajar la barra de arriba). */
class BotonRapido : TileService() {
    override fun onStartListening() {
        val s = Recorder.state.value
        qsTile?.apply {
            state = if (s.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = if (s.active) "Grabando" else "Grabar ruta"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) subtitle = if (s.active) Fmt.km(s.stats.distanceM) else null
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val i = Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_GRABAR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else @Suppress("DEPRECATION") startActivityAndCollapse(i)
    }
}
