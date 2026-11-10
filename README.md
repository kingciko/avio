# AZEYN PLAYER

Native Android IPTV/VOD player for Android TV, Google TV, Fire TV, phones and tablets. The app plays user-provided playlists only; it does not provide channels or media content.

## Product decisions
- Hybrid home: Live TV, Movies and Series equally prominent.
- One shared profile.
- Playlist formats: Xtream Codes and M3U URL.
- Monthly, Annual and Lifetime licenses are purchased and managed on the AZEYN website only; no in-app purchases.
- Premium dark palette: #080B14, #111827, cyan #00D4FF, violet #7A00FF.

## Technology
Kotlin, Jetpack Compose, Android Media3/ExoPlayer, OkHttp, DataStore Preferences and Android Keystore AES-GCM.

## Build milestone
The development branch does not trigger builds for every commit. A build is intentionally deferred until core app flows are implemented and ready for device validation. When ready, run the GitHub Actions workflow manually or merge only after explicit approval.

## Current implementation
- Native Android app shell with TV navigation rail and mobile bottom navigation.
- Xtream and M3U playlist configuration with encrypted credentials.
- M3U parser and bounded playlist download.
- Xtream category/content API and playback URL construction.
- XMLTV parser and bounded EPG download foundation.
- Media3 playback screen foundation.
- Local favorites persistence foundation.

## Remaining before first usable APK
- Wire EPG and series seasons/episodes into the UI.
- Add favorites and global search screens.
- Complete remote-control focus and navigation behavior.
- Add playback recovery, error states and real-device verification.
- Run full build and automated tests at the usable-app milestone.
