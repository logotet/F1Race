package com.vvasilev.f1race.data.simulation

import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.Team
import com.vvasilev.f1race.domain.model.Track
import com.vvasilev.f1race.domain.model.TrackPoint
import com.vvasilev.f1race.domain.model.TrackSegment
import com.vvasilev.f1race.util.BezierInterpolator

/**
 * Hard-coded race data: a Monza-inspired track layout and the 2024 F1 driver roster.
 * All track coordinates are normalized to 0.0-1.0.
 *
 * The Bezier [segments] are simulation-internal geometry (driver motion, DRS
 * zones); the domain [track] exposes the same layout as a sampled polyline.
 */
object TrackData {

    // DRS zone segment indices (the long straights where drivers get a speed boost)
    val drsZones: Set<Int> = setOf(0, 1, 7, 8)

    val segments: List<TrackSegment> = listOf(
            // Segment 0: Start/Finish straight (bottom, left to right)
            TrackSegment(
                start = TrackPoint(0.15f, 0.78f),
                controlPoint1 = TrackPoint(0.30f, 0.78f),
                controlPoint2 = TrackPoint(0.45f, 0.78f),
                end = TrackPoint(0.60f, 0.78f)
            ),
            // Segment 1: Continuation of main straight
            TrackSegment(
                start = TrackPoint(0.60f, 0.78f),
                controlPoint1 = TrackPoint(0.70f, 0.78f),
                controlPoint2 = TrackPoint(0.78f, 0.76f),
                end = TrackPoint(0.82f, 0.72f)
            ),
            // Segment 2: Variante del Rettifilo (first chicane, sharp right-left)
            TrackSegment(
                start = TrackPoint(0.82f, 0.72f),
                controlPoint1 = TrackPoint(0.86f, 0.68f),
                controlPoint2 = TrackPoint(0.88f, 0.62f),
                end = TrackPoint(0.86f, 0.56f)
            ),
            // Segment 3: Curva Grande approach
            TrackSegment(
                start = TrackPoint(0.86f, 0.56f),
                controlPoint1 = TrackPoint(0.84f, 0.48f),
                controlPoint2 = TrackPoint(0.82f, 0.40f),
                end = TrackPoint(0.78f, 0.34f)
            ),
            // Segment 4: Curva Grande (sweeping right-hander)
            TrackSegment(
                start = TrackPoint(0.78f, 0.34f),
                controlPoint1 = TrackPoint(0.74f, 0.28f),
                controlPoint2 = TrackPoint(0.68f, 0.22f),
                end = TrackPoint(0.60f, 0.20f)
            ),
            // Segment 5: Variante della Roggia (second chicane)
            TrackSegment(
                start = TrackPoint(0.60f, 0.20f),
                controlPoint1 = TrackPoint(0.54f, 0.18f),
                controlPoint2 = TrackPoint(0.48f, 0.16f),
                end = TrackPoint(0.42f, 0.18f)
            ),
            // Segment 6: Lesmo 1
            TrackSegment(
                start = TrackPoint(0.42f, 0.18f),
                controlPoint1 = TrackPoint(0.36f, 0.20f),
                controlPoint2 = TrackPoint(0.30f, 0.24f),
                end = TrackPoint(0.26f, 0.30f)
            ),
            // Segment 7: Lesmo 2 to back straight
            TrackSegment(
                start = TrackPoint(0.26f, 0.30f),
                controlPoint1 = TrackPoint(0.22f, 0.36f),
                controlPoint2 = TrackPoint(0.18f, 0.42f),
                end = TrackPoint(0.16f, 0.48f)
            ),
            // Segment 8: Back straight (Serraglio)
            TrackSegment(
                start = TrackPoint(0.16f, 0.48f),
                controlPoint1 = TrackPoint(0.14f, 0.54f),
                controlPoint2 = TrackPoint(0.12f, 0.60f),
                end = TrackPoint(0.12f, 0.66f)
            ),
            // Segment 9: Ascari chicane
            TrackSegment(
                start = TrackPoint(0.12f, 0.66f),
                controlPoint1 = TrackPoint(0.12f, 0.70f),
                controlPoint2 = TrackPoint(0.13f, 0.74f),
                end = TrackPoint(0.15f, 0.78f)
            )
        )

    val track = Track(
        name = "Autodromo Nazionale Monza",
        country = "Italy",
        points = BezierInterpolator.samplePolyline(segments),
        totalLaps = 53
    )

    private fun driver(id: String, name: String, number: Int, team: Team) =
        Driver(id, name, id, number, team.teamName, team.color)

    val drivers = listOf(
        driver("VER", "Max Verstappen", 1, Team.RED_BULL),
        driver("PER", "Sergio Perez", 11, Team.RED_BULL),
        driver("LEC", "Charles Leclerc", 16, Team.FERRARI),
        driver("SAI", "Carlos Sainz", 55, Team.FERRARI),
        driver("NOR", "Lando Norris", 4, Team.MCLAREN),
        driver("PIA", "Oscar Piastri", 81, Team.MCLAREN),
        driver("HAM", "Lewis Hamilton", 44, Team.MERCEDES),
        driver("RUS", "George Russell", 63, Team.MERCEDES),
        driver("ALO", "Fernando Alonso", 14, Team.ASTON_MARTIN),
        driver("STR", "Lance Stroll", 18, Team.ASTON_MARTIN),
        driver("GAS", "Pierre Gasly", 10, Team.ALPINE),
        driver("OCO", "Esteban Ocon", 31, Team.ALPINE),
        driver("ALB", "Alexander Albon", 23, Team.WILLIAMS),
        driver("SAR", "Logan Sargeant", 2, Team.WILLIAMS),
        driver("TSU", "Yuki Tsunoda", 22, Team.RB),
        driver("RIC", "Daniel Ricciardo", 3, Team.RB),
        driver("BOT", "Valtteri Bottas", 77, Team.SAUBER),
        driver("ZHO", "Zhou Guanyu", 24, Team.SAUBER),
        driver("MAG", "Kevin Magnussen", 20, Team.HAAS),
        driver("HUL", "Nico Hulkenberg", 27, Team.HAAS)
    )
}
