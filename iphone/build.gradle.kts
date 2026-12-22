import java.util.Properties

/*
 * Ivaruta para iPhone.
 *
 * Las pantallas, las cuentas y la base de datos son LAS MISMAS que en Android: se copian de ../app en cada compilación y
 * no se tocan aquí. Lo que en Android hace el sistema (mapa, GPS, notificaciones, archivos…) está escrito para iOS en
 * src/iosMain, con los mismos nombres, para que el código de Android encaje sin cambios.
 */
plugins {
    kotlin("multiplatform") version "2.4.21"
    kotlin("plugin.compose") version "2.4.21"
    kotlin("plugin.serialization") version "2.4.21"
    id("org.jetbrains.compose") version "1.13.0"
    id("com.google.devtools.ksp") version "2.3.16"
}

val android = rootDir.resolve("../app"); val fuente = android.resolve("src/main/java/com/iparsan/maprog"); val generado = layout.buildDirectory.dir("deAndroid")
/** -Ppruebas: para el simulador. Deja abrir una pantalla concreta al arrancar. */
val pruebas = project.hasProperty("pruebas")

/** Lo que en el iPhone se escribe aparte: el mapa de Google, la cámara de «Cimas» y el botón de los ajustes rápidos. */
val aparte = setOf("ui/components/GoogleMapView.kt", "ui/cimas/Camara.kt", "recording/BotonRapido.kt")

/** Lo que, en vez de salir de la biblioteca, sale de «compat» con el mismo nombre */
val propios = listOf("androidx.lifecycle.viewmodel.compose.viewModel", "androidx.compose.foundation.lazy.LazyColumn", "androidx.compose.foundation.lazy.LazyRow", "androidx.compose.foundation.verticalScroll", "androidx.compose.foundation.horizontalScroll")

/** Cambios de texto o de forma al copiar. Si Android cambia y alguno deja de encajar, la compilación se para y lo dice. */
val retoques: Map<String, List<Pair<String, String>>> = mapOf(
    "data/AppDatabase.kt" to listOf(
        "import androidx.sqlite.db.SupportSQLiteDatabase" to "import androidx.sqlite.SQLiteConnection; import androidx.sqlite.execSQL",
        "db: SupportSQLiteDatabase" to "connection: SQLiteConnection",
        "db.execSQL" to "connection.execSQL",
        "@Database(" to "@androidx.room.ConstructedBy(AppDatabaseConstructor::class) @Database(",
        "Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, \"maprog.db\")" to "Room.databaseBuilder<AppDatabase>(java.io.File(context.filesDir, \"maprog.db\").path).setDriver(androidx.sqlite.driver.bundled.BundledSQLiteDriver()).setQueryCoroutineContext(kotlinx.coroutines.Dispatchers.IO)",
    ),
    "ui/components/OsmMap.kt" to listOf(
        "\"Google Maps\", \"Carreteras y pueblos\"" to "\"Apple Maps\", \"Carreteras y pueblos\"",
        "\"Google Satélite\"" to "\"Apple Satélite\"",
        "\"Google Relieve\"" to "\"Apple Relieve\"",
    ),
    "ui/trail/Editor.kt" to listOf("decorFitsSystemWindows = false" to "usePlatformInsets = false"),
    "ui/trail/TrailDetailScreen.kt" to listOf(
        "decorFitsSystemWindows = false" to "usePlatformInsets = false",
        "Dialog({ foto = null }, DialogProperties(usePlatformDefaultWidth = false))" to "Dialog({ foto = null }, DialogProperties(usePlatformDefaultWidth = false, usePlatformInsets = false))",
        // Al bajar, la cabecera pasa de la foto a un fondo claro y la hora y la batería tienen que verse oscuras
        "lista.firstVisibleItemScrollOffset > 500 } }" to "lista.firstVisibleItemScrollOffset > 500 } }; BarraClara(pasada && !mapaGrande && !com.iparsan.maprog.ui.theme.esOscuro())",
    ),
    "ui/explore/ExploreScreen.kt" to listOf("    if (filtros) ModalBottomSheet(" to "    if (filtros) BarraHoja(!com.iparsan.maprog.ui.theme.esOscuro()); if (filtros) ModalBottomSheet("),
    "ui/record/Dialogos.kt" to listOf("dismissOnClickOutside = false)" to "dismissOnClickOutside = false, usePlatformInsets = false)"),
    "ui/components/Capas.kt" to listOf(
        "Con los mapas de Google no" to "Con los mapas de Apple no",
        "fun HojaCapas(onCerrar: () -> Unit) {" to "fun HojaCapas(onCerrar: () -> Unit) { BarraHoja(!com.iparsan.maprog.ui.theme.esOscuro() && !MapPrefs.layer.isGoogle)",
    ),
    "ui/profile/AjustesScreen.kt" to listOf("scne.es) y Google." to "scne.es) y Apple."),
    "ui/tresd/TresDScreen.kt" to listOf(
        "private class Puente(val json: String, val avisa: (Double, Double, Boolean) -> Unit, val listo: () -> Unit, val falla: () -> Unit) {" to "private class Puente(val json: String, val avisa: (Double, Double, Boolean) -> Unit, val listo: () -> Unit, val falla: () -> Unit) : android.webkit.Puente3D {",
        "@JavascriptInterface fun" to "override fun",
        "import android.webkit.JavascriptInterface" to "",
        "shouldOverrideUrlLoading(v: WebView, q: WebResourceRequest)" to "shouldOverrideUrlLoading(v: WebView?, q: WebResourceRequest?)",
        "onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail)" to "onRenderProcessGone(v: WebView?, d: android.webkit.RenderProcessGoneDetail?)",
        "Actualiza «Android System WebView» en Google Play y vuelve a probar." to "Cierra otras apps y vuelve a probar.",
    ),
    "ui/importar/ImportarWebScreen.kt" to listOf(
        "import android.webkit.JavascriptInterface" to "",
        "web.addJavascriptInterface(object {" to "web.addJavascriptInterface(object : android.webkit.PuenteImportar {",
        "@JavascriptInterface\n            fun " to "override fun ",
        "Ivaruta te llevará a Chrome con" to "Ivaruta te llevará a Safari con",
        "descárgala en Chrome y vuelve" to "descárgala en Safari y vuelve",
        "Descarga el GPX en Chrome, vuelve aquí" to "Descarga el GPX en Safari, vuelve aquí",
        "Text(\"Abrir Chrome\")" to "Text(\"Abrir Safari\")",
        "Plan B: pulsa «Abrir en Chrome»" to "Plan B: pulsa «Abrir en Safari»",
        "Text(\"Abrir en Chrome\")" to "Text(\"Abrir en Safari\")",
        "desde otra app de rutas también puedes pulsar «Compartir» en una ruta y elegir Ivaruta." to "también puedes abrir un archivo GPX desde Archivos, Correo o WhatsApp: toca «Compartir» y elige Ivaruta.",
    ),
)

val comparteCodigo = tasks.register("comparteCodigo") {
    val res = android.resolve("src/main/res"); val gradleAndroid = android.resolve("build.gradle.kts"); val claves = rootDir.resolve("../supabase.properties")
    inputs.dir(fuente); inputs.dir(res); inputs.files(gradleAndroid, claves, buildFile); inputs.property("pruebas", pruebas); outputs.dir(generado)
    doLast {
        val d = generado.get().asFile; d.deleteRecursively(); d.mkdirs()
        val sobran = retoques.toMutableMap()
        fuente.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val r = f.relativeTo(fuente).invariantSeparatorsPath; if (r in aparte) return@forEach
            var t = f.readText()
            sobran.remove(r)?.forEach { (a, b) -> check(a in t) { "$r ha cambiado en Android y ya no contiene: $a\nHay que revisar los retoques de iphone/build.gradle.kts" }; t = t.replace(a, b) }
            // En la misma línea, para que los errores digan el número de línea del archivo de Android
            t = t.replaceFirst(Regex("(?m)^(package .+)$"), "\$1; import compat.*").let { x -> propios.fold(x) { y, i -> y.replace("import $i\n", "\n") } }
            d.resolve(r).apply { parentFile.mkdirs(); writeText(t) }
        }
        check(sobran.isEmpty()) { "Ya no existen en Android: ${sobran.keys}" }
        // Los recursos de Android, con sus mismos nombres
        val ids = StringBuilder("package com.iparsan.maprog\n\nobject R {\n"); val archivos = StringBuilder(); var n = 1
        res.listFiles()!!.filter { it.isDirectory && !it.name.startsWith("values") && it.name != "xml" }.groupBy { it.name.substringBefore('-') }.toSortedMap().forEach { (tipo, cs) ->
            ids.append("    object $tipo {\n"); cs.flatMap { c -> c.listFiles()!!.map { c.name to it } }.sortedBy { it.second.name }.forEach { (c, f) -> ids.append("        const val ${f.nameWithoutExtension} = $n\n"); archivos.append("        $n to \"$c/${f.name}\",\n"); n++ }; ids.append("    }\n") }
        fun valores(archivo: String, tipo: String): String { val b = StringBuilder(); ids.append("    object $tipo {\n")
            Regex("<$tipo name=\"([^\"]+)\"[^>]*>(.*?)</$tipo>", RegexOption.DOT_MATCHES_ALL).findAll(res.resolve("values/$archivo.xml").readText()).forEach { m -> val (k, v) = m.destructured; ids.append("        const val $k = $n\n")
                b.append(if (tipo == "color") "        $n to 0xFF${v.trim().removePrefix("#")}.toInt(),\n" else "        $n to \"${v.trim().replace("\\", "\\\\").replace("\"", "\\\"").replace("Android cerró", "El iPhone cerró").replace("&amp;", "&")}\",\n"); n++ }
            ids.append("    }\n"); return b.toString() }
        val textos = valores("strings", "string"); val colores = valores("colors", "color")
        ids.append("}\n\ninternal object RNombres {\n    val archivos = mapOf(\n$archivos    )\n    val textos = mapOf(\n$textos    )\n    val colores = mapOf(\n$colores    )\n}\n"); d.resolve("R.kt").writeText(ids.toString())
        val p = Properties().apply { claves.inputStream().use { load(it) } }; val version = Regex("versionName = \"([^\"]+)\"").find(gradleAndroid.readText())!!.groupValues[1]
        d.resolve("BuildConfig.kt").writeText("package com.iparsan.maprog\n\nobject BuildConfig {\n    const val VERSION_NAME = \"$version\"\n    const val SUPABASE_URL = \"${p["SUPABASE_URL"]}\"\n    const val SUPABASE_ANON_KEY = \"${p["SUPABASE_ANON_KEY"]}\"\n    const val FLAVOR = \"iphone\"\n    const val DEBUG = $pruebas\n}\n")
    }
}

/** Las pruebas de cálculo de Android, pasadas también en el iPhone. Las que necesitan simular Android (Robolectric) se quedan allí. */
val compartePruebas = tasks.register("compartePruebas") {
    val de = android.resolve("src/test/java/com/iparsan/maprog"); val a = layout.buildDirectory.dir("pruebasDeAndroid"); val raiz = android.canonicalPath
    inputs.dir(de); inputs.file(buildFile); outputs.dir(a)
    doLast {
        val d = a.get().asFile; d.deleteRecursively(); d.mkdirs()
        for (n in listOf("CalculosTest", "SeguidorTest", "GrabacionTest", "PremiumTest", "RevisionTest")) {
            // Fuera lo que habla con el Android simulado: el servicio, sus notificaciones y el lector de XML de Java
            var t = de.resolve("$n.kt").readText().replace(Regex("(?s)    // ---- Servicio de grabación ----.*?(?=    @Test fun `lo que se pide antes)"), "")
            val sale = ArrayList<String>(); var prueba: ArrayList<String>? = null
            fun cierra() { prueba?.let { q -> if (q.none { "javax." in it }) sale += q }; prueba = null }
            for (l in t.lines()) {
                if (l.startsWith("@RunWith") || l.startsWith("@Config") || Regex("import (org\\.robolectric|org\\.junit\\.runner|androidx\\.test).*").matches(l) || l == "import org.junit.Assert.*") { sale += ""; continue }
                if (l.startsWith("    @Test fun")) { cierra(); prueba = arrayListOf(l.replace(Regex("`[^`]+`")) { it.value.replace(",", "") }) } else (prueba ?: sale).add(l)
                if (l == "    }") cierra()
            }
            cierra()
            t = sale.joinToString("\n").replaceFirst(Regex("(?m)^(package .+)$"), "\$1; import compat.*; import pruebas.*").replace("Thread.sleep", "Hilo.sleep").replace("\"src/main/assets", "\"$raiz/src/main/assets")
            d.resolve("$n.kt").writeText(t)
        }
        d.resolve("Raiz.kt").writeText("package pruebas\n\ninternal const val RAIZ_ANDROID = \"$raiz/src/main\"\n")
    }
}

kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { t ->
        t.binaries.framework { baseName = "Compartido"; isStatic = true }
        t.compilerOptions { freeCompilerArgs.addAll("-Xexpect-actual-classes", "-Xklib-duplicated-unique-name-strategy=allow-first-with-warning") }
    }
    sourceSets {
        iosMain { kotlin.srcDir(comparteCodigo.map { generado }) }
        iosTest { kotlin.srcDir(compartePruebas) }
        iosTest.dependencies { implementation(kotlin("test")) }
        iosMain.dependencies {
            implementation("org.jetbrains.compose.ui:ui:1.13.0")
            implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
            implementation("org.jetbrains.compose.material3:material3:1.13.0")
            implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            implementation("org.jetbrains.compose.ui:ui-backhandler:1.13.0")
            implementation("org.jetbrains.androidx.navigation:navigation-compose:2.10.0")
            implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
            implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
            // Las mismas versiones que en Android
            implementation("androidx.room:room-runtime:2.8.5")
            implementation("androidx.sqlite:sqlite-bundled:2.7.0")
            implementation(project.dependencies.platform("io.github.jan-tennert.supabase:bom:3.2.6"))
            implementation("io.github.jan-tennert.supabase:postgrest-kt")
            implementation("io.github.jan-tennert.supabase:auth-kt")
            implementation("io.github.jan-tennert.supabase:storage-kt")
            implementation("io.ktor:ktor-client-darwin:3.3.3")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
            implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")
            implementation("com.squareup.okio:okio:3.18.2")
            implementation("io.coil-kt.coil3:coil-compose:3.6.3")
            implementation("io.coil-kt.coil3:coil-network-ktor3:3.6.3")
        }
        all { languageSettings { optIn("kotlinx.cinterop.ExperimentalForeignApi"); optIn("androidx.compose.ui.ExperimentalComposeUiApi"); optIn("kotlinx.cinterop.BetaInteropApi") } }
    }
}

dependencies {
    add("kspIosArm64", "androidx.room:room-compiler:2.8.5")
    add("kspIosSimulatorArm64", "androidx.room:room-compiler:2.8.5")
}
