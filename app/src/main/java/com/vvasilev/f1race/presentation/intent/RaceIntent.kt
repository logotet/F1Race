package com.vvasilev.f1race.presentation.intent

import com.vvasilev.f1race.domain.model.DataSource

sealed interface RaceIntent {
    data object LoadRace : RaceIntent
    data object StartStreaming : RaceIntent
    data object StopStreaming : RaceIntent
    data object Refresh : RaceIntent
    data class SelectDriver(val driverId: String?) : RaceIntent
    data class SwitchDataSource(val source: DataSource) : RaceIntent
    data object ClearError : RaceIntent
    data object ClearFeedNotice : RaceIntent
}
