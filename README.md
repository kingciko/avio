# AVIO

Native Android player for Android TV, Google TV, Fire TV, phones and tablets. The app plays user-provided playlists only; it does not provide channels or media content.

## Product decisions
- Hybrid home: Live TV, Movies and Series are equally prominent.
- One shared profile; no user-profile switching.
- Playlist formats: Xtream Codes and M3U URL, with optional XMLTV EPG URL.
- Monthly, Annual and Lifetime licenses are planned for purchase and management on the AVIO website only; no in-app purchases.
- Material-inspired Light/Dark themes with selectable Blue or Turquoise accents; horizontal top navigation.

## Technology
Kotlin, Jetpack Compose, Android Media3/ExoPlayer, OkHttp, DataStore Preferences and Android Keystore AES-GCM.

## Implemented on the development branch
- Native Android app shell with horizontal top navigation (TV/tablet) and mobile bottom navigation.
- Xtream and M3U playlist setup, editing and removal; credentials and EPG URLs are encrypted at rest.
- M3U parsing and bounded playlist download; Xtream categories, live/VOD/series catalogs and playback URL construction.
- XMLTV EPG parsing and programme guide with channel mapping and day navigation.
- Media3 playback with buffering/error states, retry, playback history and resume position.
- Favorites, global search, series seasons/episodes and direct episode playback.
- Local catalog cache with 24-hour expiry, manual refresh and cache management.
- Playlist-scoped cleanup for cache, favorites and playback history.
- Keystore decryption failures are surfaced to the user instead of being silently treated as empty data.
- Basic TV remote focus handling on key screens; full device-level navigation has not yet been verified.

## Not yet ready for release
- Complete and verify D-pad focus order, focus restoration, keyboard input and remote-control behavior on Android TV / Fire TV hardware.
- Add and verify launcher artwork, TV banner and store assets.
- Review network, playlist parsing and playback edge cases against real M3U and Xtream providers.
- Complete automated tests and a full Android build, then install and validate on phone and TV devices.
- Implement website licensing/activation integration before enabling paid-license enforcement.
- Review privacy, data export/reset and recovery flows for encrypted local data.

## Build policy
Feature-branch pushes and pull-request updates do not trigger CI builds. A build is intentionally deferred until the core app is genuinely usable and ready for device validation. Do not merge the development branch or trigger a release build without explicit approval.