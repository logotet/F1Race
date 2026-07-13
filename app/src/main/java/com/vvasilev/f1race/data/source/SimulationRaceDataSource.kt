package com.vvasilev.f1race.data.source

import com.vvasilev.f1race.data.simulation.SimulationDataSource
import com.vvasilev.f1race.data.simulation.TrackData
import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.LiveStreamEvent
import com.vvasilev.f1race.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Local Monza simulation as a [RaceDataSource]. Works offline. */
class SimulationRaceDataSource(
    private val simulation: SimulationDataSource
) : RaceDataSource {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var simulationJob: Job? = null

    override suspend fun loadTrack(): Track = TrackData.track

    override suspend fun loadDrivers(): List<Driver> = TrackData.drivers

    override fun observePositions(): Flow<LiveStreamEvent> =
        simulation.positions.map { LiveStreamEvent.Positions(it) }

    override suspend fun start() {
        simulation.initialize(TrackData.segments, TrackData.drivers)
        simulationJob?.cancel()
        simulationJob = scope.launch { simulation.start() }
    }

    override suspend fun stop() {
        simulation.stop()
        simulationJob?.cancel()
        simulationJob = null
    }
}
