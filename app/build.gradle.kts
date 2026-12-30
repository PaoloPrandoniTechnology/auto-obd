import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Tutto facoltativo e mai su git: chiave di firma, password e token del server stanno nella cartella ../chiavi, l'indirizzo in local.properties (casa.url).
val chiavi = rootProject.file("../chiavi")
val firma = Properties().apply {
    File(chiavi, "auto-obd-keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val token = File(chiavi, "auto-obd-token.txt").takeIf { it.exists() }?.readText()?.trim() ?: ""
val casa = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }.getProperty("casa.url", "")

android {
    namespace = "org.prandoni.autoobd"
    compileSdk = 35
    defaultConfig {
        applicationId = "org.prandoni.autoobd"
        minSdk = 33
        targetSdk = 35
        versionCode = 85
        versionName = "2.56"
        buildConfigField("String", "TOKEN", "\"$token\"")
        buildConfigField("String", "CASA", "\"$casa\"")
    }
    signingConfigs {
        create("casa") {
            firma.getProperty("storeFile")?.let { storeFile = File(chiavi, it) }
            storePassword = firma.getProperty("storePassword")
            keyAlias = firma.getProperty("keyAlias")
            keyPassword = firma.getProperty("keyPassword")
        }
    }
    buildTypes {
        debug { applicationIdSuffix = ".prova" }        // per il banco: sta accanto a quella vera senza toccarne dati e abbinamento
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (firma.isEmpty) "debug" else "casa")     // senza chiave propria va bene quella di prova di Android Studio
            ndk { abiFilters += "arm64-v8a" }       // il telefono: le librerie del debug wireless per gli altri processori pesano 10 MB
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true; compose = true; aidl = true }
    sourceSets["main"].java.srcDir("../comune")   // il canale con l'autoradio, compilato anche nell'app della radio
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("autoradio"))
}

// L'app della radio viaggia dentro questa: la radio si aggiorna dal telefono. Prima si compila golf-autoradio, in una cartella accanto; se manca, si compila lo stesso senza.
val autoradio = tasks.register<Sync>("autoradio") {
    val apk = listOf("../07-autoradio", "../golf-autoradio").map { rootProject.file("$it/app/build/outputs/apk/release") }.let { l -> l.firstOrNull { it.exists() } ?: l[0] }
    from(apk) { include("app-release.apk"); rename { "autoradio.apk" } }
    from(apk) { include("output-metadata.json"); rename { "autoradio.versione" }
        filter { r -> Regex("\"versionCode\": *(\\d+)").find(r)?.groupValues?.get(1) } }
    into(layout.buildDirectory.dir("autoradio"))
}
tasks.named("preBuild") { dependsOn(autoradio) }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.osmdroid:osmdroid-android:6.1.20")   // mappa OpenStreetMap sotto il percorso dei viaggi
    implementation("androidx.car.app:app:1.4.0")
    implementation("androidx.car.app:app-projected:1.4.0")   // Android Auto: la vista 3D sul display dell'auto
    // il debug wireless del telefono, per avviare da soli la parte coi permessi (GuscioServizio) senza l'app Shizuku
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")      // TLS 1.3 e abbinamento col codice
    implementation("dev.rikka.shizuku:api:13.1.5")        // permessi da terminale, concessi da Shizuku: schermo per la radio, hotspot, Android Auto
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")   // org.json vero: quello di android.jar nei test non funziona
}
