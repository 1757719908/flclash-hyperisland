package com.follow.clash.service.island

import android.content.Context
import kotlin.math.max
import kotlin.math.min

/**
 * The rows the island can show. The order here is the rotation order and the
 * order of the expanded island's buttons.
 */
enum class IslandMetric(val key: String, val label: String) {
    UP("up", "上行"),
    DOWN("down", "下行"),
    NODE("node", "节点"),
    QUALITY("quality", "质量"),
    DELAY("delay", "延迟"),
    TYPE("type", "类型"),
    MODE("mode", "出站"),
    ;

    companion object {
        fun of(key: String?): IslandMetric? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Which rows the island rotates through, and how long each row stays on screen.
 *
 * Kept on the device rather than in Flutter so the island's own buttons can change it
 * without waking the Dart isolate; every notification tick re-reads it, so a tap shows
 * up on the next frame. The settings screen writes the same preferences through the
 * app plugin, so the two controls stay in sync.
 *
 * Nothing is selected until the user picks a row: an empty selection is what keeps the
 * card on 已连接 instead of switching it to data.
 */
object IslandSelection {
    private const val PREFERENCES = "flclash_island"
    private const val KEY_METRICS = "metrics"
    private const val KEY_INTERVAL = "interval"

    /** Seconds a row is held when more than one is selected. */
    const val DEFAULT_INTERVAL_SECONDS = 4
    const val MIN_INTERVAL_SECONDS = 1
    const val MAX_INTERVAL_SECONDS = 10

    fun read(context: Context): List<IslandMetric> {
        val stored = preferences(context).getStringSet(KEY_METRICS, null) ?: return emptyList()
        return IslandMetric.entries.filter { it.key in stored }
    }

    fun setMetrics(context: Context, metrics: Collection<String>) {
        val keys = IslandMetric.entries.filter { it.key in metrics }.map { it.key }
        preferences(context).edit()
            .putStringSet(KEY_METRICS, keys.toSet())
            .apply()
    }

    fun toggle(context: Context, metric: IslandMetric) {
        val current = read(context)
        val next = if (metric in current) current - metric else current + metric
        preferences(context).edit()
            .putStringSet(KEY_METRICS, next.mapTo(mutableSetOf()) { it.key })
            .apply()
    }

    /** Always 1–10, whatever a stale preference or a hand-edited value holds. */
    fun readInterval(context: Context): Int {
        val stored = preferences(context).getInt(KEY_INTERVAL, DEFAULT_INTERVAL_SECONDS)
        return max(MIN_INTERVAL_SECONDS, min(MAX_INTERVAL_SECONDS, stored))
    }

    fun setInterval(context: Context, seconds: Int) {
        preferences(context).edit()
            .putInt(KEY_INTERVAL, max(MIN_INTERVAL_SECONDS, min(MAX_INTERVAL_SECONDS, seconds)))
            .apply()
    }

    private fun preferences(context: Context) = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
