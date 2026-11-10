# AZEYN PLAYER

**VIDEO PLAYER · IPTV · VOD**

Native Android player for Android TV, Google TV, Android phones and tablets. AZEYN plays playlists supplied by the user; it does not provide channels, movies, series or streaming access.

## Product decisions
- Hybrid home: Live TV, Movies and Series have equal priority.
- One shared profile; no profile switching.
- Playlist sources: Xtream Codes and M3U URL.
- License plans: Monthly, Annual and Lifetime.
- Purchases and license management happen only on the AZEYN website. No in-app billing.
- Premium dark design: #080B14, #111827, cyan #00D4FF and violet #7A00FF.

## Native stack
Kotlin, Jetpack Compose, Android Media3/ExoPlayer, OkHttp, Android Keystore and Gradle.

## Source layout
- `app/src/main/java/com/azeyn/player`: native Android application.
- `data/M3uParser.kt`: M3U parser.
- `security/SecretStore.kt`: Android Keystore AES-GCM secret encryption.

## Build
Requires JDK 17 and Android SDK 36.

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

GitHub Actions builds a debug APK on development branch pushes.

## Roadmap
1. Complete responsive TV/mobile navigation and design system.
2. Persist playlist definitions and encrypted credentials; finish Xtream/M3U sync.
3. Live TV, EPG, VOD catalogues, favorites and continue watching.
4. Media3 playback, audio/subtitle selection, resume and picture-in-picture.
5. Website license activation, device limits and offline grace policy.
6. Automated tests and real-device validation.
