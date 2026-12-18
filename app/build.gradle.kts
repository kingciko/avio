import java.security.SecureRandom

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

/** CI run number that corresponds to version 0.0.0. */
val VERSION_BASE_RUN = 82
android {
    namespace = "com.avio.player"
    // Material 3 Expressive (material3 1.5) needs SDK 37 to compile against; the app
    // still runs from Android 7 (minSdk 24) and keeps targetSdk 36 behaviour.
    compileSdk = 37
    defaultConfig {
        applicationId = "com.avio.player"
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
        // IPTV-only edition: no Jellyfin / Plex / Emby (Xtream Codes and M3U only).
        buildConfigField("boolean", "MEDIA_SERVERS", "false")
        // Store edition: no licence server lock; 7-day trial, then the full version via Google Play.
        buildConfigField("boolean", "LICENSE_GATING", "false")
        buildConfigField("boolean", "PLAY_BILLING", "false") // on once the app is in the Play Store
        buildConfigField("String", "FULL_VERSION_PRODUCT", "\"rlim_full_version\"")
        buildConfigField("String", "TMDB_KEY", "\"" + (System.getenv("TMDB_API_KEY") ?: "") + "\"")
        buildConfigField("String", "OPENSUBTITLES_KEY", "\"" + (System.getenv("OPENSUBTITLES_API_KEY") ?: "") + "\"")
        buildConfigField("String", "LICENSE_PUBLIC_KEY", "\"" + (System.getenv("LICENSE_PUBLIC_KEY") ?: "").trim() + "\"")
        buildConfigField("String", "LICENSE_URL", "\"" + (System.getenv("LICENSE_URL")?.takeIf { it.isNotBlank() } ?: "https://avio.cko.pp.ua") + "\"")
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
    // One smaller APK per processor type (old boxes are mostly 32-bit ARM) plus the
    // universal one for everything else. The in-app update picks the matching file.
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true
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
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
dependencies {
    // Compose 1.13 / material3 1.5 (Material 3 Expressive); needs AGP 9.1 and compileSdk 37.
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.13.0")
    // Google Play: one-time purchase of the full version after the 7-day trial.
    implementation("com.android.billingclient:billing-ktx:7.1.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    // Streams via OkHttp (own user agent, redirects, connection reuse).
    implementation("androidx.media3:media3-datasource-okhttp:1.11.1")
    // ASS/SSA subtitles rendered with libass (MIT).
    implementation("io.github.peerless2012:ass-media:0.6.0-beta01")
    // FFmpeg audio decoders: LGPL build of the official Media3 extension, made in CI
    // by scripts/build-ffmpeg-extension.sh. Without it the app simply has no FFmpeg.
    val ffmpegAar = file("libs/media3-decoder-ffmpeg.aar")
    if (ffmpegAar.exists()) implementation(files(ffmpegAar))
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("com.squareup.okhttp3:okhttp:5.1.0")
    // Trailers with the official YouTube player (IFrame API, Apache 2.0).
    implementation("com.pierfrancescosoffritti.androidyoutubeplayer:core:13.1.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    // Image loading with a disk cache for logos and covers.
    // Frosted glass: blurs what lies behind side bar and panels (Android 12+, else a tint).
    implementation("dev.chrisbanes.haze:haze:1.6.10")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    implementation("androidx.datastore:datastore-preferences:1.2.0")
    // Android TV home screen: Play Next row and an own favourites row.
    implementation("androidx.tvprovider:tvprovider:1.0.0")
    // QR code for typing the playlist on a phone.
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Installs the bundled baseline profiles on sideloaded installs (faster start and scrolling).
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
