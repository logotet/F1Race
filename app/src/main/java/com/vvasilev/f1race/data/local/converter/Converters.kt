package com.vvasilev.f1race.data.local.converter

import androidx.room.TypeConverter
import com.vvasilev.f1race.domain.model.TrackPoint
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class Converters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun fromPointList(points: List<TrackPoint>): String {
        return json.encodeToString(points)
    }

    @TypeConverter
    fun toPointList(data: String): List<TrackPoint> {
        return json.decodeFromString(data)
    }
}
