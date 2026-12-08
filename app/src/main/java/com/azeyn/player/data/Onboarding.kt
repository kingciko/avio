package com.azeyn.player.data

import android.content.Context

/**
 * First-run gates: profile setup once, then playlist/Xtream until at least one
 * source exists. Profile completion is stored; playlist presence is checked live.
 */
object Onboarding {
    private const val PREFS = "azeyn_onboarding"
    private const val KEY_PROFILE_DONE = "profile_setup_done"

    fun isProfileDone(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PROFILE_DONE, false)

    fun markProfileDone(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PROFILE_DONE, true).apply()
    }
}