package com.follow.clash.models

import com.follow.clash.service.models.VpnOptions
import com.google.gson.JsonObject

data class SharedState(
    val startTip: String = "Starting VPN...",
    val stopTip: String = "Stopping VPN...",
    val currentProfileName: String = "FlClash",
    val stopText: String = "Stop",
    val onlyStatisticsProxy: Boolean = false,
    val showStopAction: Boolean = true,
    val mitm: Boolean = false,
    val vpnOptions: VpnOptions? = null,
    /** Where the controller listens, empty when it is closed. */
    val externalController: String = "",
    val externalControllerCors: Boolean = false,
    // Xiaomi Hyper Island (超级岛) options, mirrored from the app's settings.
    val islandEnable: Boolean = true,
    val islandGroup: String = "",
    val islandNode: String = "",
    val islandNodeCount: Int = 0,
    val islandDelay: Int = 0,
    // ARGB primary color of the current FlClash theme, for the island's expanded card.
    val islandColor: Int = 0xFF4C8DFF.toInt(),
)

/**
 * What a start without Flutter takes from the preferences: the shared state, and the setup an app from
 * before saved, which the Core runs only for a home where it has saved none.
 */
data class StoredState(val shared: SharedState = SharedState(), val legacySetup: JsonObject? = null)

data class RunObservation(val options: VpnOptions, val startedAt: Long)
