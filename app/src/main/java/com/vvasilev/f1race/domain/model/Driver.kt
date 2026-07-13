package com.vvasilev.f1race.domain.model

import androidx.compose.ui.graphics.Color

data class Driver(
    val id: String,
    val name: String,
    val abbreviation: String,
    val number: Int,
    val teamName: String,
    val teamColor: Color
)
