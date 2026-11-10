# Azeyn Player

An IPTV player for Android phones and Android TV / Fire TV, built with Flutter.
Supports M3U playlists and Xtream Codes panels, with media_kit (VLC core) as the
primary player. This is your own app — not a clone of any existing product.

## Architecture

- **Android shell** (`android/.../MainActivity.kt`): hosts Flutter and exposes a
  single MethodChannel `com.azeyn.player/device` (MAC addresses, key injection,
  volume, media performance class). `BootReceiver.kt` adds opt-in auto-start for
  TV boxes.
- **Data layer** (`lib/data`): `M3uSource`, `XtreamSource`, `EpgXmltv` behind the
  `PlaylistSource` interface, exposed through `IptvRepository`.
- **Presentation** (`lib/presentation`): Home → Live TV grid → Player, with
  D-pad focus handling (`FocusableCard`) for remotes.
- **Platform bridge** (`lib/platform/device_channel.dart`): Dart wrapper for the
  native channel.

## First run (on your own machine)

This repo contains source only. Generate the platform wrappers, then fetch deps:

```bash
cd azeyn_player
# Generate android/ios/gradle wrappers for this package id, keeping lib/:
flutter create --org com.azeyn --project-name azeyn_player --platforms=android .
flutter pub get
flutter run
```

`flutter create` will NOT overwrite the files in `lib/`, the Kotlin sources, or
the manifest shown here if they already exist — but review the generated
`android/app/build.gradle*` and set `applicationId "com.azeyn.player"`,
`minSdkVersion 24`, `targetSdkVersion 36`.

## Tests

```bash
flutter test            # includes the offline M3U parser test
```

## Next steps / TODO

- [x] Broadcaster map (`broadcaster_map.dart`): per-league rights-holder table. Fixture→channel matching weights known broadcasters highest and flags them as "Likely broadcaster". Edit the table for your region/provider naming.

- [x] Real sports fixtures on Home via TheSportsDB (today's matches across several sports). Tapping a fixture opens a sheet of matching live channels from your catalogue (league + team name matching) and plays one. Full list on a dedicated screen. Default key is the shared test key '3' (rate-limited) — pass your own with `--dart-define=SPORTSDB_KEY=your_key`. App must reach www.thesportsdb.com.

- [x] "Trending now" row on Home via TMDB. Needs a free API key: run with `--dart-define=TMDB_API_KEY=your_key`. The app must reach api.themoviedb.org and image.tmdb.org. Tapping a title searches your Xtream catalogue and opens it if found.


- [x] Trailers on detail pages (youtube_player_iframe), from the panel's youtube_trailer field.

- [x] Movie & Series detail pages (plot, genre, cast, director, rating) via get_vod_info / get_series_info, with resume-aware Play and Favorite.

- [x] Continue watching (Home tab), persisted via `LibraryRepository`; player auto-resumes movies/episodes and saves progress. (Favorites still toggle in the player/detail; the Home row was replaced by Trending.)

- [x] VOD (movies) and Series (seasons/episodes) for Xtream, in a Live/Movies/Series tab shell after login.

- [x] Category filter in the Live TV grid (rail on TV, chips on phones), backed by `get_live_categories` / M3U `group-title`.

- [x] Xtream login screen (`lib/presentation/auth/xtream_login_screen.dart`), with saved credentials via `SourceStore`.
- [x] EPG now/next overlay in the player (`epg_overlay.dart`), fed by `XtreamEpgProvider` (get_short_epg) or `XmltvEpgProvider` (XMLTV file).
- QR login via `mobile_scanner` (permission already declared).
- Monetization via `in_app_purchase` — set up your OWN Play Billing products and
  server-side entitlement check. Do not reuse any third-party license system.

## Build the APK in the cloud (no PC needed)

A GitHub Actions workflow (`.github/workflows/build-apk.yml`) builds an
installable release APK on every push.

1. Create a GitHub repo and push this project (or upload the files via the web UI).
2. (Optional) Add repo secrets under Settings → Secrets and variables → Actions:
   - `TMDB_API_KEY` — enables the "Trending now" row.
   - `SPORTSDB_KEY` — your TheSportsDB key (defaults to the shared test key `3`).
3. Open the Actions tab → run "Build APK" (or just push to main).
4. When it finishes, download the `azeyn-player-apk` artifact, copy the APK to
   your phone, and install it (allow "install unknown apps").

The APK is signed with Flutter's default debug key — fine for personal
sideloading. For Play Store distribution, set up a real release keystore.

## Azeyn design system (v13)

The app now uses the official Azeyn Player concept styling:
- Palette: bg `#080B14`, surface `#111827`, elevated `#182238`, cyan `#00D4FF`
  (focus/live), violet `#7A00FF` (primary), lilac `#8A2BE2`, success `#28D7A0`,
  error `#FF5577` — all in `lib/core/brand.dart`.
- Typeface: Inter via `google_fonts` (fetched at runtime from fonts.gstatic.com;
  falls back to the system font offline). To ship Inter offline, add the ttf
  files under `assets/fonts/` and swap `GoogleFonts.interTextTheme` for a bundled
  family in `lib/core/theme.dart`.
- Gradient play logo + wordmark (`AzeynLogo`, `AzeynWordmark`, `AzeynHeader`).
- Cyan focus ring + glow on all focusable cards; quick-access cards on Home.

Concept screens — [x] onboarding + playlist manager. Still to build:
full EPG grid, richer player controls (seekbar/10s/audio/subtitles), and the
settings/license screens.

### Concept screens progress
- [x] Secure passwords (flutter_secure_storage / Keystore) and tablet layout (NavigationRail on wide screens).
- [x] Home content rows: Neu auf VOD + Neue Serien.
- [x] Global search (Live/Movies/Series) and "Meine Liste" (favorites + continue watching).
- [x] Borderless buttons/chips (no outlines).
- [x] Onboarding + Playlist manager (add/edit/delete, Xtream/M3U chooser, connection test, default, status badges). New app bootstrap: empty → onboarding, else → default playlist.
- [x] EPG screen (per-channel programme timeline, current show highlighted, category picker, tap to play live)
- [x] Player control bar (seekbar / ±10s / audio / subtitles / aspect / speed / fullscreen)
- [x] Settings + License (playback/language toggles, license card, website link, no in-app purchase)
- [x] Hero / Featured on Home (TMDB backdrop, Ansehen/Details → catalogue search)
