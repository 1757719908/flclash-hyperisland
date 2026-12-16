package com.follow.clash.service.island

import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import kotlin.math.min

// The island is laid out to whatever width its text measures, so text is measured here and
// every frame is padded to one width. A hand-written character table cannot do this: the
// font is proportional, a CJK glyph is not twice an ASCII one, and ↑ / × / ： sit in the
// East Asian ambiguous range, where their width follows the font rather than the standard.
internal object IslandText {

    /** Measured at this size and compared only against itself, so density never enters. */
    private const val PROBE_SIZE = 64f

    private const val ELLIPSIS = "\u2026"

    /** No-break space: keeps its width when the renderer trims ordinary trailing spaces. */
    private const val PAD = "\u00A0"

    /**
     * Progressively narrower blanks, used after [PAD] to close the last fraction of a gap.
     * Four-per-em, six-per-em and a hair space are all blank and all narrower than a
     * no-break space, so a row can be filled to within a fraction of a pixel.
     */
    private val FILLERS = listOf(PAD, "\u2004", "\u2006", "\u200A")

    /**
     * Upper bound on the data card, in probe pixels. A long node name must not stretch the
     * card to the screen edge; past this the row is shortened instead.
     */
    private val MAX_DATA_WIDTH = PROBE_SIZE * 20f

    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = PROBE_SIZE
        typeface = Typeface.DEFAULT
    }

    fun width(text: String): Float = paint.measureText(text)

    /**
     * The one width every data frame is drawn at: the widest of the samples for all three
     * metrics. Deliberately independent of both what is selected and what is on screen, so
     * turning a row on or off in the drop-down, rotating between rows, and a speed reading
     * gaining a digit all leave the card exactly the same size. The opening 未连接 / 已连接
     * card is the only narrower one.
     */
    fun target(samples: List<String>): Float {
        if (samples.isEmpty()) return 0f
        return min(samples.maxOf { width(it) }, MAX_DATA_WIDTH)
    }

    /**
     * Width for the expanded card, which must hold every selected metric at once.
     * Not capped by [MAX_DATA_WIDTH] — the expanded card is allowed to grow so no
     * value is truncated. Still computed from fixed samples, so a changing live
     * reading never resizes it.
     */
    fun targetUncapped(samples: List<String>): Float {
        if (samples.isEmpty()) return 0f
        return samples.maxOf { width(it) }
    }

    /** [text], cut to at most [target] wide and then padded to exactly [target]. */
    fun fit(text: String, target: Float): String {
        if (target <= 0f) return text
        if (width(text) <= target) return padTo(text, target)
        val ellipsisWidth = width(ELLIPSIS)
        var low = 0
        var high = text.length
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (width(text.substring(0, mid)) + ellipsisWidth <= target) {
                low = mid
            } else {
                high = mid - 1
            }
        }
        val cut = if (low == 0) ELLIPSIS else text.substring(0, low) + ELLIPSIS
        return padTo(cut, target)
    }

    fun padTo(text: String, target: Float): String {
        val padWidth = width(PAD)
        if (padWidth <= 0f) return text
        val missing = target - width(text)
        // Keep one no-break space for the end of the string: it cannot be trimmed away,
        // whereas a run of thin spaces could be, and a trimmed tail would shrink the row.
        if (missing < padWidth) return text
        val builder = StringBuilder(text)
        var gap = missing - padWidth
        // Widest filler first, then progressively thinner, so the leftover is a fraction of
        // a hair space instead of most of a no-break space. Two rows padded to the same
        // target then measure the same to within a pixel — which is what stops the card
        // from twitching as the rows rotate.
        for (filler in FILLERS) {
            val fillerWidth = width(filler)
            if (fillerWidth <= 0f) continue
            val count = (gap / fillerWidth).toInt()
            if (count <= 0) continue
            builder.append(filler.repeat(count))
            gap -= fillerWidth * count
        }
        builder.append(PAD)
        return builder.toString()
    }
}
