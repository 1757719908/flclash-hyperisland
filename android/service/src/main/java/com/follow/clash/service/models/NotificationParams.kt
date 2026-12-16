package com.follow.clash.service.models

data class NotificationParams(
    val title: String = "FlClash",
    val stopText: String = "STOP",
    val onlyStatisticsProxy: Boolean = false,
    val showStopAction: Boolean = true,
    // Xiaomi Hyper Island (超级岛) options, mirrored from the app's settings.
    val islandEnable: Boolean = false,
    val islandGroup: String = "",
    val islandNode: String = "",
    val islandNodeCount: Int = 0,
    val islandDelay: Int = 0,
    // ARGB primary color of the current FlClash theme, for the island's expanded card.
    val islandColor: Int = 0xFF4C8DFF.toInt(),
)
