package com.follow.clash.service.modules

import android.app.Notification
import android.app.Notification.FOREGROUND_SERVICE_IMMEDIATE
import android.app.Service
import android.app.Service.STOP_FOREGROUND_REMOVE
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import com.follow.clash.common.Components
import com.follow.clash.common.GlobalState
import com.follow.clash.common.QuickAction
import com.follow.clash.common.ensureNotificationChannel
import com.follow.clash.common.quickIntent
import com.follow.clash.common.receiveBroadcastFlow
import com.follow.clash.common.startForeground
import com.follow.clash.common.toPendingIntent
import com.follow.clash.core.Core
import com.follow.clash.service.R
import com.follow.clash.service.ServiceConfig
import com.follow.clash.service.SpeedTextReader
import com.follow.clash.service.island.IslandPublisher
import com.follow.clash.service.island.IslandSelection
import com.follow.clash.service.island.IslandState
import com.follow.clash.service.island.IslandStub
import com.follow.clash.service.models.IslandSnapshot
import com.follow.clash.service.models.NotificationParams
import com.follow.clash.service.models.Traffic
import com.follow.clash.service.models.islandFrame
import com.follow.clash.service.models.islandFullText
import com.follow.clash.service.models.islandRow
import com.google.gson.Gson
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

private data class ExtendedNotificationParams(
    val params: NotificationParams,
) {
    val title: String get() = params.title
    val stopText: String get() = params.stopText
    val showStopAction: Boolean get() = params.showStopAction
}

internal class NotificationModule(
    private val service: Service,
    private val scope: CoroutineScope,
) : ServiceModule {
    private val speedTexts = SpeedTextReader()
    private val gson = Gson()

    // connection.count answers on the Core's own goroutine, so the last answer
    // is cached and read a tick late instead of blocking the update loop.
    private val connectionCount = AtomicInteger(-1)

    // The island says 已连接 for the first seconds of a session and only then starts
    // rotating data, so the session start is the reference point for both.
    private val connectedAt = SystemClock.elapsedRealtime()

    @Volatile
    private var islandShown = false

    private var lastIslandFrameAt = 0L

    private val NotificationParams.extended: ExtendedNotificationParams
        get() = ExtendedNotificationParams(this)

    override fun start() {
        service.ensureNotificationChannel()
        val initial = ServiceConfig.notificationParams.value
        update(initial.extended, speedTexts.read(initial.onlyStatisticsProxy))
        scope.launch {
            // Some ROMs, vivo's among them, drop updates posted behind the
            // keyguard, so unlocking restarts the loop to post once more.
            // SystemUI, an app, sends USER_PRESENT, which a receiver that is
            // not exported never gets; all three actions are protected.
            service.receiveBroadcastFlow(exported = true) {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }.map { intent ->
                intent.action != Intent.ACTION_SCREEN_OFF
            }.onStart {
                emit(isScreenOn())
            }.collectLatest { screenOn ->
                if (!screenOn) return@collectLatest
                combine(
                    flow {
                        while (true) {
                            delay(1_000)
                            emit(Unit)
                        }
                    },
                    ServiceConfig.notificationParams,
                ) { _, params ->
                    params.extended to speedTexts.read(params.onlyStatisticsProxy)
                }.collect { (params, contentText) ->
                    // No distinctUntilChanged: the island must be re-posted on every tick
                    // so a stale "未连接" frame (e.g. from MainActivity.onResume at launch)
                    // is continuously overwritten by this authoritative connected/data frame.
                    update(params, contentText)
                }
            }
        }
    }

    private fun isScreenOn() =
        service.getSystemService<PowerManager>()?.isInteractive ?: true

    private val notificationBuilder: NotificationCompat.Builder by lazy {
        val intent = Intent().setComponent(Components.mainActivity)

        NotificationCompat.Builder(
            service,
            GlobalState.NOTIFICATION_CHANNEL,
        ).apply {
            setSmallIcon(R.drawable.ic_service)
            setContentTitle("FlClash")
            setContentIntent(intent.toPendingIntent)
            setPriority(NotificationCompat.PRIORITY_LOW)
            setCategory(NotificationCompat.CATEGORY_SERVICE)
            setOngoing(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                foregroundServiceBehavior = FOREGROUND_SERVICE_IMMEDIATE
            }
            setShowWhen(true)
            setOnlyAlertOnce(true)
        }
    }

    private val stopIntent by lazy { QuickAction.STOP.quickIntent.toPendingIntent }

    private fun readTotalTraffic(onlyStatisticsProxy: Boolean): Traffic? {
        return runCatching {
            gson.fromJson(Core.getTotalTraffic(onlyStatisticsProxy), Traffic::class.java)
        }.getOrNull()
    }

    private fun refreshConnectionCount() {
        runCatching {
            Core.invokeMethod("""{"method":"connection.count"}""") { result ->
                runCatching {
                    val value = org.json.JSONObject(result?.decodeToString() ?: return@runCatching)
                        .optInt("result", -1)
                    connectionCount.set(value)
                }
            }
        }
    }

    private fun islandSnapshot(params: NotificationParams): IslandSnapshot = IslandSnapshot(
        speed = runCatching {
            gson.fromJson(
                Core.getTraffic(params.onlyStatisticsProxy),
                Traffic::class.java,
            )
        }.getOrNull(),
        total = readTotalTraffic(params.onlyStatisticsProxy),
        connections = connectionCount.get(),
    )

    private fun update(params: ExtendedNotificationParams, contentText: String) {
        val notification = with(notificationBuilder) {
            setContentTitle(params.title)
            setContentText(contentText)
            clearActions()
            if (params.showStopAction) {
                addAction(0, params.stopText, stopIntent)
            }
            build()
        }
        // The foreground notification stays exactly what it always was; the island is a
        // second, separate notification that happens to sit on top of it.
        service.startForeground(notification)
        publishIsland(params.params)
    }

    private fun publishIsland(params: NotificationParams) {
        if (!params.islandEnable) {
            if (islandShown) {
                islandShown = false
                IslandPublisher.dismiss(service)
            }
            return
        }
        if (!IslandPublisher.canPublish(service)) {
            if (islandShown) {
                islandShown = false
                IslandPublisher.dismiss(service)
            }
            IslandPublisher.hintUnavailable(service)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (lastIslandFrameAt != 0L && now - lastIslandFrameAt < ISLAND_FRAME_MILLIS) return
        lastIslandFrameAt = now
        refreshConnectionCount()
        val snapshot = islandSnapshot(params)
        val selected = IslandSelection.read(service)
        val elapsed = now - connectedAt
        // 已连接 holds for the opening seconds of a session. After that the card shows data
        // only if a row is selected; with nothing selected it simply stays on 已连接.
        val rows = selected.map { islandRow(it, params, snapshot) }
        val status = IslandPublisher.status(service)
        val state = if (elapsed < CONNECTED_HOLD_MILLIS || rows.isEmpty()) {
            IslandState.connected(selected, status, params.islandColor)
        } else {
            // Two or more rows rotate at the user's chosen interval; a single row is held,
            // so the card only changes when its numbers do.
            val intervalSeconds = IslandSelection.readInterval(service)
            val span = if (rows.size > 1) intervalSeconds * 1_000L else 0L
            val index = if (span == 0L) 0 else ((elapsed - CONNECTED_HOLD_MILLIS) / span).toInt()
            IslandState.data(
                islandFrame(rows, selected, index),
                selected,
                status,
                params.islandColor,
                // The collapsed pill rotates one row; the expanded card shows them all.
                fullText = islandFullText(rows, selected),
            )
        }
        islandShown = true
        IslandPublisher.show(service, state)
    }

    @Suppress("DEPRECATION")
    override fun stop() {
        islandShown = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            service.stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            service.stopForeground(true)
        }
        // Put the disconnected card back immediately, even though the last data frame is
        // still posted — force refreshes that frozen frame into 未连接. Mark the guard off
        // first so the stub is actually allowed to post.
        IslandPublisher.markDisconnected()
        IslandStub.publish(service, force = true)
    }

    private companion object {
        /** 已连接 is held this long at the start of a session before data takes over. */
        const val CONNECTED_HOLD_MILLIS = 6_000L

        /** The rotation interval is user-configurable; see IslandSelection.readInterval. */

        /** How often the numbers inside the current row are re-read. */
        const val ISLAND_FRAME_MILLIS = 2_000L
    }
}
