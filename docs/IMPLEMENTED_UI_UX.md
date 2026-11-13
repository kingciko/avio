# AZEYN Player UI/UX implementation

The supplied UI/UX pack is the visual direction for the Flutter implementation. It is not treated as a pixel-perfect asset bundle.

## Implemented in this branch

- Updated the shared AZEYN mark to a custom gradient play silhouette and refined two-tone wordmark.
- Expanded the Android TV/tablet navigation rail to full-width labelled navigation rows with visible selected/focus states.
- Reworked the hybrid Home hub with a featured content hero, equal Live TV / Movies / Series entry points, and a live-channel discovery row.
- Preserved the existing Xtream/M3U, EPG, playback and library flows rather than replacing working data features with static mockups.
- Existing global theme already uses the concept palette and Inter; shared components inherit those tokens.

## Visual direction

- Background: #080B14
- Surface: #111827
- Elevated surface: #182238
- Primary accent: #7A00FF
- Secondary accent: #00D4FF
- Secondary text: #AAB4C8
- Typography: Inter
- Cards: 16–22 dp radius, restrained borders, sparse glow
- TV navigation: D-pad focus ring and full-width labels
- Mobile navigation: bottom navigation, touch-sized actions

## Assets

The repository's Flutter mark is vector-painted in `lib/core/brand.dart`, so it scales cleanly without a raster logo dependency. The supplied concept-board PNGs remain reference material; their poster imagery is placeholder artwork and must not be shipped as licensed content.

## Follow-up work

1. Run CI (Flutter analyze, tests, APK build) and resolve any failures.
2. Verify layouts on a 1080p Android TV and narrow/large Android phones.
3. Continue the screen-by-screen polish for playlist onboarding, EPG grid, VOD detail, player overlays and settings.
4. Replace all concept placeholder artwork with content supplied by the user or properly licensed sources.
5. Prepare Android adaptive launcher icon and Play Store assets from final vector artwork.
