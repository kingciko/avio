package com.avio.player.ui

import android.app.ActivityManager
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import okio.Path.Companion.toOkioPath

/**
 * Posters and logos: memory + disk cache sized for the device class so older
 * TVs keep decoded bitmaps small and newer boxes still warm-cache covers.
 */
object ImageSetup {
    fun install(context: Context) {
        val low = DevicePerf.constrained(context)
        SingletonImageLoader.setSafe { ctx ->
            ImageLoader.Builder(ctx)
                .memoryCache {
                    val builder = MemoryCache.Builder()
                    if (low) {
                        // Weak boxes: 12 % of the app's memory, at most 32 MB of decoded images.
                        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                        builder.maxSizeBytes(minOf(am.memoryClass * 1024L * 1024L * 12 / 100, 32L * 1024 * 1024))
                    } else {
                        builder.maxSizePercent(ctx, 0.22)
                    }
                    builder.build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(ctx.cacheDir.resolve("image_cache").toOkioPath())
                        .maxSizeBytes(if (low) 128L * 1024 * 1024 else 512L * 1024 * 1024)
                        .build()
                }
                .crossfade(!low)
                .build()
        }
    }
}
