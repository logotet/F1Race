package com.vvasilev.f1race.data.repository

import app.cash.turbine.test
import com.vvasilev.f1race.data.local.dao.DriverDao
import com.vvasilev.f1race.data.local.dao.TrackDao
import com.vvasilev.f1race.data.source.RaceDataSource
import com.vvasilev.f1race.domain.model.DataSource
import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.DriverPosition
import com.vvasilev.f1race.domain.model.LiveStreamEvent
import com.vvasilev.f1race.domain.model.PositionsUpdate
import com.vvasilev.f1race.domain.model.Track
import com.vvasilev.f1race.domain.model.TrackPoint
import androidx.compose.ui.graphics.Color
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeRaceDataSource(
    private val trackName: String,
    private val tickMs: Long
) : RaceDataSource {
    val positionsFlow = MutableSharedFlow<LiveStreamEvent>(replay = 1)
    var started = false
    var stopped = false

    override suspend fun loadTrack() = Track(
        name = trackName, country = "X",
        points = listOf(TrackPoint(0f, 0f), TrackPoint(1f, 1f))
    )

    override suspend fun loadDrivers() = listOf(
        Driver("VER", "Max Verstappen", "VER", 1, "Red Bull", Color.Blue)
    )

    override fun observePositions(): Flow<LiveStreamEvent> = positionsFlow

    override suspend fun start() { started = true; stopped = false }
    override suspend fun stop() { stopped = true }

    suspend fun emit(driverId: String) {
        positionsFlow.emit(
            LiveStreamEvent.Positions(
                PositionsUpdate(
                    positions = mapOf(
                        driverId to DriverPosition(driverId, 0.5f, 0.5f, 1, 1, 200f, null, 0L)
                    ),
                    tickIntervalMs = tickMs
                )
            )
        )
    }
}

class RaceRepositoryImplTest {

    private val sim = FakeRaceDataSource("Monza", 80L)
    private val live = FakeRaceDataSource("Sakhir", 1500L)
    private val driverDao = mockk<DriverDao>(relaxed = true)
    private val trackDao = mockk<TrackDao>(relaxed = true)

    private fun repo(initial: DataSource = DataSource.LIVE) =
        RaceRepositoryImpl(sim, live, driverDao, trackDao, initial)

    @Test
    fun `getTrack routes to the active source`() = runTest {
        val repository = repo(DataSource.LIVE)
        repository.getTrack().test {
            assertEquals("Sakhir", awaitItem().name)
            cancelAndIgnoreRemainingEvents()
        }

        repository.setDataSource(DataSource.SIMULATION)
        repository.getTrack().test {
            assertEquals("Monza", awaitItem().name)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `observePositions re-routes when source switches mid-stream`() = runTest {
        val repository = repo(DataSource.LIVE)

        repository.observePositions().test {
            live.emit("HAM")
            assertEquals(1500L, (awaitItem() as LiveStreamEvent.Positions).update.tickIntervalMs)

            repository.setDataSource(DataSource.SIMULATION)
            sim.emit("VER")
            assertEquals(80L, (awaitItem() as LiveStreamEvent.Positions).update.tickIntervalMs)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `switching while streaming stops old source and starts new one`() = runTest {
        val repository = repo(DataSource.LIVE)
        repository.startStreaming()
        assertTrue(live.started)

        repository.setDataSource(DataSource.SIMULATION)
        assertTrue(live.stopped)
        assertTrue(sim.started)
        assertEquals(DataSource.SIMULATION, repository.dataSource.value)
    }

    @Test
    fun `switching while idle does not start streaming`() = runTest {
        val repository = repo(DataSource.LIVE)
        repository.setDataSource(DataSource.SIMULATION)
        assertFalse(sim.started)
    }
}
