package com.vvasilev.f1race.domain.usecase

import com.vvasilev.f1race.domain.model.DataSource
import com.vvasilev.f1race.domain.repository.RaceRepository

class SetDataSourceUseCase(private val repository: RaceRepository) {
    suspend operator fun invoke(source: DataSource) = repository.setDataSource(source)
}
