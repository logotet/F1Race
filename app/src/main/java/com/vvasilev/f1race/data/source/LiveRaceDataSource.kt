package com.vvasilev.f1race.data.source

import com.vvasilev.f1race.data.remote.F1ApiClient
import com.vvasilev.f1race.data.remote.LiveWsEvent
import com.vvasilev.f1race.data.remote.RaceNotAvailableException
import com.vvasilev.f1race.data.remote.RaceWebSocketClient
import com.vvasilev.f1race.data.remote.dto.SessionInfoDto
import com.vvasilev.f1race.data.remote.dto.toDomain
import com.vvasilev.f1race.data.remote.dto.toPositionsUpdate
import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.LiveStreamEvent
import com.vvasilev.f1race.domain.model.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.min

/**
 * Live f1-api as a [RaceDataSource]: REST for static data, WebSocket for the
 * position stream, with exponential-backoff reconnection.
 */
class LiveRaceDataSource(
    private val api: F1ApiClient,
    private val wsClient: RaceWebSocketClient
) : RaceDataSource {

    companion object {
        private const val MAX_RETRIES = 5L
        private const val MAX_BACKOFF_MS = 15_000L
    }

    private var session: SessionInfoDto? = null
    private val sessionMutex = Mutex()

    private suspend fun session(): SessionInfoDto = sessionMutex.withLock {
        session ?: api.getCurrentSession().also { session = it }
    }

    override suspend fun loadTrack(): Track {
        val s = session()
        return api.getTrack(s.year, s.round).toDomain(country = s.country)
    }

    override suspend fun loadDrivers(): List<Driver> {
        val s = session()
        return api.getDrivers(s.year, s.round).drivers.map { it.toDomain() }
    }

    override fun observePositions(): Flow<LiveStreamEvent> {
        return flow {
            val s = session()
            emitAll(
                wsClient.connect(s.year, s.round).map { event ->
                    when (event) {
                        is LiveWsEvent.Update ->
                            LiveStreamEvent.Positions(event.update.toPositionsUpdate())
                        is LiveWsEvent.Notice ->
                            LiveStreamEvent.Notice(event.detail, event.retryAfterSec)
                    }
                }
            )
        }.retryWhen { cause, attempt ->
            // A missing race won't fix itself between reconnects; only
            // transport-level failures are worth retrying.
            if (cause !is RaceNotAvailableException && attempt < MAX_RETRIES) {
                delay(min(1000L shl attempt.toInt(), MAX_BACKOFF_MS))
                true
            } else {
                false
            }
        }
    }

    /** Streaming starts when the WS flow is collected; nothing to do here. */
    override suspend fun start() = Unit

    override suspend fun stop() = Unit
}
