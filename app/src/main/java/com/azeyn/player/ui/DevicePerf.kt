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
}