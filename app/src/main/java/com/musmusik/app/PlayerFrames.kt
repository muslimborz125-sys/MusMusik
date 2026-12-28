package com.musmusik.app

import android.os.Handler
import android.os.SystemClock

/**
 * Schedule all live canvas layers against uptime, so their invalidations can
 * share a traversal. Skip elapsed slots after a slow frame. A paused or detached
 * layer still removes its own callback and there is no global view registry.
 */
internal fun Handler.nextPlayerFrame(layer: Runnable, periodMs: Long = 33L) {
    val now = SystemClock.uptimeMillis()
    postAtTime(layer, now + periodMs - now % periodMs)
}
