package com.vvasilev.f1race.domain.model

/**
 * A driver's state at one instant, in source-agnostic form:
 * normalized track coordinates plus authoritative race-order fields.
 */
data class DriverPosition(
    val driverId: String,
    val x: Float,               // normalized [0,1], same space as Track.points
    val y: Float,               // normalized [0,1]
    val lap: Int,
    val racePosition: Int,      // 1-based, authoritative from the data source
    val speedKmh: Float,
    val gapToLeader: String?,   // display string like "+1.200s"; null for leader
    val timestamp: Long         // epoch millis
)
