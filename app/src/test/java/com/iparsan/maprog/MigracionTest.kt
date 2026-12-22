package com.iparsan.maprog

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.iparsan.maprog.data.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Quien ya tiene la versión 1.x instalada no puede perder ni una ruta al actualizar. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class MigracionTest {
    @Test fun `la base de datos de la version 1 se actualiza sin perder nada`() = desde(1)
    @Test fun `y la de la version 2 tambien`() = desde(2)

    private fun desde(version: Int) = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val esquema = Json.parseToJsonElement(File("schemas/com.iparsan.maprog.data.AppDatabase/$version.json").readText()).jsonObject["database"]!!.jsonObject
        val f = ctx.getDatabasePath("prueba$version.db").also { it.parentFile!!.mkdirs() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(f, null).use { db ->
            for (e in esquema["entities"]!!.jsonArray.map { it.jsonObject }) {
                val tabla = e["tableName"]!!.jsonPrimitive.content
                db.execSQL(e["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tabla))
                e["indices"]?.jsonArray?.forEach { i -> db.execSQL(i.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tabla)) }
            }
            esquema["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            // Una ruta con valores en todas las columnas obligatorias
            val cols = esquema["entities"]!!.jsonArray.first { it.jsonObject["tableName"]!!.jsonPrimitive.content == "trails" }.jsonObject["fields"]!!.jsonArray.map { it.jsonObject }
                .filter { it["notNull"]?.jsonPrimitive?.content == "true" }
            val nombres = cols.joinToString { "`" + it["columnName"]!!.jsonPrimitive.content + "`" }
            val valores = cols.joinToString { c ->
                when (val n = c["columnName"]!!.jsonPrimitive.content) {
                    "id" -> "7"; "name" -> "'Vereda de la Estrella'"; "activity" -> "'hiking'"; "distanceM" -> "18400.5"
                    else -> if (c["affinity"]!!.jsonPrimitive.content == "TEXT") "'x$n'" else "1"
                }
            }
            db.execSQL("INSERT INTO trails ($nombres) VALUES ($valores)")
            for (i in 0 until 500) db.execSQL("INSERT INTO points (trailId, seq, lat, lon, ele, time) VALUES (7, $i, ${37.1 + i * 1e-4}, -3.4, ${1200 + i}, ${1000L * i})")
            db.version = version
        }
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, "prueba$version.db").addMigrations(AppDatabase.DE_1_A_2, AppDatabase.DE_2_A_3).build()
        val t = db.trails().allTrails().first().single()
        assertEquals("Vereda de la Estrella", t.name); assertEquals(18400.5, t.distanceM, 0.01); assertNull(t.coverUrl); assertFalse(t.planned); if (version == 1) assertEquals("", t.trazo)
        assertEquals(500, db.trails().points(7).size)
        if (version == 1) assertEquals(1, db.trails().sinTrazo().size)
        db.hechas().pon(com.iparsan.maprog.data.HechaEntity("a", "GR 7", "GR 7", 1)); assertEquals(1, db.hechas().todas().first().size)
        db.close()
    }

    @Test fun `un GPX se escribe y se vuelve a leer igual`() {
        val pts = (0..50).map { pt(it * 20.0, 0.0, 1000.0 + it, 1_700_000_000_000 + it * 10_000L) }
        val w = listOf(com.iparsan.maprog.util.Wpt(37.0, -3.3, 1005.0, "Fuente & «pilar» <viejo>", "fountain", "Agua todo el año"))
        val p = com.iparsan.maprog.util.Gpx.parse(com.iparsan.maprog.util.Gpx.write("Ruta \"A&B\"", "Desc", "hiking", pts, w).byteInputStream())
        assertEquals("Ruta \"A&B\"", p.name); assertEquals(pts, p.points); assertEquals(w.single().name, p.waypoints.single().name)
    }

    @Test fun `un GPX con huecos de altitud no inventa desnivel`() {
        val gpx = """<gpx><trk><name>X</name><trkseg><trkpt lat="37.0" lon="-3.3"/><trkpt lat="37.001" lon="-3.3"><ele>1500</ele><time>2026-12-21T10:15:30.5+01:00</time></trkpt>
            <trkpt lat="37.002" lon="-3.3"></trkpt><trkpt lat="37.003" lon="-3.3"><ele>1502</ele></trkpt></trkseg></trk></gpx>"""
        val p = com.iparsan.maprog.util.Gpx.parse(gpx.byteInputStream()).points
        assertEquals(listOf(1500.0, 1500.0, 1500.0, 1502.0), p.map { it.ele })
        assertEquals(java.time.Instant.parse("2026-12-21T09:15:30.500Z").toEpochMilli(), p[1].time)
    }
}
