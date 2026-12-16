package com.follow.clash.service.island

import android.app.NotificationManager
import android.content.Context
import com.follow.clash.common.GlobalState
import com.follow.clash.service.ServiceConfig

/**
 * The card that is on screen before the VPN is up. FlClash has no notification of its own
 * while it is disconnected, and the island only exists as long as one is posted, so this
 * puts the island notification back in its disconnected shape: the app icon and 未连接,
 * at the narrow width, centred.
 */
object IslandStub {
    @Volatile
    private var uiVisible = false

    fun setUiVisible(visible: Boolean) {
        uiVisible = visible
    }

    fun isUiVisible(): Boolean = uiVisible

    /**
     * @param force true when called right after a disconnect: the last data frame is still
     * posted under the same notification id, so the isShowing guard would skip the refresh
     * and leave that frame frozen on screen. Forcing bypasses the guard and overwrites it
     * with 未连接. App startup keeps force=false so an already-running service is left alone.
     */
    fun publish(context: Context, force: Boolean = false) {
        if (!uiVisible) return
        // The setting has to win over the stub: turning the island off must remove the card
        // too, and stop() calls this after every disconnect. It is read from the persisted
        // copy because this also runs at process start, before Flutter has pushed anything
        // into ServiceConfig — whose fresh default is "off", not "not chosen yet".
        if (!islandEnabled(context)) return
        if (!IslandPublisher.canPublish(context)) return
        // Never let the disconnected stub replace a live 已连接/data card. The app's onResume
        // can still read STOPPED while the VPN service is actually up; without this guard it
        // force-posts 未连接 over the correct card. The service re-posts its authoritative
        // frame every tick, so once connected this card always wins.
        if (IslandPublisher.isConnectedFrameActive()) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!force && isShowing(manager, context)) return
        IslandPublisher.show(
            context,
            IslandState.disconnected(
                selected = IslandSelection.read(context),
                status = IslandPublisher.status(context),
            ),
        )
    }

    fun dismiss(context: Context) {
        if (IslandPublisher.isConnectedFrameActive()) return
        IslandPublisher.dismiss(context)
    }

    /**
     * The persisted switch wins while it exists; with no persisted state at all the island
     * is on, because the setting it mirrors defaults to on and a card that never appears is
     * indistinguishable from a broken one.
     */
    private fun islandEnabled(context: Context): Boolean {
        val pushed = ServiceConfig.notificationParams.value.islandEnable
        if (pushed) return true
        return IslandPrefs.isIslandEnabled(context)
    }

    private fun isShowing(manager: NotificationManager, context: Context): Boolean =
        runCatching {
            manager.activeNotifications.any {
                it.id == GlobalState.ISLAND_NOTIFICATION_ID &&
                    it.packageName == context.packageName
            }
        }.getOrDefault(false)
}
