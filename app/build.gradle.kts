import java.security.SecureRandom

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/** CI run number that corresponds to version 0.0.0. */
val VERSION_BASE_RUN = 82
android {
    namespace = "com.azeyn.player"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.azeyn.player"
        minSdk = 24
        targetSdk = 36
        // CI numbers builds so a newer APK can always install over an older one.
        // Every CI build gets a higher versionCode, so a new APK installs over the
        // old one. The visible version counts from 0.0.1 (first build after run 82).
        val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
        versionCode = runNumber ?: 1
        versionName = "0.0." + ((runNumber ?: 83) - VERSION_BASE_RUN).coerceAtLeast(1)
        // TheSportsDB key from the CI secret; "3" is the shared, rate-limited test key.
        // In-app update links (Google Drive): taken from the CI secrets and stored
        // only encrypted in the app (XOR with a random key per build), so they
        // are not readable as plain text in the code or the APK.
        val linkKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        fun hidden(value: String?): String {
            val bytes = (value ?: "").trim().toByteArray(Charsets.UTF_8)
            return bytes.mapIndexed { i, b -> (b.toInt() xor linkKey[i % linkKey.size].toInt()) and 0xFF }
                .joinToString("") { "%02x".format(it) }
        }
        buildConfigField("String", "LINK_KEY", "\"" + linkKey.joinToString("") { "%02x".format(it) } + "\"")
        buildConfigField("String", "UPDATE_JSON_LINK", "\"" + hidden(System.getenv("UPDATE_URL")) + "\"")
        buildConfigField("String", "UPDATE_APK_LINK", "\"" + hidden(System.getenv("UPDATE_APK_URL")) + "\"")
        // TMDB key or read token for cast photos and actors' titles (empty = not used).
        buildConfigField("String", "TMDB_KEY", "\"" + (System.getenv("TMDB_API_KEY") ?: "") + "\"")
        buildConfigField("String", "SPORTSDB_KEY", "\"" + (System.getenv("SPORTSDB_KEY") ?: "3") + "\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // The fixed key from CI (secret SIGNING_KEYSTORE_B64, written to the path in
    // AZEYN_KEYSTORE). Every APK must carry the same key, otherwise Android
    // refuses to install it over the previous one.
    val ciKeystore = System.getenv("AZEYN_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        create("azeyn") {
            if (ciKeystore != null) {
                storeFile = ciKeystore
                storePassword = System.getenv("AZEYN_KEYSTORE_PASSWORD") ?: "android"
                keyAlias = System.getenv("AZEYN_KEY_ALIAS") ?: "androiddebugkey"
                keyPassword = System.getenv("AZEYN_KEY_PASSWORD") ?: "android"
            }
        }
    }
    buildTypes {
        // The TV gets the optimised build: no debug overhead, R8-shrunk code and
        // the libraries' baseline profiles, which makes Compose much smoother.
        // Signed with the same key as before, so it installs over older APKs.
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (ciKeystore != null) signingConfigs.getByName("azeyn") else signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    // Keep Compose on the Android 36 / AGP 8.13 compatible line.
    val composeBom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    // FFmpeg audio decoders (AC3, E-AC3, DTS, TrueHD, MP2 …), open source build by Jellyfin.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("com.squareup.okhttp3:okhttp:5.1.0")
    // YouTube trailers (NewPipeExtractor, GPLv3).
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.27.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    // Image loading with a disk cache for logos and covers.
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    implementation("androidx.datastore:datastore-preferences:1.2.0")
    // QR code for typing the playlist on a phone.
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Installs the bundled baseline profiles on sideloaded installs (faster start and scrolling).
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
