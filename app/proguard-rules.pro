# Names stay readable (crash reports, reflection in libraries); code is still
# shrunk and optimised.
-dontobfuscate

# NewPipeExtractor (YouTube trailers): JavaScript engine and time patterns are
# used via reflection.
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.**
-dontwarn org.mozilla.classfile.**
-keep class org.ietf.jgss.** { *; }
-dontwarn org.ietf.jgss.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn java.beans.**
-dontwarn javax.annotation.**
-dontwarn com.google.re2j.**
-dontwarn org.jsoup.**

# OkHttp optional platforms.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Our data classes are read from JSON by hand; keep them intact anyway.
-keep class com.azeyn.player.data.** { *; }

# Missing optional classes must not break the build.
-ignorewarnings

# FFmpeg audio decoders are loaded by DefaultRenderersFactory via reflection.
-keep class androidx.media3.decoder.ffmpeg.** { *; }
