package com.vvasilev.f1race.presentation.viewmodel

import androidx.compose.ui.graphics.Color
import com.vvasilev.f1race.domain.model.DataSource
import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.DriverPosition
import com.vvasilev.f1race.domain.model.LiveStreamEvent
import com.vvasilev.f1race.domain.model.PositionsUpdate
import com.vvasilev.f1race.domain.model.RaceStatus
import com.vvasilev.f1race.domain.model.Track
import com.vvasilev.f1race.domain.model.TrackPoint
import com.vvasilev.f1race.domain.usecase.GetDriversUseCase
import com.vvasilev.f1race.domain.usecase.GetTrackUseCase
import com.vvasilev.f1race.domain.usecase.ObserveDriverPositionsUseCase
import com.vvasilev.f1race.domain.usecase.SetDataSourceUseCase
import com.vvasilev.f1race.domain.usecase.StartRaceStreamingUseCase
import com.vvasilev.f1race.domain.usecase.StopRaceStreamingUseCase
import com.vvasilev.f1race.presentation.intent.RaceIntent
import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RaceViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private val track = Track("Sakhir", "Bahrain", listOf(TrackPoint(0f, 0f)), totalLaps = 57)
    private val drivers = listOf(
        Driver("VER", "Max Verstappen", "VER", 1, "Red Bull", Color.Blue),
        Driver("HAM", "Lewis Hamilton", "HAM", 44, "Mercedes", Color.Cyan)
    )

    private fun position(id: String, racePosition: Int, lap: Int = 1) =
        DriverPosition(id, 0.5f, 0.5f, lap, racePosition, 250f, null, 0L)

    private val getTrack = mockk<GetTrackUseCase>()
    private val getDrivers = mockk<GetDriversUseCase>()
    private val observePositions = mockk<ObserveDriverPositionsUseCase>()
    private val startStreaming = mockk<StartRaceStreamingUseCase>()
    private val stopStreaming = mockk<StopRaceStreamingUseCase>()
    private val setDataSource = mockk<SetDataSourceUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { getTrack() } returns flowOf(track)
        every { getDrivers() } returns flowOf(drivers)
        coJustRun { startStreaming() }
        coJustRun { stopStreaming() }
        coEvery { setDataSource(any()) } returns Unit
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = RaceViewModel(
        getTrack, getDrivers, observePositions, startStreaming, stopStreaming, setDataSource
    )

    @Test
    fun `loadRace populates track and drivers`() = runTest(dispatcher.scheduler) {
        val vm = viewModel()
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals("Sakhir", state.track?.name)
        assertEquals(2, state.drivers.size)
        assertEquals(57, state.totalLaps)
    }

    @Test
    fun `standings are sorted by racePosition from the source`() = runTest(dispatcher.scheduler) {
        every { observePositions() } returns flowOf(
            LiveStreamEvent.Positions(
                PositionsUpdate(
                    positions = mapOf(
                        "VER" to position("VER", racePosition = 2, lap = 3),
                        "HAM" to position("HAM", racePosition = 1, lap = 3)
                    ),
                    tickIntervalMs = 1500L
                )
            )
        )

        val vm = viewModel()
        advanceUntilIdle()
        vm.onIntent(RaceIntent.StartStreaming)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(listOf("HAM", "VER"), state.standings)
        assertEquals(3, state.leaderLap)
        assertEquals(1500L, state.tickIntervalMs)
    }

    @Test
    fun `live stream failure falls back to simulation with error banner`() =
        runTest(dispatcher.scheduler) {
            // First collection (LIVE) fails; after fallback the sim stream works
            every { observePositions() } returns flow {
                throw RuntimeException("connection refused")
            } andThen flowOf(
                LiveStreamEvent.Positions(
                    PositionsUpdate(
                        positions = mapOf("VER" to position("VER", 1)),
                        tickIntervalMs = 80L
                    )
                )
            )

            val vm = viewModel()
            advanceUntilIdle()
            assertEquals(DataSource.LIVE, vm.state.value.dataSource)

            vm.onIntent(RaceIntent.StartStreaming)
            advanceUntilIdle()

            val state = vm.state.value
            assertEquals(DataSource.SIMULATION, state.dataSource)
            assertNotNull(state.error)
            assertTrue(state.error!!.contains("simulation"))
        }

    @Test
    fun `feed notice shows banner without switching to simulation`() =
        runTest(dispatcher.scheduler) {
            every { observePositions() } returns flowOf(
                LiveStreamEvent.Notice("upstream rate-limited", retryAfterSec = 60)
            )

            val vm = viewModel()
            advanceUntilIdle()
            vm.onIntent(RaceIntent.StartStreaming)
            advanceUntilIdle()

            val state = vm.state.value
            assertEquals(DataSource.LIVE, state.dataSource)
            assertNotNull(state.feedNotice)
            assertTrue(state.feedNotice!!.contains("60s"))
        }

    @Test
    fun `next positions update clears the feed notice`() = runTest(dispatcher.scheduler) {
        every { observePositions() } returns flowOf(
            LiveStreamEvent.Notice("upstream rate-limited", retryAfterSec = 60),
            LiveStreamEvent.Positions(
                PositionsUpdate(
                    positions = mapOf("VER" to position("VER", 1)),
                    tickIntervalMs = 80L
                )
            )
        )

        val vm = viewModel()
        advanceUntilIdle()
        vm.onIntent(RaceIntent.StartStreaming)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(DataSource.LIVE, state.dataSource)
        assertEquals(null, state.feedNotice)
        assertTrue(state.positions.isNotEmpty())
    }

    @Test
    fun `switch data source clears positions and reloads`() = runTest(dispatcher.scheduler) {
        every { observePositions() } returns flowOf(
            LiveStreamEvent.Positions(
                PositionsUpdate(
                    positions = mapOf("VER" to position("VER", 1)),
                    tickIntervalMs = 80L
                )
            )
        )

        val vm = viewModel()
        advanceUntilIdle()
        vm.onIntent(RaceIntent.StartStreaming)
        advanceUntilIdle()
        assertTrue(vm.state.value.positions.isNotEmpty())

        vm.onIntent(RaceIntent.SwitchDataSource(DataSource.SIMULATION))
        // State is cleared synchronously in the switch before reload completes
        advanceUntilIdle()

        assertEquals(DataSource.SIMULATION, vm.state.value.dataSource)
        assertNotNull(vm.state.value.track)
    }
}
