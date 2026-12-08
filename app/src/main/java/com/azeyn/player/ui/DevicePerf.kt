package com.azeyn.player.ui

import android.app.ActivityManager
import android.content.Context

/**
 * Cheap device class for older TVs / low-RAM boxes. Cached for the process
 * lifetime so every screen can skip video wallpaper, blur, heavy shadows and
 * extra network work without re-probing ActivityManager.
 */
object DevicePerf {
    @Volatile
    private var constrained: Boolean? = null

    /** True on low-RAM / ~3 GB and below devices where UI jank shows first. */
    fun constrained(context: Context): Boolean {
        constrained?.let { return it }
        val app = context.applicationContext
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val low = am.isLowRamDevice ||
            am.memoryClass <= 256 ||
            (mem.totalMem in 1 until 3L * 1024 * 1024 * 1024)
        constrained = low
        return low
    }

    fun lightEffects(context: Context): Boolean = constrained(context)

    /**
     * Max video size for full-screen Live/VOD on this box. Constrained devices
     * stay at 720p so the hardware decoder does not choke on 1080p/4K ABR.
     */
    fun maxVideoSize(context: Context): Pair<Int, Int> =
        if (constrained(context)) 1280 to 720 else Int.MAX_VALUE to Int.MAX_VALUE

    /**
     * Tighter cap for the small Live-TV preview pane — decoding UHD into a
     * postage-stamp surface wastes decoder bandwidth on weak boxes.
     */
    fun previewMaxVideoSize(context: Context): Pair<Int, Int> =
        if (constrained(context)) 854 to 480 else 1280 to 720
}
