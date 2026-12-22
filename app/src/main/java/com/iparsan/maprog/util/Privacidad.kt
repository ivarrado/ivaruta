package com.iparsan.maprog.util

/** Lo que se quita de una ruta antes de publicarla. */
object Privacidad {
    /**
     * Oculta los primeros y los últimos [metros] del trazado para no enseñar dónde vives.
     * Si la ruta es muy corta no se recorta (se quedaría en nada) y devuelve null: hay que avisar.
     */
    fun recorta(points: List<TrackPt>, metros: Int): List<TrackPt>? {
        if (metros <= 0) return points
        val cum = TrackMath.cumulative(points)
        val total = cum.lastOrNull() ?: return null
        if (total < metros * 4) return null
        return points.filterIndexed { i, _ -> cum[i] >= metros && cum[i] <= total - metros }.takeIf { it.size >= 2 }
    }

    /** Las horas exactas de cada punto dirían cuándo no estás en casa: se publican sin ellas. */
    fun sinHoras(points: List<TrackPt>) = points.map { if (it.time == 0L) it else it.copy(time = 0L) }

    /** Los waypoints que caen en la zona oculta tampoco se publican. */
    fun waypointsVisibles(wpts: List<Wpt>, original: List<TrackPt>, metros: Int): List<Wpt> {
        if (metros <= 0 || original.isEmpty()) return wpts
        val s = original.first(); val e = original.last()
        return wpts.filter {
            TrackMath.distance(it.lat, it.lon, s.lat, s.lon) > metros && TrackMath.distance(it.lat, it.lon, e.lat, e.lon) > metros
        }
    }
}
