#!/usr/bin/env bash
# Builds the official Media3 FFmpeg audio extension from source:
# FFmpeg (LGPL, no --enable-gpl) with audio decoders only.
# Output: app/libs/media3-decoder-ffmpeg.aar (picked up by app/build.gradle.kts).
set -euo pipefail

MEDIA3_VERSION="${MEDIA3_VERSION:-1.11.1}"
FFMPEG_BRANCH="${FFMPEG_BRANCH:-release/6.0}"
MIN_API="${MIN_API:-24}"
DECODERS=(aac ac3 eac3 dca truehd mlp mp2 mp3 flac alac vorbis opus pcm_mulaw pcm_alaw)

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/app/libs/media3-decoder-ffmpeg.aar"
WORK="${RUNNER_TEMP:-/tmp}/media3-ffmpeg"
NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-}}"
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then echo "Android NDK not found"; exit 1; fi
echo "Media3 $MEDIA3_VERSION, FFmpeg $FFMPEG_BRANCH, NDK $NDK, decoders: ${DECODERS[*]}"

rm -rf "$WORK" && mkdir -p "$WORK"
git clone -q --depth 1 --branch "$MEDIA3_VERSION" https://github.com/androidx/media.git "$WORK/media"
MODULE="$WORK/media/libraries/decoder_ffmpeg/src/main"
git clone -q --depth 1 --branch "$FFMPEG_BRANCH" https://github.com/FFmpeg/FFmpeg.git "$MODULE/jni/ffmpeg"

(cd "$MODULE/jni" && ./build_ffmpeg.sh "$MODULE" "$NDK" linux-x86_64 "$MIN_API" "${DECODERS[@]}")
(cd "$WORK/media" && ./gradlew --no-daemon -q :lib-decoder-ffmpeg:assembleRelease)

AAR="$(find "$WORK" -name '*ffmpeg*release*.aar' | head -1)"
if [ -z "$AAR" ]; then echo "AAR not found"; exit 1; fi
mkdir -p "$(dirname "$OUT")"
cp "$AAR" "$OUT"
echo "FFmpeg extension: $OUT ($(du -h "$OUT" | cut -f1))"
