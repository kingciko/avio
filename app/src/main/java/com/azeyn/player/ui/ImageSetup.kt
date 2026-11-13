package com.azeyn.player.ui

import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import okio.Path.Companion.toOkioPath

/**
 * Posters and logos: a quarter of the app's memory for decoded images and
 * 512 MB on disk, so covers seen once appear instantly afterwards.
 */
object ImageSetup {
    fun install(context: Context) {
        SingletonImageLoader.setSafe { ctx ->
            ImageLoader.Builder(ctx)
                .memoryCache { MemoryCache.Builder().maxSizePercent(ctx, 0.25).build() }
                .diskCache {
                    DiskCache.Builder()
                        .directory(ctx.cacheDir.resolve("image_cache").toOkioPath())
                        .maxSizeBytes(512L * 1024 * 1024)
                        .build()
                }
                .build()
        }
    }
}
