package com.iparsan.maprog.util

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.util.Locale

/** Lectura y escritura de archivos GPX 1.1 (el formato estándar de las apps de rutas y los GPS). */
object Gpx {

    data class Parsed(val name: String?, val description: String?, val points: List<TrackPt>, val waypoints: List<Wpt>, val activity: String? = null)

    /** Los caracteres de control no pueden ir en un XML: con uno solo, ninguna app abre el archivo. */
    private fun esc(s: String) = s.filter { it >= ' ' || it == '\n' || it == '\t' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun write(name: String, description: String, activity: String, points: List<TrackPt>, waypoints: List<Wpt>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<gpx version="1.1" creator="Ivaruta - https://ivaruta.app" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        sb.append("  <metadata><name>").append(esc(name)).append("</name>")
        if (description.isNotBlank()) sb.append("<desc>").append(esc(description)).append("</desc>")
        sb.append("</metadata>\n")
        for (w in waypoints) {
            sb.append("  <wpt lat=\"${w.lat}\" lon=\"${w.lon}\"><ele>${w.ele}</ele><name>")
                .append(esc(w.name)).append("</name>")
            if (w.description.isNotBlank()) sb.append("<desc>").append(esc(w.description)).append("</desc>")
            sb.append("<type>").append(esc(w.type)).append("</type></wpt>\n")
        }
        sb.append("  <trk><name>").append(esc(name)).append("</name><type>").append(esc(activity)).append("</type><trkseg>\n")
        for (p in points) {
            sb.append("    <trkpt lat=\"${p.lat}\" lon=\"${p.lon}\"><ele>${"%.1f".format(Locale.US, p.ele)}</ele>")
            if (p.time > 0) sb.append("<time>").append(Fmt.dateIso(p.time)).append("</time>")
            sb.append("</trkpt>\n")
        }
        sb.append("  </trkseg></trk>\n</gpx>\n")
        return sb.toString()
    }

    private fun parseTime(s: String): Long {
        val t = s.trim()
        // Casi todos los GPX traen «2026-12-21T10:15:30Z»; algunos, con décimas, con zona horaria o sin ella
        return runCatching { java.time.Instant.parse(t).toEpochMilli() }
            .recoverCatching { java.time.OffsetDateTime.parse(t).toInstant().toEpochMilli() }
            .recoverCatching { java.time.LocalDateTime.parse(t.replace(' ', 'T')).toInstant(java.time.ZoneOffset.UTC).toEpochMilli() }
            .getOrDefault(0L)
    }

    /** Lee tracks (trkpt), rutas (rtept) y waypoints (wpt) de un GPX. */
    fun parse(input: InputStream): Parsed {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)

        /** Muchas apps guardan la ruta dos veces, como «track» y como «ruta» de pocos puntos: si están las dos, vale el track. */
        class Linea { val p = ArrayList<TrackPt>(); var primeraEle = -1 /* índice del primer punto con altura */ }
        val track = Linea(); val plan = Linea()
        val wpts = mutableListOf<Wpt>()
        var tipo: String? = null
        var name: String? = null
        var desc: String? = null

        var curTag: String? = null
        var inPoint: String? = null
        var lat = 0.0; var lon = 0.0; var ele = 0.0; var conEle = false; var time = 0L; var sitio = false
        var pName = ""; var pDesc = ""; var pType = "generic"
        val stack = ArrayDeque<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':')
                    stack.addLast(tag)
                    curTag = tag
                    if (tag == "trkpt" || tag == "rtept" || tag == "wpt") {
                        inPoint = tag
                        val la = parser.getAttributeValue(null, "lat")?.trim()?.toDoubleOrNull(); val lo = parser.getAttributeValue(null, "lon")?.trim()?.toDoubleOrNull()
                        // Un punto sin coordenadas, o en el cero-cero del golfo de Guinea, es un fallo del aparato que lo grabó
                        sitio = la != null && lo != null && la in -90.0..90.0 && lo in -180.0..180.0 && (la != 0.0 || lo != 0.0)
                        lat = la ?: 0.0; lon = lo ?: 0.0
                        ele = 0.0; conEle = false; time = 0L; pName = ""; pDesc = ""; pType = "generic"
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text ?: ""
                    if (text.isNotBlank()) {
                        val parent = stack.getOrNull(stack.size - 2)
                        when {
                            inPoint != null && curTag == "ele" -> text.trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.let { ele = it; conEle = true }
                            inPoint != null && curTag == "time" -> time = parseTime(text)
                            inPoint == "wpt" && curTag == "name" -> pName = text.trim()
                            inPoint == "wpt" && curTag == "desc" -> pDesc = text.trim()
                            inPoint == "wpt" && curTag == "type" -> pType = text.trim().lowercase()
                            inPoint == null && curTag == "name" && name == null && (parent == "metadata" || parent == "trk" || parent == "rte") -> name = text.trim()
                            inPoint == null && curTag == "desc" && desc == null -> desc = text.trim()
                            inPoint == null && curTag == "type" && tipo == null && (parent == "trk" || parent == "rte") -> tipo = Activity.deGpx(text)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfter(':')
                    if (tag == inPoint) {
                        if (!sitio) { /* se descarta */ } else if (tag == "wpt") {
                            val known = WaypointTypes.all.any { it.first == pType }
                            wpts.add(Wpt(lat, lon, ele, pName.ifBlank { "Punto" }, if (known) pType else "generic", pDesc))
                        } else {
                            // Un punto sin altura hereda la anterior: con un 0 saldría un desnivel de miles de metros
                            val l = if (tag == "trkpt") track else plan
                            if (conEle && l.primeraEle < 0) l.primeraEle = l.p.size
                            l.p.add(TrackPt(lat, lon, if (conEle) ele else l.p.lastOrNull()?.ele ?: 0.0, time))
                        }
                        inPoint = null
                    }
                    if (stack.isNotEmpty()) stack.removeLast()
                    curTag = stack.lastOrNull()
                }
            }
            event = parser.next()
        }
        val l = if (track.p.size >= 2) track else plan
        if (l.primeraEle > 0) for (i in 0 until l.primeraEle) l.p[i] = l.p[i].copy(ele = l.p[l.primeraEle].ele)
        return Parsed(name, desc, l.p, wpts, tipo)
    }
}
