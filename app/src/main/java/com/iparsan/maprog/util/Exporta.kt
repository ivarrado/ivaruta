package com.iparsan.maprog.util

import java.util.Locale

/** Otros formatos además de GPX: TCX (relojes y ciclocomputadores) y KML (Google Earth y mapas). */
object Exporta {
    private fun x(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun n(v: Double, d: Int = 1) = String.format(Locale.US, "%.${d}f", v)

    /**
     * Recorrido TCX con los giros y los puntos como avisos: los relojes Garmin, Coros o Suunto y los
     * ciclocomputadores los enseñan al llegar a cada uno.
     */
    fun tcx(nombre: String, puntos: List<TrackPt>, wpts: List<Wpt>, segundos: Long): String {
        val ac = TrackMath.cumulative(puntos); val total = ac.lastOrNull() ?: 0.0
        val base = java.time.Instant.parse("2026-01-01T08:00:00Z")
        fun hora(m: Double) = base.plusSeconds(if (total > 0) (segundos * m / total).toLong() else 0).toString()
        val sb = StringBuilder("""<?xml version="1.0" encoding="UTF-8"?>
<TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2"><Courses><Course><Name>${x(nombre.take(15))}</Name>
<Lap><TotalTimeSeconds>$segundos</TotalTimeSeconds><DistanceMeters>${n(total)}</DistanceMeters><Intensity>Active</Intensity></Lap><Track>
""")
        puntos.forEachIndexed { i, p ->
            sb.append("<Trackpoint><Time>${hora(ac[i])}</Time><Position><LatitudeDegrees>${p.lat}</LatitudeDegrees><LongitudeDegrees>${p.lon}</LongitudeDegrees></Position><AltitudeMeters>${n(p.ele)}</AltitudeMeters><DistanceMeters>${n(ac[i])}</DistanceMeters></Trackpoint>\n")
        }
        sb.append("</Track>\n")
        data class C(val m: Double, val lat: Double, val lon: Double, val nombre: String, val tipo: String, val nota: String)
        val avisos = Giros.de(puntos).map { C(it.metros, it.lat, it.lon, if (it.grados > 0) "Derecha" else "Izquierda", if (it.grados > 0) "Right" else "Left", it.texto) } +
            wpts.mapNotNull { w ->
                val (i, d) = puntos.indices.map { it to TrackMath.distance(puntos[it].lat, puntos[it].lon, w.lat, w.lon) }.minByOrNull { it.second } ?: return@mapNotNull null
                if (d > 300) null else C(ac[i], puntos[i].lat, puntos[i].lon, w.name.take(10), when (w.type) { "summit" -> "Summit"; "fountain", "water" -> "Water"; "danger" -> "Danger"; else -> "Generic" }, w.name)
            }
        for (c in avisos.sortedBy { it.m }) sb.append("<CoursePoint><Name>${x(c.nombre)}</Name><Time>${hora(c.m)}</Time><Position><LatitudeDegrees>${c.lat}</LatitudeDegrees><LongitudeDegrees>${c.lon}</LongitudeDegrees></Position><PointType>${c.tipo}</PointType><Notes>${x(c.nota)}</Notes></CoursePoint>\n")
        return sb.append("</Course></Courses></TrainingCenterDatabase>\n").toString()
    }

    fun kml(nombre: String, descripcion: String, puntos: List<TrackPt>, wpts: List<Wpt>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document><name>${x(nombre)}</name><description>${x(descripcion)}</description>")
        append("<Style id=\"r\"><LineStyle><color>ff5818c2</color><width>5</width></LineStyle></Style>\n")
        for (w in wpts) append("<Placemark><name>${x(w.name)}</name><description>${x(w.description)}</description><Point><coordinates>${w.lon},${w.lat},${n(w.ele)}</coordinates></Point></Placemark>\n")
        append("<Placemark><name>${x(nombre)}</name><styleUrl>#r</styleUrl><LineString><tessellate>1</tessellate><coordinates>")
        puntos.joinTo(this, " ") { "${it.lon},${it.lat},${n(it.ele)}" }
        append("</coordinates></LineString></Placemark>\n</Document></kml>\n")
    }
}
