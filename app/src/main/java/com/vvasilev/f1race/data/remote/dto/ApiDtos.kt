package com.vvasilev.f1race.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** DTOs mirroring the f1-api Pydantic schemas (snake_case JSON). */

@Serializable
data class SessionInfoDto(
    val year: Int,
    val round: Int,
    @SerialName("event_name") val eventName: String,
    @SerialName("session_type") val sessionType: String,
    @SerialName("session_name") val sessionName: String,
    val location: String,
    val country: String,
    @SerialName("start_time_utc") val startTimeUtc: String? = null,
    @SerialName("is_live") val isLive: Boolean = false
)

@Serializable
data class TrackPointDto(
    val x: Float,
    val y: Float
)

@Serializable
data class TrackLayoutDto(
    val year: Int,
    val round: Int,
    @SerialName("circuit_name") val circuitName: String,
    val points: List<TrackPointDto>
)

@Serializable
data class ApiDriverDto(
    @SerialName("driver_id") val driverId: String,
    val number: Int,
    val abbreviation: String,
    @SerialName("full_name") val fullName: String,
    val team: String,
    @SerialName("team_color") val teamColor: String  // hex without '#'
)

@Serializable
data class DriversResponseDto(
    val year: Int,
    val round: Int,
    val drivers: List<ApiDriverDto>
)

@Serializable
data class LiveDriverStateDto(
    @SerialName("driver_id") val driverId: String,
    val number: Int,
    val x: Float,
    val y: Float,
    val speed: Float? = null,
    val position: Int,
    val lap: Int,
    @SerialName("last_lap_time") val lastLapTime: Float? = null,
    @SerialName("gap_to_leader") val gapToLeader: String? = null
)

@Serializable
data class LiveUpdateDto(
    val type: String = "update",
    val year: Int,
    val round: Int,
    val timestamp: Double,   // epoch seconds
    val interval: Double,    // server tick interval, seconds
    val drivers: List<LiveDriverStateDto>
)

@Serializable
data class WsErrorDto(
    val type: String = "error",
    val detail: String = "",
    // Present on temporary outages: the server keeps the socket open and
    // resumes updates by itself. Absent when the race isn't available —
    // the server closes right after this frame.
    @SerialName("retry_after") val retryAfter: Int? = null
)

/** Error body shape shared by all non-2xx REST responses. */
@Serializable
data class ApiErrorDto(
    val detail: String = ""
)
