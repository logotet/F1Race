package com.vvasilev.f1race.domain.model

/** One event from the position stream. */
sealed interface LiveStreamEvent {
    /** New driver positions to render. */
    data class Positions(val update: PositionsUpdate) : LiveStreamEvent

    /**
     * The live feed is temporarily degraded; the stream stays connected and
     * positions resume on their own after roughly [retryAfterSec] seconds.
     */
    data class Notice(val message: String, val retryAfterSec: Int? = null) : LiveStreamEvent
}
