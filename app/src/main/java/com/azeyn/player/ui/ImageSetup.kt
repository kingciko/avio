package com.azeyn.player.ui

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
                    MemoryCache.Builder()
                        .maxSizePercent(ctx, if (low) 0.12 else 0.22)
                        .build()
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
