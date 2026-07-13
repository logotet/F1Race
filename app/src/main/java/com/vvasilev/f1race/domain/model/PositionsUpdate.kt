package com.vvasilev.f1race.domain.model

/**
 * One tick of position data plus the source's update cadence, so the UI can
 * animate dots over exactly one tick interval (80ms for the simulation,
 * ~1-1.5s for the live feed).
 */
data class PositionsUpdate(
    val positions: Map<String, DriverPosition>,
    val tickIntervalMs: Long
)
