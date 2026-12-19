import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Secrets never go in git. They come from files listed in .gitignore, or from environment
// variables (for a build server):
//   local.properties     MAPS_API_KEY=...
//   keystore.properties  storeFile=... storePassword=... keyAlias=... keyPassword=...
fun props(name: String) = Properties().apply {
    rootProject.file(name).takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val localProps = props("local.properties")
val keystoreProps = props("keystore.properties")
fun secret(key: String, from: Properties, env: String): String? =
    from.getProperty(key)?.takeIf { it.isNotBlank() } ?: System.getenv(env)?.takeIf { it.isNotBlank() }

val mapsKey: String = secret("MAPS_API_KEY", localProps, "MAPS_API_KEY") ?: ""
val storeFilePath = secret("storeFile", keystoreProps, "KHAIRIYAT_STORE_FILE")
val hasFirebase = file("google-services.json").exists()
if (hasFirebase) apply(plugin = libs.plugins.google.services.get().pluginId)

android {
    namespace = "app.khairiyat"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aethyvia.khairiyat"
        minSdk = 26
        targetSdk = 36
        // Raise versionCode by 1 for every upload to Play; versionName is what people see.
        versionCode = 1
        versionName = "1.0.0"
        manifestPlaceholders["mapsApiKey"] = mapsKey
        buildConfigField("String", "MAPS_API_KEY", "\"$mapsKey\"")
        // Without google-services.json the app still builds and runs in texts-only mode.
        buildConfigField("boolean", "HAS_FIREBASE", hasFirebase.toString())
    }

    signingConfigs {
        if (storeFilePath != null) create("release") {
            storeFile = rootProject.file(storeFilePath)
            storePassword = secret("storePassword", keystoreProps, "KHAIRIYAT_STORE_PASSWORD")
            keyAlias = secret("keyAlias", keystoreProps, "KHAIRIYAT_KEY_ALIAS")
            keyPassword = secret("keyPassword", keystoreProps, "KHAIRIYAT_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without keystore.properties the release bundle is built unsigned.
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources { generateLocaleConfig = true }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.text.google.fonts)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.appcheck.playintegrity)
    debugImplementation(libs.firebase.appcheck.debug)
    implementation(libs.play.services.location)
    implementation(libs.play.services.maps)
    implementation(libs.maps.compose)
    implementation(libs.billing)
}
