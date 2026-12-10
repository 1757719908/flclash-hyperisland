package com.follow.clash.service.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap
import com.follow.clash.common.Components
import com.follow.clash.common.GlobalState
import com.follow.clash.service.R
import com.follow.clash.service.models.CONNECTED_TEXT
import com.follow.clash.service.models.DISCONNECTED_TEXT
import org.json.JSONArray
import org.json.JSONObject
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** One line the island shows. Only the text is ours; the layout is the system's. */
/**
 * One data row. The card is sized against every metric's sample at once, not against this
 * text, so neither the numbers in this row nor which rows are selected can widen it.
 */
internal data class IslandRow(
    val title: String,
    val content: String = "",
)

/**
 * The three card shapes. The system sizes the card to its content, so the shape is what
 * controls the width: the statuses are one short line, and data is always the long line,
 * padded to one width in [com.follow.clash.service.models.islandFrame].
 */
internal enum class IslandTier { DISCONNECTED, CONNECTED, DATA }

/** Everything the card needs for one frame. */
internal data class IslandState(
    val tier: IslandTier,
    /** The collapsed-pill line. Rotates one metric at a time. */
    val text: String,
    /** The expanded-card line. Holds every selected metric at once, no rotation. */
    val fullText: String = text,
    val selected: List<IslandMetric>,
    val status: String,
    // ARGB (0xAARRGGBB) theme color. Only the expanded card uses it; the two small
    // statuses keep the system's own look. Defaults to FlClash's original blue.
    val color: Int = DEFAULT_ISLAND_COLOR,
) {
    val expanded: Boolean get() = tier == IslandTier.DATA

    /** True when the app is in dark mode; Flutter encodes it in the alpha byte. */
    val dark: Boolean get() = ((color ushr 24) and 0xFF) == 0xFE

    companion object {
        const val DEFAULT_ISLAND_COLOR = 0xFF4C8DFF.toInt()

        fun disconnected(
            selected: List<IslandMetric>,
            status: String,
            color: Int = DEFAULT_ISLAND_COLOR,
        ) = IslandState(
            tier = IslandTier.DISCONNECTED,
            text = DISCONNECTED_TEXT,
            selected = selected,
            status = status,
            color = color,
        )

        fun connected(
            selected: List<IslandMetric>,
            status: String,
            color: Int = DEFAULT_ISLAND_COLOR,
        ) = IslandState(
            tier = IslandTier.CONNECTED,
            text = CONNECTED_TEXT,
            selected = selected,
            status = status,
            color = color,
        )

        fun data(
            text: String,
            selected: List<IslandMetric>,
            status: String,
            color: Int = DEFAULT_ISLAND_COLOR,
            fullText: String = text,
        ) = IslandState(
            tier = IslandTier.DATA,
            text = text,
            fullText = fullText,
            selected = selected,
            status = status,
            color = color,
        )
    }
}

/**
 * Posts the HyperOS Super Island card as its own notification, the way
 * github.com/HuberHaYu/Xiaomi-SuperIsland-Playground does it: a default-importance silent
 * channel, a FocusTemplate V3 payload with three picture keys, and a post wrapped in the
 * short XMSF validation window HyperOS checks a focus notification against.
 *
 * Nothing is registered with Xiaomi, and no root, Shizuku or second app is involved: the
 * only privileged-looking step is one hidden ConnectivityManager call, reached through
 * HiddenApiBypass inside this app's own process.
 */
internal object IslandPublisher {
    private const val KEY_PARAM = "miui.focus.param"
    private const val KEY_PICS = "miui.focus.pics"
    private const val KEY_LOGO = "miui.focus.pic_island_logo"
    private const val KEY_PRIMARY = "miui.focus.pic_island_primary"
    private const val KEY_SECONDARY = "miui.focus.pic_island_secondary"
    private const val KEY_UPDATE_NO_FLOAT = "miui.island.updateNoFloat"
    private const val KEY_FIRST_FLOAT = "miui.island.firstFloat"
    private const val KEY_ENABLE_FLOAT = "miui.enableFloat"
    private const val KEY_REQUEST_PROMOTED = "android.requestPromotedOngoing"

    /**
     * Notification.FLAG_PROMOTED_ONGOING, spelled out because the constant only exists from
     * API 36 while this app ships down to 24. The focus plugin requires it on the posted
     * record; without it the card is parsed but never handed to the island.
     */
    private const val FLAG_PROMOTED_ONGOING = 0x40000

    private const val V3_SERIAL =
        "com.xzakota.hyper.notification.focus.FocusNotification.FocusTemplateFactory.V3"
    private const val BUSINESS = "custom_island"

    /** The Focus payload takes colors as #RRGGBB strings; state.color is 0xAARRGGBB. */
    private fun hexColor(argb: Int): String =
        "#${String.format("%06X", argb and 0x00FFFFFF)}"

    /** A darker shade of the theme color for the pressed state of the action buttons. */
    private fun pressedColor(argb: Int): String {
        val r = ((argb shr 16) and 0xFF) * 0.78f
        val g = ((argb shr 8) and 0xFF) * 0.78f
        val b = (argb and 0xFF) * 0.78f
        val dark = (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
        return "#${String.format("%06X", dark and 0x00FFFFFF)}"
    }

    private const val XMSF_PACKAGE = "com.xiaomi.xmsf"
    private const val FOCUS_PROTOCOL_SETTING = "notification_focus_protocol"
    private const val ISLAND_FEATURE_PROPERTY = "persist.sys.feature.island"
    private const val VALIDATION_WINDOW_MS = 220L
    private const val MAX_PARAMETER_BYTES = 3_072
    private const val TAG = "IslandPublisher"

    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "island-publisher").apply { isDaemon = true }
    }
    private val channelReady = AtomicBoolean(false)
    private val hintShown = AtomicBoolean(false)

    /**
     * The tier of the last frame the VPN service posted. App and service run in the same
     * process, so this is the authoritative signal that the island currently shows a live
     * 已连接/data card. The disconnected stub must never overwrite that card — doing so is
     * what produced "connected but shows 未连接" when [com.follow.clash.MainActivity.onResume]
     * ran while ServiceState still read STOPPED.
     */
    @Volatile
    private var lastPublishedTier: IslandTier? = null

    /** True while the last authoritative frame is connected or data. */
    fun isConnectedFrameActive(): Boolean =
        lastPublishedTier == IslandTier.CONNECTED || lastPublishedTier == IslandTier.DATA

    /** Called by the service on stop so the disconnected stub may take over again. */
    fun markDisconnected() {
        lastPublishedTier = IslandTier.DISCONNECTED
    }

    /** Short, greppable summary of why the card can or cannot be published. */
    fun status(context: Context): String {
        val protocol = runCatching {
            Settings.System.getInt(context.contentResolver, FOCUS_PROTOCOL_SETTING, 0)
        }.getOrDefault(0)
        val xmsf = if (xmsfUid(context) != null) "X+" else "X-"
        val aurogon = if (hasAurogonMethod(context)) "A+" else "A-"
        val feature = runCatching {
            HiddenApiBypass.invoke(
                Class.forName("android.os.SystemProperties"),
                null,
                "getBoolean",
                ISLAND_FEATURE_PROPERTY,
                true,
            ) as? Boolean
        }.getOrNull()
        val island = when (feature) {
            null -> "I?"
            true -> "I+"
            false -> "I-"
        }
        return "P$protocol $xmsf $aurogon $island"
    }

    /** True when the device speaks the focus protocol the V3 payload needs. */
    fun canPublish(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        if (!Build.MANUFACTURER.orEmpty().lowercase().contains("xiaomi")) return false
        val protocol = runCatching {
            Settings.System.getInt(context.contentResolver, FOCUS_PROTOCOL_SETTING, 0)
        }.getOrDefault(0)
        if (protocol < 3) return false
        if (xmsfUid(context) == null) return false
        return hasAurogonMethod(context)
    }

    /** Posts one frame of the card, on the publisher thread, inside the validation window. */
    fun show(context: Context, state: IslandState) {
        // Record the tier synchronously so a stub published on the same thread cannot race
        // past this frame before the worker runs.
        lastPublishedTier = state.tier
        val appContext = context.applicationContext
        worker.execute {
            runCatching {
                if (!canPublish(appContext)) {
                    Log.i(TAG, "island skipped: ${status(appContext)}")
                    return@execute
                }
                ensureChannel(appContext)
                val notification = build(appContext, state)
                val armed = setXmsfBlocked(appContext, true)
                try {
                    notificationManager(appContext)
                        ?.notify(GlobalState.ISLAND_NOTIFICATION_ID, notification)
                    Thread.sleep(VALIDATION_WINDOW_MS)
                } finally {
                    if (armed && !setXmsfBlocked(appContext, false)) {
                        Log.w(TAG, "HyperOS did not restore the XMSF rule")
                    }
                }
                Log.d(TAG, "island posted: ${state.tier} ${state.text} | ${status(appContext)}")
            }.onFailure { error ->
                Log.w(TAG, "Unable to post the Super Island card", error)
            }
        }
    }

    fun dismiss(context: Context) {
        val appContext = context.applicationContext
        worker.execute {
            runCatching {
                notificationManager(appContext)?.cancel(GlobalState.ISLAND_NOTIFICATION_ID)
            }
        }
    }

    /**
     * Says why the card cannot be published, once per run, as a plain dismissible
     * notification. Without it a rejected device looks exactly like nothing happening.
     */
    fun hintUnavailable(context: Context) {
        if (!hintShown.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        worker.execute {
            runCatching {
                ensureChannel(appContext)
                val report = status(appContext)
                val notification = NotificationCompat.Builder(
                    appContext,
                    GlobalState.ISLAND_CHANNEL,
                )
                    .setSmallIcon(R.drawable.ic_service)
                    .setContentTitle("超级岛不可用")
                    .setContentText(report)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(report))
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setSilent(true)
                    .build()
                notificationManager(appContext)
                    ?.notify(GlobalState.ISLAND_HINT_NOTIFICATION_ID, notification)
                Log.i(TAG, "island unavailable: $report")
            }
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!channelReady.compareAndSet(false, true)) return
        val manager = notificationManager(context) ?: return
        if (manager.getNotificationChannel(GlobalState.ISLAND_CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                GlobalState.ISLAND_CHANNEL,
                "FlClash 超级岛",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "HyperOS 焦点通知"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
    }

    private fun build(context: Context, state: IslandState): Notification {
        val contentIntent = PendingIntent.getActivity(
            context,
            GlobalState.ISLAND_NOTIFICATION_ID,
            Intent().setComponent(Components.mainActivity),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pictures = Bundle().apply {
            val icon = appIcon(context)
            putParcelable(KEY_LOGO, icon)
            putParcelable(KEY_PRIMARY, icon)
            putParcelable(KEY_SECONDARY, icon)
        }
        val extras = Bundle().apply {
            putString(KEY_PARAM, buildParameter(context, state))
            putBundle(KEY_PICS, pictures)
            putBoolean(KEY_UPDATE_NO_FLOAT, true)
            putBoolean(KEY_FIRST_FLOAT, false)
            putBoolean(KEY_ENABLE_FLOAT, false)
            // HyperOS only treats a notification as a focus candidate when the app asks for
            // it, and the flag it sets from this extra is what the island's auth check reads.
            putBoolean(KEY_REQUEST_PROMOTED, true)
        }
        return NotificationCompat.Builder(context, GlobalState.ISLAND_CHANNEL)
            .setSmallIcon(R.drawable.ic_service)
            .setContentTitle(state.text)
            .setContentText(state.text)
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setAutoCancel(false)
            .setSilent(true)
            .setColor(state.color)
            .setColorized(false)
            .addExtras(extras)
            .build()
            .apply { flags = flags or FLAG_PROMOTED_ONGOING }
    }

    private fun buildParameter(context: Context, state: IslandState): String {
        val parameter = JSONObject()
            .put("protocol", 1)
            .put("business", BUSINESS)
            .put("ticker", escape(state.text))
            .put("tickerPic", KEY_LOGO)
            .put("aodTitle", escape(state.text))
            .put("aodPic", KEY_LOGO)
            // A non-updatable Focus card is one-shot: the system drops it once it is
            // tapped, so the card would vanish while the VPN is still up.
            .put("updatable", true)
            .put("reopen", "close")
            .put("enableFloat", false)
            .put("islandFirstFloat", false)
            .put("highlightInfo", highlight(state))
            .put("param_island", islandParameter(context, state))

        if (state.expanded) {
            // The buttons belong to the data card only, so their width is not part of the
            // two short states and cannot stretch them.
            parameter.put("actions", actions(context, state))
            // bgInfo is a top-level param_v2 field that paints the expanded card's
            // background, and is absent from the collapsed pill. Follow the app's
            // light/dark theme (encoded by Flutter in the color's alpha byte):
            // dark -> black card, light -> white card. The collapsed pill is untouched.
            parameter.put(
                "bgInfo",
                JSONObject()
                    .put("type", 1)
                    .put("colorBg", if (state.dark) "#000000" else "#FFFFFF")
            )
        }

        val payload = JSONObject()
            .put("type", V3_SERIAL)
            .put("param_v2", parameter)
            .toString()
        val bytes = payload.toByteArray(Charsets.UTF_8).size
        if (bytes > MAX_PARAMETER_BYTES) {
            Log.w(TAG, "Super Island payload is $bytes bytes, over the system limit")
        }
        return payload
    }

    private fun islandParameter(context: Context, state: IslandState): JSONObject {
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandOrder", true)
            .put("highlightColor", hexColor(state.color))
            .put(
                "bigIslandArea",
                JSONObject().put("imageTextInfoLeft", islandText(state)),
            )
            .put(
                "smallIslandArea",
                JSONObject().put("imageTextInfoRight", smallText(state)),
            )
        if (state.expanded) {
            // An automatic collapse would shrink the card to the status width mid-read.
            // The buttons stay on screen for as long as the data does.
            island.put("islandTimeout", 43_200)
        }
        return island
    }

    /**
     * The collapsed pill: icon first, the line growing to the right of it. This is the
     * shape that centres the two statuses, since the system sizes the pill to its content.
     */
    private fun smallText(state: IslandState): JSONObject = JSONObject()
        .put("type", 6)
        .put("picInfo", JSONObject().put("type", 4).put("pic", KEY_PRIMARY))
        .put("textInfo", summaryText(state))

    private fun islandText(state: IslandState): JSONObject = JSONObject()
        .put("type", 1)
        .put("picInfo", JSONObject().put("type", 1).put("pic", KEY_PRIMARY))
        // The expanded card shows every selected metric at once; the collapsed pill keeps
        // rotating one row. The two fields are built independently so neither disturbs
        // the other.
        .put("textInfo", summaryText(state, state.fullText))

    private fun summaryText(state: IslandState): JSONObject =
        summaryText(state, state.text)

    private fun summaryText(state: IslandState, title: String): JSONObject = JSONObject()
        .put("title", escape(title))
        // The measurement in IslandText uses the default typeface, so the data row must be
        // drawn in it too; a narrow face would render narrower than it was padded for.
        .put("narrowFont", false)
        .put("showHighlightColor", true)

    private fun highlight(state: IslandState): JSONObject = JSONObject()
        .put("title", escape(state.text))
        .put("picFunction", KEY_PRIMARY)
        .put("picFunctionDark", KEY_PRIMARY)
        .put("colorTitle", hexColor(state.color))
        .put("colorTitleDark", hexColor(state.color))

    private fun actions(context: Context, state: IslandState): JSONArray {
        val actions = JSONArray()
        IslandMetric.entries.forEach { metric ->
            actions.put(action(context, metric, metric in state.selected, state.color))
        }
        return actions
    }

    private fun action(
        context: Context,
        metric: IslandMetric,
        enabled: Boolean,
        color: Int,
    ): JSONObject = JSONObject()
        .put("type", 0)
        .put("actionIcon", KEY_SECONDARY)
        .put("actionIconDark", KEY_SECONDARY)
        .put("actionTitle", if (enabled) "✓${metric.label}" else metric.label)
        .put("actionTitleColor", "#FFFFFF")
        .put("actionTitleColorDark", "#FFFFFF")
        .put("actionBgColor", hexColor(color))
        .put("actionBgColorDark", hexColor(color))
        .put("actionBgPressColor", pressedColor(color))
        .put("actionBgPressColorDark", pressedColor(color))
        .put("actionIntentType", 1)
        .put("actionIntent", toggleIntent(context, metric))
        .put("clickWithCollapse", false)

    private fun toggleIntent(context: Context, metric: IslandMetric): String =
        Intent(context, IslandToggleActivity::class.java)
            .putExtra(IslandToggleActivity.EXTRA_METRIC, metric.key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            .toUri(Intent.URI_INTENT_SCHEME)

    private fun escape(value: String): String = TextUtils.htmlEncode(value)

    private fun notificationManager(context: Context): NotificationManager? =
        context.getSystemService(NotificationManager::class.java)

    private fun appIcon(context: Context): Icon = runCatching {
        val manager = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getApplicationInfo(
                context.packageName,
                PackageManager.ApplicationInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            manager.getApplicationInfo(context.packageName, 0)
        }
        Icon.createWithBitmap(info.loadIcon(manager).toBitmap(width = 256, height = 256))
    }.getOrElse {
        Icon.createWithResource(context, R.drawable.ic_service)
    }

    private fun xmsfUid(context: Context): Int? = runCatching {
        val manager = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getApplicationInfo(
                XMSF_PACKAGE,
                PackageManager.ApplicationInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            manager.getApplicationInfo(XMSF_PACKAGE, 0)
        }
        info.uid.takeIf { it >= Process.FIRST_APPLICATION_UID }
    }.getOrNull()

    private fun connectivityManager(context: Context): ConnectivityManager? =
        context.getSystemService(ConnectivityManager::class.java)

    private fun hasAurogonMethod(context: Context): Boolean {
        connectivityManager(context) ?: return false
        return runCatching {
            HiddenApiBypass.getDeclaredMethod(
                ConnectivityManager::class.java,
                "updateAurogonUidRule",
                java.lang.Integer.TYPE,
                java.lang.Boolean.TYPE,
            ).returnType == Void.TYPE
        }.getOrDefault(false)
    }

    private fun setXmsfBlocked(context: Context, blocked: Boolean): Boolean {
        val manager = connectivityManager(context) ?: return false
        val uid = xmsfUid(context) ?: return false
        return runCatching {
            HiddenApiBypass.invoke(
                ConnectivityManager::class.java,
                manager,
                "updateAurogonUidRule",
                uid,
                blocked,
            )
            true
        }.getOrElse { error ->
            Log.w(TAG, "Unable to arm the XMSF validation window", error)
            false
        }
    }
}
