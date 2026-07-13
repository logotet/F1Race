package com.vvasilev.f1race.data.remote

import com.vvasilev.f1race.data.remote.dto.LiveUpdateDto
import com.vvasilev.f1race.data.remote.dto.WsErrorDto
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive

/** One event from the `/ws/live` stream, discriminated by the frame `type`. */
sealed interface LiveWsEvent {
    /** A position/timing tick. */
    data class Update(val update: LiveUpdateDto) : LiveWsEvent

    /**
     * Temporary server-side outage: the socket stays open and updates resume
     * on their own after roughly [retryAfterSec] seconds.
     */
    data class Notice(val detail: String, val retryAfterSec: Int?) : LiveWsEvent
}

/**
 * WebSocket client streaming merged position+timing updates from the f1-api
 * `/ws/live` endpoint. Year/round are optional — the server resolves the
 * current session when omitted.
 */
interface RaceWebSocketClient {
    fun connect(year: Int? = null, round: Int? = null): Flow<LiveWsEvent>
}

class KtorRaceWebSocketClient(
    private val client: HttpClient,
    private val config: ApiConfig
) : RaceWebSocketClient {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override fun connect(year: Int?, round: Int?): Flow<LiveWsEvent> = flow {
        val query = buildList {
            year?.let { add("year=$it") }
            round?.let { add("round=$it") }
        }.joinToString("&")
        val url = "${config.wsBaseUrl}/ws/live" + if (query.isEmpty()) "" else "?$query"

        client.webSocket(
            urlString = url,
            request = {
                if (config.apiKey.isNotEmpty()) {
                    header("X-API-Key", config.apiKey)
                }
            }
        ) {
            for (frame in incoming) {
                if (frame !is Frame.Text) continue
                val element = runCatching {
                    json.parseToJsonElement(frame.readText())
                }.getOrNull() as? JsonObject ?: continue

                when (element["type"]?.jsonPrimitive?.contentOrNull ?: "update") {
                    "error" -> {
                        val error = runCatching {
                            json.decodeFromJsonElement<WsErrorDto>(element)
                        }.getOrNull()
                        val detail = error?.detail?.ifEmpty { null } ?: "live feed error"
                        val retryAfter = error?.retryAfter
                        if (retryAfter != null) {
                            // Temporary: server keeps the socket open and resumes
                            emit(LiveWsEvent.Notice(detail, retryAfter))
                        } else {
                            // Race has no data; server closes after this frame
                            throw RaceNotAvailableException(detail)
                        }
                    }
                    else -> {
                        // Skip frames of unknown shape instead of killing the
                        // stream — forward compatibility with new frame types.
                        val update = runCatching {
                            json.decodeFromJsonElement<LiveUpdateDto>(element)
                        }.getOrNull() ?: continue
                        emit(LiveWsEvent.Update(update))
                    }
                }
            }
        }
    }
}
