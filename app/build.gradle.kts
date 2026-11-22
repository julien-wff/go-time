import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localEnv = Properties().apply {
    val file = rootProject.file(".env")
    if (file.exists()) file.readText(Charsets.UTF_8).removePrefix("\uFEFF").reader().use { load(it) }
}
val primKey = (System.getenv("PRIM_API_KEY") ?: localEnv.getProperty("PRIM_API_KEY", ""))
    .trim().removeSurrounding("\"").removeSurrounding("'")
val mapsKey = (System.getenv("GOOGLE_MAPS_API_KEY") ?: localEnv.getProperty("GOOGLE_MAPS_API_KEY", ""))
    .trim().removeSurrounding("\"").removeSurrounding("'")

android {
    namespace = "com.julien_wff.tothehome"
    compileSdk { version = release(37) }
    defaultConfig {
        applicationId = "com.julien_wff.tothehome"
        minSdk = 37
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "com.julien_wff.tothehome.FixtureTestRunner"
        buildConfigField("String", "PRIM_API_KEY", "\"${primKey.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        buildConfigField("String", "GOOGLE_MAPS_API_KEY", "\"${mapsKey.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        manifestPlaceholders["googleMapsApiKey"] = mapsKey
    }
    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("com.google.android.gms:play-services-maps:20.1.0")
    // Places 6.x requires Kotlin 2.4; 5.3 supports this project's compiler and native autocomplete.
    implementation("com.google.android.libraries.places:places:5.3.0")
    implementation("com.google.android.material:material:1.13.0")
    testImplementation(libs.junit)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
