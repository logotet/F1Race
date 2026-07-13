package com.vvasilev.f1race.data.repository

import com.vvasilev.f1race.data.local.dao.DriverDao
import com.vvasilev.f1race.data.local.dao.TrackDao
import com.vvasilev.f1race.data.local.entity.toEntity
import com.vvasilev.f1race.data.source.RaceDataSource
import com.vvasilev.f1race.domain.model.DataSource
import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.LiveStreamEvent
import com.vvasilev.f1race.domain.model.Track
import com.vvasilev.f1race.domain.repository.RaceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class RaceRepositoryImpl(
    private val simulationSource: RaceDataSource,
    private val liveSource: RaceDataSource,
    private val driverDao: DriverDao,
    private val trackDao: TrackDao,
    initialSource: DataSource = DataSource.LIVE
) : RaceRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _dataSource = MutableStateFlow(initialSource)
    override val dataSource: StateFlow<DataSource> = _dataSource.asStateFlow()

    private var streaming = false

    private fun current(source: DataSource): RaceDataSource = when (source) {
        DataSource.LIVE -> liveSource
        DataSource.SIMULATION -> simulationSource
    }

    override fun getTrack(): Flow<Track> = _dataSource.flatMapLatest { source ->
        flow {
            val track = current(source).loadTrack()
            // Cache for offline inspection; failures here must not break the UI
            scope.launch {
                runCatching { trackDao.insert(track.toEntity()) }
            }
            emit(track)
        }
    }

    override fun getDrivers(): Flow<List<Driver>> = _dataSource.flatMapLatest { source ->
        flow {
            val drivers = current(source).loadDrivers()
            scope.launch {
                runCatching { driverDao.insertAll(drivers.map { it.toEntity() }) }
            }
            emit(drivers)
        }
    }

    override fun observePositions(): Flow<LiveStreamEvent> =
        _dataSource.flatMapLatest { source ->
            current(source).observePositions()
        }

    override suspend fun setDataSource(source: DataSource) {
        if (source == _dataSource.value) return
        val wasStreaming = streaming
        if (wasStreaming) stopStreaming()
        _dataSource.value = source
        if (wasStreaming) startStreaming()
    }

    override suspend fun startStreaming() {
        streaming = true
        current(_dataSource.value).start()
    }

    override suspend fun stopStreaming() {
        streaming = false
        current(_dataSource.value).stop()
    }
}
