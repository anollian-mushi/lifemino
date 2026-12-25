import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// The signing key lives outside the repository. setup.sh and setup.bat pass its details in the
// environment; a file named signing/keystore.properties (ignored by git) works as well.
val signing = Properties().apply {
    val file = rootProject.file("signing/keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun secret(environment: String, property: String): String? =
    System.getenv(environment)?.takeIf { it.isNotBlank() } ?: signing.getProperty(property)
val appVersion = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }
val keyFile = secret("LIFEMINO_KEYSTORE", "storeFile")?.let { rootProject.file(it) }?.takeIf { it.exists() }

android {
    namespace = "com.anodomino.lifemino"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.anodomino.lifemino"
        minSdk = 28
        targetSdk = 36
        // The numbers can be raised for the test that installs one version over another.
        versionCode = (project.findProperty("lifemino.versionCode") as String?)?.toInt() ?: appVersion.getProperty("versionCode").trim().toInt()
        versionName = appVersion.getProperty("versionName").trim()
        // TMDB can be left out of a version with -Plifemino.tmdb=false.
        buildConfigField("boolean", "TMDB", (project.findProperty("lifemino.tmdb") ?: "true").toString())
    }

    signingConfigs {
        if (keyFile != null) create("release") {
            storeFile = keyFile
            storePassword = secret("LIFEMINO_KEYSTORE_PASSWORD", "storePassword")
            keyAlias = secret("LIFEMINO_KEY_ALIAS", "keyAlias") ?: "lifemino"
            keyPassword = secret("LIFEMINO_KEYSTORE_PASSWORD", "storePassword")
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Tests on GitHub use the throwaway debug key. A real version needs the real key.
            signingConfig = signingConfigs.findByName("release")
                ?: if (project.hasProperty("lifemino.testKey")) signingConfigs.getByName("debug") else null
        }
    }

    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    sourceSets.getByName("main").assets.directories.add("$projectDir/schemas")
    testOptions { unitTests.isIncludeAndroidResources = true }
    lint { abortOnError = true; checkReleaseBuilds = false }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.fragment)
    implementation(libs.biometric)
    implementation(libs.documentfile)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    // Glance updates the widgets with it. Named here to have the current version.
    implementation(libs.work.runtime)
    implementation(libs.room.runtime)
    implementation(libs.sqlite.framework)
    ksp(libs.room.compiler)
    implementation(libs.coil.compose)
    implementation(libs.coil.video)
    implementation(libs.coil.network)
    implementation(libs.coroutines.android)
    debugImplementation(libs.compose.test.manifest)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.junit)
    testImplementation("androidx.test:core:1.7.0")
}

tasks.withType<Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
    systemProperty("robolectric.graphicsMode", "NATIVE")
    systemProperty("robolectric.pixelCopyRenderMode", "hardware")
    systemProperty("screenshots", System.getenv("LIFEMINO_SCREENSHOTS") ?: "")
    systemProperty("desk", System.getenv("LIFEMINO_DESK") ?: "")
    systemProperty("store", System.getenv("LIFEMINO_STORE") ?: "")
    systemProperty("tmdb", System.getenv("LIFEMINO_TMDB") ?: "")
    maxHeapSize = "2g"
    maxParallelForks = 3
}
