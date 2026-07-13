package com.vvasilev.f1race.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vvasilev.f1race.data.remote.RaceNotAvailableException
import com.vvasilev.f1race.data.remote.ServiceUnavailableException
import com.vvasilev.f1race.domain.model.DataSource
import com.vvasilev.f1race.domain.model.LiveStreamEvent
import com.vvasilev.f1race.domain.model.RaceStatus
import com.vvasilev.f1race.domain.usecase.GetDriversUseCase
import com.vvasilev.f1race.domain.usecase.GetTrackUseCase
import com.vvasilev.f1race.domain.usecase.ObserveDriverPositionsUseCase
import com.vvasilev.f1race.domain.usecase.SetDataSourceUseCase
import com.vvasilev.f1race.domain.usecase.StartRaceStreamingUseCase
import com.vvasilev.f1race.domain.usecase.StopRaceStreamingUseCase
import com.vvasilev.f1race.presentation.intent.RaceIntent
import com.vvasilev.f1race.presentation.state.RaceState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class RaceViewModel(
    private val getTrack: GetTrackUseCase,
    private val getDrivers: GetDriversUseCase,
    private val observePositions: ObserveDriverPositionsUseCase,
    private val startStreaming: StartRaceStreamingUseCase,
    private val stopStreaming: StopRaceStreamingUseCase,
    private val setDataSource: SetDataSourceUseCase
) : ViewModel() {

    private val _state = MutableStateFlow(RaceState())
    val state: StateFlow<RaceState> = _state.asStateFlow()

    private var positionCollectionJob: Job? = null

    init {
        onIntent(RaceIntent.LoadRace)
    }

    fun onIntent(intent: RaceIntent) {
        when (intent) {
            is RaceIntent.LoadRace -> loadRace()
            is RaceIntent.StartStreaming -> startRaceStreaming()
            is RaceIntent.StopStreaming -> stopRaceStreaming()
            is RaceIntent.Refresh -> refresh()
            is RaceIntent.SelectDriver -> selectDriver(intent.driverId)
            is RaceIntent.SwitchDataSource -> switchDataSource(intent.source)
            is RaceIntent.ClearError -> _state.update { it.copy(error = null) }
            is RaceIntent.ClearFeedNotice -> _state.update { it.copy(feedNotice = null) }
        }
    }

    private fun loadRace() {
        viewModelScope.launch { doLoadRace() }
    }

    private suspend fun doLoadRace(clearError: Boolean = true) {
        _state.update { it.copy(isLoading = true, error = if (clearError) null else it.error) }
        try {
            val track = getTrack().first()
            val drivers = getDrivers().first()
            _state.update {
                it.copy(
                    isLoading = false,
                    track = track,
                    drivers = drivers,
                    totalLaps = track.totalLaps
                )
            }
        } catch (e: Exception) {
            // Loading LIVE data failed (API down / no network): fall back
            // to the local simulation instead of a dead screen.
            if (_state.value.dataSource == DataSource.LIVE) {
                fallBackToSimulation(loadFailureMessage(e))
            } else {
                _state.update {
                    it.copy(isLoading = false, error = e.message ?: "Failed to load race data")
                }
            }
        }
    }

    private fun loadFailureMessage(e: Exception): String = when (e) {
        is RaceNotAvailableException ->
            "Race not available yet — switched to simulation"
        is ServiceUnavailableException ->
            "Live service busy" +
                (e.retryAfterSec?.let { " (retry in ${it}s)" } ?: "") +
                " — switched to simulation"
        else -> "Live data unavailable — switched to simulation"
    }

    private fun startRaceStreaming() {
        if (_state.value.raceStatus == RaceStatus.IN_PROGRESS) return

        viewModelScope.launch {
            try {
                startStreaming()
                _state.update { it.copy(raceStatus = RaceStatus.IN_PROGRESS) }

                positionCollectionJob?.cancel()
                positionCollectionJob = viewModelScope.launch {
                    observePositions()
                        .catch { e ->
                            if (_state.value.dataSource == DataSource.LIVE) {
                                fallBackToSimulation(
                                    if (e is RaceNotAvailableException) {
                                        "Race not available yet — switched to simulation"
                                    } else {
                                        "Live feed unavailable — switched to simulation"
                                    }
                                )
                            } else {
                                _state.update { it.copy(error = e.message ?: "Stream error") }
                            }
                        }
                        .collect { event ->
                            when (event) {
                                is LiveStreamEvent.Notice -> _state.update {
                                    // Feed degraded but still connected; positions
                                    // resume on their own — no simulation fallback.
                                    it.copy(
                                        feedNotice = event.retryAfterSec
                                            ?.let { s -> "${event.message} (retrying in ${s}s)" }
                                            ?: event.message
                                    )
                                }
                                is LiveStreamEvent.Positions -> {
                                    val positions = event.update.positions
                                    // Race order is authoritative from the data source
                                    val standings = positions.entries
                                        .sortedBy { it.value.racePosition }
                                        .map { it.key }

                                    val leaderLap = positions.values.maxOfOrNull { it.lap } ?: 0

                                    _state.update {
                                        it.copy(
                                            positions = positions,
                                            standings = standings,
                                            leaderLap = leaderLap,
                                            tickIntervalMs = event.update.tickIntervalMs,
                                            feedNotice = null
                                        )
                                    }
                                }
                            }
                        }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(error = e.message ?: "Failed to start streaming")
                }
            }
        }
    }

    private fun stopRaceStreaming() {
        viewModelScope.launch {
            positionCollectionJob?.cancel()
            positionCollectionJob = null
            stopStreaming()
            _state.update { it.copy(raceStatus = RaceStatus.NOT_STARTED) }
        }
    }

    private fun refresh() {
        stopRaceStreaming()
        loadRace()
    }

    private fun switchDataSource(source: DataSource) {
        if (source == _state.value.dataSource) return

        viewModelScope.launch {
            val wasStreaming = _state.value.raceStatus == RaceStatus.IN_PROGRESS

            positionCollectionJob?.cancel()
            positionCollectionJob = null
            stopStreaming()
            setDataSource(source)

            // Clear stale positions so dots from the other track never render
            _state.update {
                it.copy(
                    dataSource = source,
                    positions = emptyMap(),
                    standings = emptyList(),
                    leaderLap = 0,
                    raceStatus = RaceStatus.NOT_STARTED,
                    selectedDriverId = null
                )
            }

            doLoadRace()
            if (wasStreaming) startRaceStreaming()
        }
    }

    private fun fallBackToSimulation(message: String) {
        viewModelScope.launch {
            val wasStreaming = _state.value.raceStatus == RaceStatus.IN_PROGRESS

            positionCollectionJob?.cancel()
            positionCollectionJob = null
            stopStreaming()
            setDataSource(DataSource.SIMULATION)

            _state.update {
                it.copy(
                    dataSource = DataSource.SIMULATION,
                    positions = emptyMap(),
                    standings = emptyList(),
                    leaderLap = 0,
                    raceStatus = RaceStatus.NOT_STARTED,
                    error = message
                )
            }

            doLoadRace(clearError = false)
            if (wasStreaming) startRaceStreaming()
        }
    }

    private fun selectDriver(driverId: String?) {
        _state.update {
            // Toggle: if same driver selected, deselect
            val newSelection = if (it.selectedDriverId == driverId) null else driverId
            it.copy(selectedDriverId = newSelection)
        }
    }

    override fun onCleared() {
        super.onCleared()
        positionCollectionJob?.cancel()
    }
}
