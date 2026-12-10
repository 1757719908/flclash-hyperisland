package com.follow.clash.common

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

object GlobalState : CoroutineScope by CoroutineScope(SupervisorJob() + Dispatchers.Default) {
    const val NOTIFICATION_CHANNEL = "FlClash"
    const val NOTIFICATION_ID = 1
    // The Super Island card is its own notification on its own channel: HyperOS only
    // promotes a focus notification posted on a default-importance, silent channel, and
    // keeping it separate leaves the foreground notification exactly as it was.
    const val ISLAND_CHANNEL = "FlClashIsland"
    const val ISLAND_NOTIFICATION_ID = 1001
    // The "super island unavailable" diagnostic must NOT reuse the island id: a status
    // notification sitting under 1001 makes IslandStub.isShowing() think the island is
    // already up and skip publishing, which is why the disconnected island never appeared.
    const val ISLAND_HINT_NOTIFICATION_ID = 1002
    private const val ANY_PID = 0
    private const val EVERY_EXIT_RECORD = 0

    val packageName: String
        get() = application.packageName

    val receiveBroadcastPermission: String
        get() = "$packageName.permission.RECEIVE_BROADCASTS"

    val application: Application
        get() = checkNotNull(appInstance) { "GlobalState is not initialized" }

    @Volatile
    private var appInstance: Application? = null

    fun init(application: Application) {
        appInstance = application
    }

    fun log(text: String) {
        Log.d("FlClash", text)
    }

    fun lastExitInfo(): Map<String, Any?>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val manager = application.getSystemService(ActivityManager::class.java) ?: return null
        val info = runCatching {
            manager.getHistoricalProcessExitReasons(
                application.packageName,
                ANY_PID,
                EVERY_EXIT_RECORD,
            )
        }.getOrNull()?.firstOrNull { it.processName == application.packageName } ?: return null
        return mapOf(
            "reason" to info.reason,
            "timestamp" to info.timestamp,
            "description" to info.description,
        )
    }
}
