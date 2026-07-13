package com.vvasilev.f1race.di

import com.vvasilev.f1race.data.simulation.SimulationDataSource
import com.vvasilev.f1race.data.source.LiveRaceDataSource
import com.vvasilev.f1race.data.source.SimulationRaceDataSource
import org.koin.dsl.module

val simulationModule = module {
    single { SimulationDataSource() }
    single { SimulationRaceDataSource(get()) }
    single { LiveRaceDataSource(get(), get()) }
}
