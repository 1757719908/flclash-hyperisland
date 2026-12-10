package com.follow.clash.service.island

import android.app.Activity
import android.os.Bundle

/**
 * The island's buttons carry an activity intent, which is what the system knows how to
 * launch from a focus notification. This one shows nothing, flips one row in or out of the
 * rotation and leaves, so a tap reads as a toggle rather than as opening the app.
 */
class IslandToggleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val metric = IslandMetric.of(intent.getStringExtra(EXTRA_METRIC))
        if (metric != null) {
            IslandSelection.toggle(this, metric)
        }
        finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_METRIC = "metric"
    }
}
