package com.follow.clash.service.models

import com.follow.clash.service.island.IslandMetric
import com.follow.clash.service.island.IslandRow
import com.follow.clash.service.island.IslandText
import kotlin.math.roundToLong

// Turns the service's numbers into the compact lines the Super Island shows.
// Each row is a single, shortest-possible value: no labels, no sentences.

internal data class IslandSnapshot(
    val speed: Traffic? = null,
    val total: Traffic? = null,
    val connections: Int = -1,
)

/** Shown for the whole session, until the tunnel is up. */
internal const val DISCONNECTED_TEXT = "未连接"

/** Shown for the first seconds of a session, and whenever no data row is selected. */
internal const val CONNECTED_TEXT = "已连接"

internal fun Long.humanBytes(): String {
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    if (unit == 0) return "${value.roundToLong()}${units[unit]}"
    val rounded = (value * 10).roundToLong() / 10.0
    val text = if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
    return "$text${units[unit]}"
}

// The six shortest data values, in the island's rotation order.
private fun Traffic.upText(): String = "↑${up.humanBytes()}/s"
private fun Traffic.downText(): String = "↓${down.humanBytes()}/s"

private fun qualityText(params: NotificationParams): String = when {
    params.islandDelay <= 0 -> "—"
    params.islandDelay < 120 -> "优"
    params.islandDelay < 250 -> "良"
    params.islandDelay < 500 -> "中"
    else -> "差"
}

private fun nodeText(params: NotificationParams): String = params.islandNode.ifEmpty { "-" }
private fun delayText(params: NotificationParams): String =
    if (params.islandDelay > 0) "${params.islandDelay}ms" else "—"
private fun typeText(params: NotificationParams): String = params.islandGroup.ifEmpty { "机房" }
private fun modeText(): String = "规则"

internal fun islandRow(
    metric: IslandMetric,
    params: NotificationParams,
    snapshot: IslandSnapshot,
): IslandRow = when (metric) {
    IslandMetric.UP -> IslandRow(title = snapshot.speed?.upText() ?: "↑0KB/s")
    IslandMetric.DOWN -> IslandRow(title = snapshot.speed?.downText() ?: "↓0KB/s")
    IslandMetric.NODE -> IslandRow(title = nodeText(params))
    IslandMetric.QUALITY -> IslandRow(title = qualityText(params))
    IslandMetric.DELAY -> IslandRow(title = delayText(params))
    IslandMetric.TYPE -> IslandRow(title = typeText(params))
    IslandMetric.MODE -> IslandRow(title = modeText())
}

/**
 * Short, realistic samples used only to size the card. Deliberately NOT worst-case: the old
 * samples (↑999.9MB/s, eight CJK chars) made every card long. Sizing against these keeps the
 * card short, and because they are fixed the length never twitches when a live reading gains
 * a digit or the rotation moves to another row. Unusually long values are simply truncated.
 */
private const val NODE_SAMPLE_CHARS = 5
private const val SPEED_SAMPLE = "↑10KB/s"
private const val TYPE_SAMPLE = "机房"
private const val MODE_SAMPLE = "规则"

internal fun islandSample(metric: IslandMetric): String = when (metric) {
    IslandMetric.UP -> SPEED_SAMPLE
    IslandMetric.DOWN -> SPEED_SAMPLE
    IslandMetric.NODE -> "空".repeat(NODE_SAMPLE_CHARS)
    IslandMetric.QUALITY -> "优"
    IslandMetric.DELAY -> "500ms"
    IslandMetric.TYPE -> TYPE_SAMPLE
    IslandMetric.MODE -> MODE_SAMPLE
}

/** One fixed width per selection, cached so it never moves during a session. */
private val targets = mutableMapOf<Set<IslandMetric>, Float>()

private fun targetFor(metrics: Collection<IslandMetric>): Float {
    if (metrics.isEmpty()) return 0f
    val key = metrics.toSet()
    return targets.getOrPut(key) {
        IslandText.target(key.map(::islandSample))
    }
}

/**
 * One frame of data. Every frame of a rotation is padded to the same fixed, short width, so
 * neither switching rows nor a number changing leaves the card a different length.
 */
internal fun islandFrame(
    rows: List<IslandRow>,
    metrics: List<IslandMetric>,
    index: Int,
): String {
    if (rows.isEmpty()) return CONNECTED_TEXT
    return IslandText.fit(rows[index.mod(rows.size)].title, targetFor(metrics))
}

/** Fixed width for the expanded card, sized so every selected metric fits at once. */
private val fullTargets = mutableMapOf<Set<IslandMetric>, Float>()

private fun fullTargetFor(metrics: Collection<IslandMetric>): Float {
    if (metrics.isEmpty()) return 0f
    val key = metrics.toSet()
    return fullTargets.getOrPut(key) {
        val joinedSamples = key.map(::islandSample).joinToString("\u2009")
        IslandText.targetUncapped(listOf(joinedSamples))
    }
}

/**
 * The expanded-card line: every selected metric shown at once, in rotation order,
 * separated by a thin space. Sized and padded to a fixed width derived from all the
 * samples, so it holds every value without rotation and never changes length as a
 * live reading gains a digit. Independent of the collapsed pill's rotation.
 */
internal fun islandFullText(
    rows: List<IslandRow>,
    metrics: List<IslandMetric>,
): String {
    if (rows.isEmpty()) return CONNECTED_TEXT
    val joined = rows.joinToString("\u2009") { it.title }
    return IslandText.fit(joined, fullTargetFor(metrics))
}
