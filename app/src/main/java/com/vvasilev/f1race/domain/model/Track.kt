package com.vvasilev.f1race.domain.model

/**
 * A track as a closed polyline of normalized [0,1] points.
 * Both the local simulation (sampled from Bezier segments) and the live API
 * (FastF1 telemetry) produce this shape.
 */
data class Track(
    val name: String,
    val country: String,
    val points: List<TrackPoint>,
    val totalLaps: Int = 53
)
