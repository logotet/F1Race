package com.vvasilev.f1race.data.remote

import com.vvasilev.f1race.data.remote.dto.DriversResponseDto
import com.vvasilev.f1race.data.remote.dto.SessionInfoDto
import com.vvasilev.f1race.data.remote.dto.TrackLayoutDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header

/** REST client for the f1-api static endpoints (session, track, drivers). */
class F1ApiClient(
    private val client: HttpClient,
    private val config: ApiConfig
) {

    private fun HttpRequestBuilder.apiKey() {
        if (config.apiKey.isNotEmpty()) {
            header("X-API-Key", config.apiKey)
        }
    }

    suspend fun getCurrentSession(): SessionInfoDto =
        client.get("${config.httpBaseUrl}/session/current") { apiKey() }.body()

    suspend fun getTrack(year: Int, round: Int): TrackLayoutDto =
        client.get("${config.httpBaseUrl}/track/$year/$round") { apiKey() }.body()

    suspend fun getDrivers(year: Int, round: Int): DriversResponseDto =
        client.get("${config.httpBaseUrl}/drivers/$year/$round") { apiKey() }.body()
}
