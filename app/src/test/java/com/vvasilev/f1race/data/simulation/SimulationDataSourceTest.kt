package com.vvasilev.f1race.data.simulation

import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SimulationDataSourceTest {

    @Test
    fun `initialize creates state for all drivers`() = runTest {
        val source = SimulationDataSource()
        source.initialize(TrackData.segments, TrackData.drivers)

        val standings = source.getStandings()
        assertEquals(TrackData.drivers.size, standings.size)
    }

    @Test
    fun `simulation emits position updates after starting`() = runTest {
        val source = SimulationDataSource()
        source.initialize(TrackData.segments, TrackData.drivers)

        source.positions.test {
            val job = launch { source.start() }
            // Advance time to allow at least one tick
            advanceTimeBy(200L)

            val firstEmission = awaitItem()
            assertEquals(SimulationDataSource.TICK_MS, firstEmission.tickIntervalMs)
            assertEquals(TrackData.drivers.size, firstEmission.positions.size)
            firstEmission.positions.values.forEach { pos ->
                assertNotNull(pos.driverId)
                assertTrue("x out of range: ${pos.x}", pos.x in 0f..1f)
                assertTrue("y out of range: ${pos.y}", pos.y in 0f..1f)
                assertTrue("speed should be positive km/h", pos.speedKmh > 0f)
            }

            // racePositions must be exactly 1..n with no duplicates
            val racePositions = firstEmission.positions.values.map { it.racePosition }.sorted()
            assertEquals((1..TrackData.drivers.size).toList(), racePositions)

            source.stop()
            job.cancel()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
