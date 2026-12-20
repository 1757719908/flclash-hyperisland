package com.follow.clash.service.island

import android.content.Context
import android.content.Context.MODE_PRIVATE
import org.json.JSONObject

/**
 * The island switch as it survives a process restart.
 *
 * [com.follow.clash.service.ServiceConfig] only holds what Flutter pushed since this process
 * started, and its default is "off". Anything that runs before Flutter has pushed a state —
 * the application's own onCreate, a service that was restarted by the system — would read
 * that default and mistake "not told yet" for "switched off". Flutter persists the same
 * state to its own preferences, so that copy is the one to trust while the live one is
 * still untouched.
 */
internal object IslandPrefs {
    private const val PREFERENCES = "FlutterSharedPreferences"
    private const val KEY_SHARED_STATE = "flutter.sharedState"
    private const val KEY_ISLAND_ENABLE = "islandEnable"

    fun isIslandEnabled(context: Context): Boolean = runCatching {
        val json = context.applicationContext
            .getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            .getString(KEY_SHARED_STATE, null)
            // No persisted state yet (fresh install / first launch before Flutter saves):
            // treat the island as enabled so the 未连接 card still appears. An explicit
            // "off" is always present in a saved state and is respected below.
            ?: return true
        JSONObject(json).optBoolean(KEY_ISLAND_ENABLE, true)
    }.getOrDefault(true)
}
