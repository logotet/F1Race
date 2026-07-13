package com.vvasilev.f1race.data.remote.dto

import androidx.compose.ui.graphics.Color
import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.DriverPosition
import com.vvasilev.f1race.domain.model.PositionsUpdate
import com.vvasilev.f1race.domain.model.Track
import com.vvasilev.f1race.domain.model.TrackPoint

private val FALLBACK_COLOR = Color.White

/** Parse the API's `team_color` (hex without '#') into a Compose Color. */
internal fun parseTeamColor(hex: String): Color =
    runCatching { Color(0xFF000000L or hex.trim().removePrefix("#").toLong(16)) }
        .getOrDefault(FALLBACK_COLOR)

fun TrackLayoutDto.toDomain(country: String = "", totalLaps: Int = 53) = Track(
    name = circuitName,
    country = country,
    points = points.map { TrackPoint(it.x, it.y) },
    totalLaps = totalLaps
)

fun ApiDriverDto.toDomain() = Driver(
    id = driverId,
    name = fullName,
    abbreviation = abbreviation,
    number = number,
    teamName = team,
    teamColor = parseTeamColor(teamColor)
)

fun LiveUpdateDto.toPositionsUpdate(): PositionsUpdate {
    val timestampMs = (timestamp * 1000).toLong()
    val positions = drivers.associate { d ->
        d.driverId to DriverPosition(
            driverId = d.driverId,
            // Per-driver telemetry can slightly exceed the reference-lap bounds
            x = d.x.coerceIn(0f, 1f),
            y = d.y.coerceIn(0f, 1f),
            lap = d.lap,
            racePosition = d.position,
            speedKmh = d.speed ?: 0f,
            gapToLeader = d.gapToLeader,
            timestamp = timestampMs
        )
    }
    return PositionsUpdate(
        positions = positions,
        tickIntervalMs = (interval * 1000).toLong()
    )
}
