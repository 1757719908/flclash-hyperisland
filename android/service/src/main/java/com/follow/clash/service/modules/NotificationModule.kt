package com.follow.clash.service.modules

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
import com.follow.clash.service.R
import com.follow.clash.service.ServiceConfig
import com.follow.clash.service.idleSpeedText
import com.follow.clash.service.speedTexts
import com.follow.clash.service.trafficFlow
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

private data class ExtendedNotificationParams(
    val params: NotificationParams,
    val contentText: String,
) {
    val title: String get() = params.title
    val stopText: String get() = params.stopText
    val showStopAction: Boolean get() = params.showStopAction
}

private fun NotificationParams.extended(speedText: String) =
    ExtendedNotificationParams(this, speedText)

@OptIn(ExperimentalCoroutinesApi::class)
internal class NotificationModule(
    private val service: Service,
    private val scope: CoroutineScope,
) : ServiceModule {
    // 096's Core exposes traffic only as a watch flow; keep the latest numeric sample
    // for the island's up/down rows while the text flow drives the foreground notification.
    @Volatile
    private var latestTraffic: Traffic = Traffic(0, 0)

    private val connectedAt = SystemClock.elapsedRealtime()

    @Volatile
    private var islandShown = false

    private var lastIslandFrameAt = 0L

    override fun start() {
        service.ensureNotificationChannel()
        val initial = ServiceConfig.notificationParams.value
        update(initial.extended(idleSpeedText))
        scope.launch {
            // Numeric traffic for the island, reopened whenever the statistics scope
            // changes. Independent of the foreground notification's text flow.
            ServiceConfig.notificationParams
                .map { it.onlyStatisticsProxy }
                .distinctUntilChanged()
                .flatMapLatest { only -> trafficFlow(only) }
                .collect { sample -> latestTraffic = sample }
        }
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
                val params = ServiceConfig.notificationParams
                combine(
                    tickFlow(),
                    params
                        .map { it.onlyStatisticsProxy }
                        .distinctUntilChanged()
                        .flatMapLatest { only -> speedTexts(only) },
                    params,
                ) { _, speedText, current -> current.extended(speedText) }
                    .collect { value ->
                        // No distinctUntilChanged: the island must be re-posted on every
                        // tick so a stale 未连接 frame from app startup is overwritten.
                        update(value)
                    }
            }
        }
    }

    private fun tickFlow() = flow {
        while (true) {
            delay(1_000)
            emit(Unit)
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

    private fun islandSnapshot(params: NotificationParams): IslandSnapshot {
        // 096's Core has no single-shot traffic/total/connection-count calls, so the island
        // only reads the up/down rows from the live watch; other rows come from params.
        return IslandSnapshot(speed = latestTraffic, total = null, connections = -1)
    }

    private fun update(params: ExtendedNotificationParams) {
        val notification = with(notificationBuilder) {
            setContentTitle(params.title)
            setContentText(params.contentText)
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
        val snapshot = islandSnapshot(params)
        val selected = IslandSelection.read(service)
        val elapsed = now - connectedAt
        val rows = selected.map { islandRow(it, params, snapshot) }
        val status = IslandPublisher.status(service)
        val state = if (elapsed < CONNECTED_HOLD_MILLIS || rows.isEmpty()) {
            IslandState.connected(selected, status, params.islandColor)
        } else {
            val intervalSeconds = IslandSelection.readInterval(service)
            val span = if (rows.size > 1) intervalSeconds * 1_000L else 0L
            val index = if (span == 0L) 0 else ((elapsed - CONNECTED_HOLD_MILLIS) / span).toInt()
            IslandState.data(
                islandFrame(rows, selected, index),
                selected,
                status,
                params.islandColor,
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
        IslandPublisher.markDisconnected()
        if (IslandStub.isUiVisible()) {
            IslandStub.publish(service, force = true)
        } else {
            IslandStub.dismiss(service)
        }
    }

    private companion object {
        const val CONNECTED_HOLD_MILLIS = 6_000L
        const val ISLAND_FRAME_MILLIS = 2_000L
    }
}
