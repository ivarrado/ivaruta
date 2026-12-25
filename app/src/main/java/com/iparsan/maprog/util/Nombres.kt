package com.iparsan.maprog.util

/** Nombre de una ruta listo para enseñar: título legible, matrícula y etapa por separado. */
data class NombreRuta(val titulo: String, val matricula: String? = null, val etapa: String? = null)

/**
 * Los senderos homologados llegan con nombres de archivo («GR-7. Etapa 75S. Pitres-Soportújar»).
 * Aquí se convierten en algo que se lee de un vistazo: «Pitres – Soportújar», «GR 7», «Etapa 75S».
 */
object Nombres {
    private val prefijo = Regex("""^\s*((?:GR|PR|SL)[\s-]*(?:[A-Z]{1,3}[\s-]*)?\d+(?:[.\s-]\d+)*[A-Z]?)\s*[.:]?\s*""", RegexOption.IGNORE_CASE)
    private val etapa = Regex("""^\s*(?:Etapa|Tramo|Variante)\s+[\w.]+\s*[.:]?\s+""", RegexOption.IGNORE_CASE)

    fun de(nombre: String, ref: String? = null): NombreRuta {
        var resto = nombre.trim()
        val m = prefijo.find(resto)
        val mat = (m?.groupValues?.get(1) ?: ref)?.let { matricula(it) }
        if (m != null) resto = resto.removeRange(m.range).trim()
        val e = etapa.find(resto)?.value?.trim()?.trimEnd('.', ':')
        if (e != null) resto = resto.removeRange(etapa.find(resto)!!.range).trim()
        resto = resto.trim('.', '-', ' ')
        if (resto.isEmpty()) return NombreRuta(e ?: mat ?: nombre, mat, null)
        if (mat != null) resto = trayecto(resto)
        return NombreRuta(resto, mat, e?.let { sinCeros(it) })
    }

    /** Qué es un sendero oficial según su matrícula: GR, PR o SL. Los Caminos de Santiago no llevan: su «matrícula» es el nombre del camino. */
    fun tipo(matricula: String?): String? = Regex("""^\s*(GR|PR|SL)(?=[\s\d-]|$)""", RegexOption.IGNORE_CASE).find(matricula.orEmpty())?.groupValues?.get(1)?.uppercase()

    /** «PR-A-084» → «PR-A 84». */
    fun matricula(s: String): String {
        val c = Regex("""^\s*(GR|PR|SL)[\s-]*(?:([A-Z]{1,3})[\s-]*)?0*(\d.*)$""", RegexOption.IGNORE_CASE).find(s.trim().substringBefore(". ")) ?: return s.trim()
        val (t, zona, num) = c.destructured
        val n = Regex("""^\d+(?:[.\s-]\d+)*[A-Z]?""", RegexOption.IGNORE_CASE).find(num)?.value ?: num
        return (if (zona.isEmpty()) t.uppercase() else "${t.uppercase()}-${zona.uppercase()}") + " " + n.replace('-', '.').trim()
    }

    /** «Pitres-Soportújar» → «Pitres – Soportújar»; «Benalúa-Benalúa» → «Circular de Benalúa». */
    private fun trayecto(s: String): String {
        val p = s.split(Regex("""\s*[-–]\s*""")).filter { it.isNotBlank() }
        if (p.size == 2 && p[0].equals(p[1], ignoreCase = true)) return "Circular de ${p[0]}"
        return if (p.size in 2..4 && p.all { it.length > 2 && it.first().isUpperCase() }) p.joinToString(" – ") else s
    }

    private fun sinCeros(e: String) = e.replace(Regex("""\b0+(\d)"""), "$1")

    /** Texto de búsqueda sin acentos ni mayúsculas. */
    fun normaliza(s: String): String =
        java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /** Palabras que se buscan, sin signos que rompan la consulta. */
    fun palabras(s: String): List<String> = s.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
        .let { l -> l.filter { it.lowercase() !in setOf("de", "del") }.ifEmpty { l } }.take(6) // «camino de santiago», «senda del oso»

    /**
     * Patrón que encuentra la palabra con o sin acentos: «lanjaron» también encuentra «Lanjarón».
     * En las consultas, «_» vale por cualquier letra.
     */
    fun patron(palabra: String): String =
        "%" + normaliza(palabra).map { if (it in "aeiou") '_' else it }.joinToString("") + "%"
}
