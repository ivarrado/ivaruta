package com.iparsan.maprog

import compat.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.*

/** Lo que solo existe en el iPhone: que la capa que hace de Android se porte como Android. */
class TraduccionTest {
    private val es = Locale("es", "ES")

    @Test fun formatosComoLosDeJava() {
        assertEquals("12,3 km", String.format(es, "%.1f km", 12.34)); assertEquals("0,3", String.format(es, "%.1f", 0.25)); assertEquals("1.234 m", String.format(es, "%,d m", 1234)); assertEquals("-1.234.567", String.format(es, "%,d", -1234567))
        assertEquals("1:05:09", String.format(es, "%d:%02d:%02d", 1L, 5L, 9L)); assertEquals("04,1″", String.format(es, "%04.1f″", 4.06)); assertEquals("41.123457", String.format(Locale.US, "%.6f", 41.1234567))
        assertEquals("50%", String.format(Locale.US, "%d%%", 50)); assertEquals("10.0", "%.1f".format(Locale.US, 9.96)); assertEquals("0", String.format(Locale.US, "%.0f", 0.4)); assertEquals("30S  100", String.format(Locale.US, "%d%c  %.0f", 30, 'S', 99.6))
        assertEquals("0.000012", String.format(Locale.US, "%.6f", 1.2e-5)); assertEquals("123456789012.0", String.format(Locale.US, "%.1f", 123456789012.0))
    }
    @Test fun fechasEnEspanol() {
        assertEquals("22 dic 2026", com.iparsan.maprog.util.Fmt.date(1_797_940_800_000).replace(".", "")); assertEquals("2026-12-22T12:00:00Z", com.iparsan.maprog.util.Fmt.dateIso(1_797_940_800_123))
        assertEquals("martes", java.time.LocalDate.parse("2026-12-22").dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, es))
    }
    @Test fun unZipSeEscribeYSeLee() {
        val o = ByteArrayOutputStream(); ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("Año.gpx")); z.write("hola ".repeat(500).encodeToByteArray()); z.closeEntry(); z.putNextEntry(ZipEntry("b.txt")); z.write(byteArrayOf(1, 2, 3)); z.closeEntry() }
        val f = File(platform.Foundation.NSTemporaryDirectory(), "p.zip"); f.writeBytes(o.toByteArray())
        val z = ZipInputStream(ByteArrayInputStream(f.readBytes())); assertEquals("Año.gpx", z.nextEntry?.name); assertEquals(2500, z.readBytes().size); assertEquals("b.txt", z.nextEntry?.name); assertContentEquals(byteArrayOf(1, 2, 3), z.readBytes()); assertNull(z.nextEntry)
    }
    @Test fun preferenciasDeTodosLosTipos() {
        val a = android.content.SharedPreferences.de("prueba${kotlin.random.Random.nextInt()}")
        a.edit().putString("s", "a\u0001b").putInt("i", 3).putLong("l", 5_000_000_000).putBoolean("b", true).putStringSet("c", setOf("x", "", "y z")).apply()
        assertEquals("a\u0001b", a.getString("s", null)); assertEquals(3, a.getInt("i", 0)); assertEquals(5_000_000_000, a.getLong("l", 0)); assertTrue(a.getBoolean("b", false)); assertEquals(setOf("x", "", "y z"), a.getStringSet("c", null)); assertEquals(0, a.getInt("s", 0))
        a.edit().remove("i").apply(); assertEquals(9, a.getInt("i", 9)); a.edit().clear().apply(); assertTrue(a.all.isEmpty())
    }
    @Test fun direcciones() {
        val u = android.net.Uri.parse("https://ivaruta.app/ruta/?id=abc%20d&x=1#z"); assertEquals("https", u.scheme); assertEquals("ivaruta.app", u.host); assertEquals("/ruta/", u.path); assertEquals("abc d", u.getQueryParameter("id"))
        val f = android.net.Uri.fromFile(File("/tmp/Año nuevo.gpx")); assertEquals("file", f.scheme); assertEquals("/tmp/Año nuevo.gpx", f.path); assertEquals("Año nuevo.gpx", f.lastPathSegment); assertEquals("a%2Fb%20%C3%B1", android.net.Uri.encode("a/b ñ"))
    }
    @Test fun imagenesPixelAPixel() {
        val px = IntArray(256 * 256) { 0xFF000000.toInt() or (it * 7919 and 0xFFFFFF) }; val b = android.graphics.Bitmap.createBitmap(px, 256, 256, android.graphics.Bitmap.Config.ARGB_8888)
        val o = ByteArrayOutputStream(); assertTrue(b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o)); val c = android.graphics.BitmapFactory.decodeByteArray(o.toByteArray(), 0, o.size())!!; val q = IntArray(256 * 256); c.getPixels(q, 0, 256, 0, 0, 256, 256); assertContentEquals(px, q)
        val j = ByteArrayOutputStream(); assertTrue(b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, j)); assertTrue(j.size() > 1000)
        val g = android.graphics.Bitmap.createBitmap(b, 0, 0, 256, 256, android.graphics.Matrix().apply { postScale(0.5f, 0.25f); postRotate(90f) }, true); assertEquals(64 to 128, g.width to g.height)
    }
    @Test fun tcxYKmlSonXmlValido() {
        val p = (0..60).map { com.iparsan.maprog.util.TrackPt(37.0 + it / 5000.0, -3.3 + if (it > 30) (it - 30) / 5000.0 else 0.0, 1000.0 + it) }; val w = listOf(com.iparsan.maprog.util.Wpt(37.001, -3.3, name = "Fuente & «pilar»", type = "fountain"))
        for (t in listOf(com.iparsan.maprog.util.Exporta.tcx("Ruta <1>", p, w, 3600), com.iparsan.maprog.util.Exporta.kml("Ruta <1>", "a & b", p, w))) { val x = android.util.Xml.newPullParser(); x.setInput(ByteArrayInputStream(t.encodeToByteArray()), null); var n = 0; while (x.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) n++; assertTrue(n > 20) }
        assertFails { val x = android.util.Xml.newPullParser(); x.setInput(ByteArrayInputStream("<gpx><a></gpx>".encodeToByteArray()), null); while (x.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) Unit }
    }
    @Test fun unaPreguntaALaRedDeVerdad() {
        val r = okhttp3.OkHttpClient.Builder().build().newCall(okhttp3.Request.Builder().url("https://www.ign.es/wmts/mapa-raster?service=WMTS&request=GetTile&version=1.0.0&layer=MTN&style=default&tilematrixset=GoogleMapsCompatible&format=image/jpeg&TileMatrix=14&TileCol=8039&TileRow=6356").build()).execute()
        assertEquals(200, r.code); assertNotNull(android.graphics.BitmapFactory.decodeByteArray(r.body!!.bytes(), 0, r.body!!.bytes().size))
    }
    @Test fun pdfConDosHojas() {
        val d = android.graphics.pdf.PdfDocument(); for (i in 1..2) { val h = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, i).create()); h.canvas.drawText("Hoja $i", 40f, 80f, android.graphics.Paint(1).apply { textSize = 30f }); d.finishPage(h) }
        val o = ByteArrayOutputStream(); d.writeTo(o); val t = o.toByteArray(); assertEquals("%PDF", t.decodeToString(0, 4)); assertTrue(t.size > 5000)
    }
}
