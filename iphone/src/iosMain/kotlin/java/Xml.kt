package org.xmlpull.v1

import java.io.InputStream

class XmlPullParserException(m: String) : Exception(m)

/** Lector de XML paso a paso, como el de Android. Lo justo para los GPX: etiquetas, atributos, textos, CDATA y entidades. */
class XmlPullParser {
    private var s = ""; private var i = 0
    private val abiertas = ArrayList<String>(); private var cierra = false
    private var at: Map<String, String> = emptyMap()
    var eventType = START_DOCUMENT; private set
    var name: String = ""; private set
    var text: String? = null; private set
    fun setFeature(f: String, v: Boolean) {}
    fun setInput(e: InputStream, cs: String?) {
        val b = e.readBytes()
        s = when {
            b.size > 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte() -> CharArray((b.size - 2) / 2) { k -> ((b[2 + 2 * k].toInt() and 255) or (b[3 + 2 * k].toInt() and 255 shl 8)).toChar() }.concatToString()
            b.size > 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte() -> CharArray((b.size - 2) / 2) { k -> ((b[3 + 2 * k].toInt() and 255) or (b[2 + 2 * k].toInt() and 255 shl 8)).toChar() }.concatToString()
            else -> { val cab = b.decodeToString(0, minOf(b.size, 120)).lowercase(); if ("iso-8859" in cab || "windows-1252" in cab) CharArray(b.size) { (b[it].toInt() and 255).toChar() }.concatToString() else b.decodeToString().removePrefix("\uFEFF") }
        }
        i = 0; eventType = START_DOCUMENT; abiertas.clear(); cierra = false
        if ('<' !in s) throw XmlPullParserException("No es un XML")
    }
    fun getAttributeValue(ns: String?, n: String): String? = at[n]
    private fun mal(m: String): Nothing = throw XmlPullParserException(m)
    private fun hasta(f: String): Int = s.indexOf(f, i).also { if (it < 0) mal("XML cortado") }

    fun next(): Int { eventType = paso(); return eventType }
    private fun paso(): Int {
        if (cierra) { cierra = false; name = abiertas.removeAt(abiertas.size - 1); at = emptyMap(); return END_TAG }
        val t = StringBuilder()
        while (true) {
            if (i >= s.length) { if (abiertas.isNotEmpty()) mal("XML cortado"); return END_DOCUMENT }
            if (s[i] != '<') { val f = s.indexOf('<', i).let { if (it < 0) s.length else it }; t.append(entidades(s.substring(i, f))); i = f; continue }
            when {
                s.startsWith("<!--", i) -> { i = hasta("-->") + 3; continue }
                s.startsWith("<![CDATA[", i) -> { val f = hasta("]]>"); t.append(s, i + 9, f); i = f + 3; continue }
                s.startsWith("<?", i) -> { i = hasta("?>") + 2; continue }
                s.startsWith("<!", i) -> { i = hasta(">") + 1; continue }
            }
            if (t.isNotEmpty() && abiertas.isNotEmpty()) { text = t.toString(); return TEXT }
            t.clear()
            if (s.startsWith("</", i)) {
                val f = hasta(">"); name = s.substring(i + 2, f).trim(); i = f + 1
                if (abiertas.isEmpty() || abiertas.removeAt(abiertas.size - 1) != name) mal("Etiqueta mal cerrada: $name"); at = emptyMap(); return END_TAG
            }
            return abre()
        }
    }
    private fun abre(): Int {
        i++; val a = i; while (i < s.length && !s[i].isWhitespace() && s[i] != '>' && s[i] != '/') i++
        name = s.substring(a, i); if (name.isEmpty()) mal("Etiqueta sin nombre"); val m = HashMap<String, String>()
        while (true) {
            while (i < s.length && s[i].isWhitespace()) i++
            if (i >= s.length) mal("XML cortado")
            if (s[i] == '>') { i++; break }
            if (s[i] == '/') { i++; if (i >= s.length || s[i] != '>') mal("Etiqueta mal cerrada"); i++; cierra = true; break }
            val k = i; while (i < s.length && s[i] != '=' && !s[i].isWhitespace() && s[i] != '>') i++; val n = s.substring(k, i)
            while (i < s.length && s[i].isWhitespace()) i++
            if (i >= s.length || s[i] != '=') mal("Atributo sin valor"); i++; while (i < s.length && s[i].isWhitespace()) i++
            if (i >= s.length) mal("XML cortado"); val q = s[i]; if (q != '"' && q != '\'') mal("Atributo sin comillas")
            val f = s.indexOf(q, i + 1); if (f < 0) mal("XML cortado"); m[n] = entidades(s.substring(i + 1, f)); i = f + 1
        }
        at = m; abiertas += name; return START_TAG
    }
    private fun entidades(t: String): String {
        if ('&' !in t) return t
        return ENTIDAD.replace(t) { m -> val e = m.groupValues[1]; when (e) { "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; "nbsp" -> "\u00A0"
            else -> { val c = if (e.startsWith("#x") || e.startsWith("#X")) e.drop(2).toIntOrNull(16) else if (e.startsWith("#")) e.drop(1).toIntOrNull() else null
                when { c == null -> m.value; c < 0x10000 -> c.toChar().toString(); else -> { val k = c - 0x10000; charArrayOf((0xD800 + (k shr 10)).toChar(), (0xDC00 + (k and 0x3FF)).toChar()).concatToString() } } } } }
    }
    companion object {
        const val START_DOCUMENT = 0; const val END_DOCUMENT = 1; const val START_TAG = 2; const val END_TAG = 3; const val TEXT = 4
        const val FEATURE_PROCESS_NAMESPACES = "ns"
        private val ENTIDAD = Regex("&(#?[a-zA-Z0-9]+);")
    }
}
