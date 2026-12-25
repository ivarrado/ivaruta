import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("io.github.takahirom.roborazzi")
}

// Claves públicas de Supabase y Google Maps: local.properties, variables de entorno (GitHub Actions) o supabase.properties
val localProps = Properties().apply {
    listOf("local.properties", "supabase.properties").forEach { name ->
        val f = rootProject.file(name)
        if (f.exists()) f.inputStream().use { load(it) }
    }
}
fun cfg(key: String): String = System.getenv(key) ?: localProps.getProperty(key) ?: ""

android {
    // Paquete interno del código. No se ve desde fuera; el identificador público es applicationId.
    namespace = "com.iparsan.maprog"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        targetSdk = 36
        versionCode = 27
        versionName = "2.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SUPABASE_URL", "\"${cfg("SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${cfg("SUPABASE_ANON_KEY")}\"")
        // Clave de Google Maps (Maps SDK for Android). Sin clave, la app solo ofrece los mapas libres.
        buildConfigField("String", "MAPS_API_KEY", "\"${cfg("MAPS_API_KEY")}\"")
        manifestPlaceholders["MAPS_API_KEY"] = cfg("MAPS_API_KEY")
    }

    // Dos ediciones de la misma app:
    //  · web:  el APK de ivaruta.app. Conserva el identificador de siempre para que las
    //          actualizaciones se instalen encima sin perder rutas.
    //  · play: para Google Play. Sin el permiso «acceso a todos los archivos», que Google no
    //          admite en una app de rutas, y con el identificador de la marca nueva.
    flavorDimensions += "canal"
    productFlavors {
        create("web") {
            dimension = "canal"
            applicationId = "com.iparsan.maprog"
        }
        create("play") {
            dimension = "canal"
            applicationId = "app.ivaruta"
        }
    }

    // Firma fija: así las actualizaciones se instalan encima de la versión anterior y la clave de
    // Google Maps puede restringirse a esta firma (huella SHA-1). El keystore y su contraseña NO
    // están en el repositorio: GitHub Actions los recibe como secretos (KEYSTORE_BASE64 y
    // KEYSTORE_PASSWORD). Sin ellos se firma con la clave de depuración.
    val releaseStore = rootProject.file("keystore/maprog-release.jks")
    val hasReleaseKey = releaseStore.exists() && cfg("KEYSTORE_PASSWORD").isNotBlank()
    signingConfigs {
        if (hasReleaseKey) {
            create("ivaruta") {
                storeFile = releaseStore
                storePassword = cfg("KEYSTORE_PASSWORD")
                keyAlias = "maprog"
                keyPassword = cfg("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "ivaruta" else "debug")
        }
        // Versión de prueba: se instala al lado de la normal, con sus propios datos.
        create("pruebas") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".pruebas"
            versionNameSuffix = "-pruebas"
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/INDEX.LIST", "/META-INF/io.netty.versions.properties")
    }
    sourceSets.getByName("test").assets.srcDir("$projectDir/schemas")
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.maxHeapSize = "2g"
            // -Pcapturas: genera las capturas de pantalla (necesita internet)
            if (project.hasProperty("capturas")) it.systemProperty("capturas", "1")
            // -Pred: pruebas de búsqueda contra el servidor de verdad (solo lee)
            if (project.hasProperty("red")) it.systemProperty("red", "1")
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
        }
    }
    lint {
        // Los avisos no paran la compilación; los errores sí.
        abortOnError = true
        checkReleaseBuilds = true
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "ObsoleteLintCustomCheck")
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.activity:activity-compose:1.12.2")
    implementation("androidx.navigation:navigation-compose:2.9.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-service:2.9.4")

    // Base de datos local
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")

    // Mapas libres (OpenStreetMap)
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // Google Maps (opcional: solo se usa si hay clave y el móvil tiene Google Play)
    implementation("com.google.android.gms:play-services-maps:19.2.0")

    // Cámara para el identificador de cimas
    implementation("androidx.camera:camera-camera2:1.5.2")
    implementation("androidx.camera:camera-lifecycle:1.5.2")
    implementation("androidx.camera:camera-view:1.5.2")
    // Vista 3D (página propia dentro de la app)
    implementation("androidx.webkit:webkit:1.14.0")

    // Imágenes
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Parte social: Supabase (Auth + base de datos + fotos)
    implementation(platform("io.github.jan-tennert.supabase:bom:3.2.6"))
    implementation("io.github.jan-tennert.supabase:postgrest-kt")
    implementation("io.github.jan-tennert.supabase:auth-kt")
    implementation("io.github.jan-tennert.supabase:storage-kt")
    implementation("io.ktor:ktor-client-android:3.3.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    // Pruebas: lógica en la JVM, base de datos y pantallas con Robolectric + Roborazzi (capturas)
    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.test.ext:junit-ktx:1.3.0")
    testImplementation("androidx.room:room-testing:2.8.4")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.56.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.56.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
