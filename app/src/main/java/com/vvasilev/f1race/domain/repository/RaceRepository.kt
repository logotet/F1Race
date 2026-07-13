package com.vvasilev.f1race.domain.repository

import com.vvasilev.f1race.domain.model.DataSource
import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.LiveStreamEvent
import com.vvasilev.f1race.domain.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface RaceRepository {
    fun getTrack(): Flow<Track>
    fun getDrivers(): Flow<List<Driver>>
    fun observePositions(): Flow<LiveStreamEvent>
    val dataSource: StateFlow<DataSource>
    suspend fun setDataSource(source: DataSource)
    suspend fun startStreaming()
    suspend fun stopStreaming()
}
