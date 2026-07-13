package com.vvasilev.f1race.data.remote.dto

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DtoMappersTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parseTeamColor parses hex without hash`() {
        assertEquals(Color(0xFF3671C6), parseTeamColor("3671C6"))
    }

    @Test
    fun `parseTeamColor tolerates leading hash`() {
        assertEquals(Color(0xFFE8002D), parseTeamColor("#E8002D"))
    }

    @Test
    fun `parseTeamColor falls back to white on garbage`() {
        assertEquals(Color.White, parseTeamColor("not-a-color"))
        assertEquals(Color.White, parseTeamColor(""))
    }

    @Test
    fun `driver dto maps to domain`() {
        val dto = ApiDriverDto(
            driverId = "VER", number = 1, abbreviation = "VER",
            fullName = "Max Verstappen", team = "Red Bull Racing", teamColor = "3671C6"
        )
        val driver = dto.toDomain()
        assertEquals("VER", driver.id)
        assertEquals("Max Verstappen", driver.name)
        assertEquals("Red Bull Racing", driver.teamName)
        assertEquals(Color(0xFF3671C6), driver.teamColor)
    }

    @Test
    fun `track layout json decodes and maps`() {
        val payload = """
            {"year":2024,"round":1,"circuit_name":"Sakhir",
             "points":[{"x":0.1,"y":0.2},{"x":0.3,"y":0.4}],
             "bounds":{"x_min":0.0,"x_max":100.0,"y_min":0.0,"y_max":50.0}}
        """.trimIndent()
        val track = json.decodeFromString<TrackLayoutDto>(payload).toDomain(country = "Bahrain")
        assertEquals("Sakhir", track.name)
        assertEquals("Bahrain", track.country)
        assertEquals(2, track.points.size)
        assertEquals(0.3f, track.points[1].x, 0.0001f)
    }

    @Test
    fun `live update json decodes and maps to PositionsUpdate`() {
        val payload = """
            {"type":"update","year":2024,"round":1,"timestamp":1751791234.5,"interval":1.5,
             "drivers":[
               {"driver_id":"VER","number":1,"x":0.51234,"y":0.78,"speed":305.4,
                "position":1,"lap":12,"last_lap_time":92.34,"gap_to_leader":null},
               {"driver_id":"HAM","number":44,"x":1.02,"y":-0.01,"speed":null,
                "position":2,"lap":12,"last_lap_time":93.1,"gap_to_leader":"+1.200s"}
             ]}
        """.trimIndent()
        val update = json.decodeFromString<LiveUpdateDto>(payload).toPositionsUpdate()

        assertEquals(1500L, update.tickIntervalMs)
        assertEquals(2, update.positions.size)

        val ver = update.positions.getValue("VER")
        assertEquals(0.51234f, ver.x, 0.00001f)
        assertEquals(1, ver.racePosition)
        assertEquals(12, ver.lap)
        assertEquals(305.4f, ver.speedKmh, 0.01f)
        assertNull(ver.gapToLeader)
        assertEquals(1751791234500L, ver.timestamp)

        // Out-of-range coordinates are coerced; null speed becomes 0
        val ham = update.positions.getValue("HAM")
        assertEquals(1f, ham.x, 0.0001f)
        assertEquals(0f, ham.y, 0.0001f)
        assertEquals(0f, ham.speedKmh, 0.0001f)
        assertEquals("+1.200s", ham.gapToLeader)
    }

    @Test
    fun `ws error json decodes retry_after when present`() {
        val temporary = json.decodeFromString<WsErrorDto>(
            """{"type":"error","detail":"upstream rate-limited","retry_after":60}"""
        )
        assertEquals("upstream rate-limited", temporary.detail)
        assertEquals(60, temporary.retryAfter)

        val permanent = json.decodeFromString<WsErrorDto>(
            """{"type":"error","detail":"race 2023:5 is not available"}"""
        )
        assertNull(permanent.retryAfter)
    }
}
