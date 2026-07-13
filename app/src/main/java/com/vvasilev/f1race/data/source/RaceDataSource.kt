package com.vvasilev.f1race.data.source

import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.LiveStreamEvent
import com.vvasilev.f1race.domain.model.Track
import kotlinx.coroutines.flow.Flow

/**
 * Strategy interface for a source of race data. The repository routes between
 * the local simulation and the live API implementation.
 */
interface RaceDataSource {
    suspend fun loadTrack(): Track
    suspend fun loadDrivers(): List<Driver>
    fun observePositions(): Flow<LiveStreamEvent>
    suspend fun start()
    suspend fun stop()
}
