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
    // The Core's own setup params, handed on as Flutter wrote them.
    val setupParams: JsonObject? = null,
    // Xiaomi Hyper Island (超级岛) options, mirrored from the app's settings.
    val islandEnable: Boolean = false,
    val islandGroup: String = "",
    val islandNode: String = "",
    val islandNodeCount: Int = 0,
    val islandDelay: Int = 0,
    // ARGB primary color of the current FlClash theme, for the island's expanded card.
    val islandColor: Int = 0xFF4C8DFF.toInt(),
)

data class RunObservation(val options: VpnOptions, val startedAt: Long)
