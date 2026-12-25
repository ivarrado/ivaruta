package com.iparsan.maprog.ui.components

import android.graphics.Matrix
import android.graphics.Path
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import com.iparsan.maprog.util.Activity

/** No hay icono de caballo en Material: una herradura. */
private val herradura: ImageVector by lazy {
    ImageVector.Builder("herradura", 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString("M12 2a8 8 0 0 0-8 8c0 4 1.4 7.600 3 11.500h4.200l-1.200-3.500c-1.300-2.800-2-5.300-2-8a4 4 0 0 1 8 0c0 2.700-.7 5.200-2 8l-1.200 3.500H17c1.600-3.900 3-7.500 3-11.500a8 8 0 0 0-8-8z").toNodes(),
        fill = SolidColor(Color.Black),
    ).build()
}

/** Icono de cada actividad. */
fun Activity.icono(): ImageVector = when (this) {
    Activity.HIKING -> Icons.Filled.Hiking
    Activity.TREKKING -> Icons.Filled.Backpack
    Activity.RUNNING -> Icons.AutoMirrored.Filled.DirectionsRun
    Activity.TRAIL_RUNNING -> Icons.Filled.Landscape
    Activity.MTB -> Icons.Filled.PedalBike
    Activity.ROAD_BIKE -> Icons.AutoMirrored.Filled.DirectionsBike
    Activity.WALKING -> Icons.AutoMirrored.Filled.DirectionsWalk
    Activity.MOUNTAINEERING -> Icons.Filled.Terrain
    Activity.SKI -> Icons.Filled.DownhillSkiing
    Activity.SNOWSHOE -> Icons.Filled.Snowshoeing
    Activity.KAYAK -> Icons.Filled.Kayaking
    Activity.HORSE -> herradura
    Activity.CAR -> Icons.Filled.DirectionsCar
    Activity.MOTO -> Icons.Filled.TwoWheeler
    Activity.BARCO -> Icons.Filled.DirectionsBoat
}

/** Icono de cada tipo de waypoint. */
fun iconoWaypoint(tipo: String): ImageVector = when (tipo) {
    "summit" -> Icons.Filled.Terrain
    "pass" -> Icons.Filled.Landscape
    "viewpoint" -> Icons.Filled.Visibility
    "fountain" -> Icons.Filled.WaterDrop
    "intersection" -> Icons.Filled.CallSplit
    "bridge" -> Icons.Filled.Deck
    "river" -> Icons.Filled.Waves
    "lake" -> Icons.Filled.Water
    "waterfall" -> Icons.Filled.Shower
    "shelter" -> Icons.Filled.Cabin
    "parking" -> Icons.Filled.LocalParking
    "picnic" -> Icons.Filled.OutdoorGrill
    "camping" -> Icons.Filled.Cabin
    "cave" -> Icons.Filled.Terrain
    "monument" -> Icons.Filled.AccountBalance
    "danger" -> Icons.Filled.Warning
    "photo" -> Icons.Filled.PhotoCamera
    else -> Icons.Filled.Place
}

/** El dibujo de un icono como trazado de Android, para pintarlo en los marcadores del mapa. */
fun ImageVector.trazado(lado: Float): Path {
    val out = Path()
    fun rec(g: VectorGroup) {
        for (n in g) when (n) {
            is VectorPath -> out.addPath(PathParser().addPathNodes(n.pathData).toPath().asAndroidPath())
            is VectorGroup -> rec(n)
        }
    }
    rec(root)
    out.transform(Matrix().apply { setScale(lado / viewportWidth, lado / viewportHeight) })
    return out
}
