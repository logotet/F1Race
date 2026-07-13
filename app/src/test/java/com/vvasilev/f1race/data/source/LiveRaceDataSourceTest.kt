package com.vvasilev.f1race.data.source

import app.cash.turbine.test
import com.vvasilev.f1race.data.remote.F1ApiClient
import com.vvasilev.f1race.data.remote.LiveWsEvent
import com.vvasilev.f1race.data.remote.RaceNotAvailableException
import com.vvasilev.f1race.data.remote.RaceWebSocketClient
import com.vvasilev.f1race.data.remote.dto.LiveDriverStateDto
import com.vvasilev.f1race.data.remote.dto.LiveUpdateDto
import com.vvasilev.f1race.data.remote.dto.SessionInfoDto
import com.vvasilev.f1race.domain.model.LiveStreamEvent
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveRaceDataSourceTest {

    private val session = SessionInfoDto(
        year = 2024, round = 1, eventName = "Test GP", sessionType = "R",
        sessionName = "Race", location = "Testville", country = "Testland"
    )

    private fun update(tick: Int) = LiveUpdateDto(
        year = 2024, round = 1, timestamp = 1000.0 + tick, interval = 1.0,
        drivers = listOf(
            LiveDriverStateDto(
                driverId = "VER", number = 1, x = 0.5f, y = 0.5f, speed = 300f,
                position = 1, lap = tick
            )
        )
    )

    private fun api() = mockk<F1ApiClient> { coEvery { getCurrentSession() } returns session }

    private fun positions(event: LiveStreamEvent) =
        (event as LiveStreamEvent.Positions).update

    @Test
    fun `positions are mapped from ws updates`() = runTest {
        val ws = object : RaceWebSocketClient {
            override fun connect(year: Int?, round: Int?): Flow<LiveWsEvent> = flow {
                emit(LiveWsEvent.Update(update(1)))
                emit(LiveWsEvent.Update(update(2)))
            }
        }

        val source = LiveRaceDataSource(api(), ws)
        source.observePositions().test {
            val first = positions(awaitItem())
            assertEquals(1000L, first.tickIntervalMs)
            assertEquals(1, first.positions.getValue("VER").lap)
            assertEquals(2, positions(awaitItem()).positions.getValue("VER").lap)
            awaitComplete()
        }
    }

    @Test
    fun `notice frames pass through without killing the stream`() = runTest {
        val ws = object : RaceWebSocketClient {
            override fun connect(year: Int?, round: Int?): Flow<LiveWsEvent> = flow {
                emit(LiveWsEvent.Update(update(1)))
                emit(LiveWsEvent.Notice("upstream rate-limited", retryAfterSec = 60))
                emit(LiveWsEvent.Update(update(2)))
            }
        }

        val source = LiveRaceDataSource(api(), ws)
        source.observePositions().test {
            assertEquals(1, positions(awaitItem()).positions.getValue("VER").lap)
            val notice = awaitItem() as LiveStreamEvent.Notice
            assertEquals("upstream rate-limited", notice.message)
            assertEquals(60, notice.retryAfterSec)
            assertEquals(2, positions(awaitItem()).positions.getValue("VER").lap)
            awaitComplete()
        }
    }

    @Test
    fun `ws failures retry then propagate`() = runTest {
        var attempts = 0
        val ws = object : RaceWebSocketClient {
            override fun connect(year: Int?, round: Int?): Flow<LiveWsEvent> = flow {
                attempts++
                throw RuntimeException("server down")
            }
        }

        val source = LiveRaceDataSource(api(), ws)
        source.observePositions().test {
            val error = awaitError()
            assertTrue(error is RuntimeException)
        }
        // 1 initial + 5 retries
        assertEquals(6, attempts)
    }

    @Test
    fun `race not available is not retried`() = runTest {
        var attempts = 0
        val ws = object : RaceWebSocketClient {
            override fun connect(year: Int?, round: Int?): Flow<LiveWsEvent> = flow {
                attempts++
                throw RaceNotAvailableException("race 2023:5 is not available")
            }
        }

        val source = LiveRaceDataSource(api(), ws)
        source.observePositions().test {
            val error = awaitError()
            assertTrue(error is RaceNotAvailableException)
        }
        // Permanent condition: reconnecting cannot help
        assertEquals(1, attempts)
    }

    @Test
    fun `stream recovers after transient failures`() = runTest {
        var attempts = 0
        val ws = object : RaceWebSocketClient {
            override fun connect(year: Int?, round: Int?): Flow<LiveWsEvent> = flow {
                attempts++
                if (attempts < 3) throw RuntimeException("flaky")
                emit(LiveWsEvent.Update(update(7)))
            }
        }

        val source = LiveRaceDataSource(api(), ws)
        source.observePositions().test {
            assertEquals(7, positions(awaitItem()).positions.getValue("VER").lap)
            awaitComplete()
        }
    }
}
