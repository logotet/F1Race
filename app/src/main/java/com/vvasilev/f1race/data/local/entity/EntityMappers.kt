package com.vvasilev.f1race.data.local.entity

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.Track
import com.vvasilev.f1race.domain.model.TrackPoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

private val json = Json { ignoreUnknownKeys = true }

fun Driver.toEntity() = DriverEntity(
    id = id,
    name = name,
    abbreviation = abbreviation,
    number = number,
    teamName = teamName,
    teamColor = teamColor.toArgb().toLong()
)

fun DriverEntity.toDomain(): Driver = Driver(
    id = id,
    name = name,
    abbreviation = abbreviation,
    number = number,
    teamName = teamName,
    teamColor = Color(teamColor.toInt())
)

fun Track.toEntity() = TrackEntity(
    name = name,
    country = country,
    pointsJson = json.encodeToString(points),
    totalLaps = totalLaps
)

fun TrackEntity.toDomain(): Track = Track(
    name = name,
    country = country,
    points = json.decodeFromString<List<TrackPoint>>(pointsJson),
    totalLaps = totalLaps
)
