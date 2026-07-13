package com.vvasilev.f1race.data.simulation

import com.vvasilev.f1race.domain.model.Driver
import com.vvasilev.f1race.domain.model.DriverPosition
import com.vvasilev.f1race.domain.model.PositionsUpdate
import com.vvasilev.f1race.domain.model.TrackSegment
import com.vvasilev.f1race.util.BezierInterpolator
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlin.math.sin
import kotlin.random.Random

class SimulationDataSource {

    companion object {
        const val TICK_MS = 80L
        private const val BASE_SPEED = 0.012f  // segments per tick (normalized)
        private const val SPEED_VARIATION = 0.003f
        private const val DRS_BONUS = 1.15f
        private const val TRACK_LENGTH_KM = 5.793f  // Monza
    }

    private val _positions = MutableSharedFlow<PositionsUpdate>(replay = 1)
    val positions: SharedFlow<PositionsUpdate> = _positions.asSharedFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private var segments: List<TrackSegment> = emptyList()
    private val driverStates = mutableMapOf<String, DriverSimState>()
    private var segmentLengths: List<Float> = emptyList()
    private var arcLengthTables: List<FloatArray> = emptyList()
    private var totalTrackLength: Float = 0f

    private data class DriverSimState(
        var segmentIndex: Int,
        var segmentProgress: Float,
        var lap: Int,
        var baseSpeedFactor: Float,
        var oscillationPhase: Float,
        var oscillationFrequency: Float,
        var currentSpeed: Float
    )

    fun initialize(segments: List<TrackSegment>, drivers: List<Driver>) {
        this.segments = segments
        // Pre-compute segment lengths and arc-length tables for x/y conversion
        segmentLengths = segments.map { BezierInterpolator.segmentLength(it) }
        arcLengthTables = segments.map { BezierInterpolator.buildArcLengthTable(it) }
        totalTrackLength = segmentLengths.sum()

        driverStates.clear()
        val random = Random(42)

        drivers.forEachIndexed { index, driver ->
            // Stagger initial positions: spread drivers across first 2 segments
            val startSegment = 0
            val startProgress = 1.0f - (index * 0.04f).coerceIn(0f, 0.95f)

            // Each driver has a unique speed profile
            val speedFactor = 1.0f + (random.nextFloat() - 0.5f) * 0.08f // +/- 4%
            val oscPhase = random.nextFloat() * 6.28f
            val oscFreq = 0.5f + random.nextFloat() * 1.5f // different oscillation per driver

            driverStates[driver.id] = DriverSimState(
                segmentIndex = startSegment,
                segmentProgress = startProgress.coerceIn(0f, 1f),
                lap = 0,
                baseSpeedFactor = speedFactor,
                oscillationPhase = oscPhase,
                oscillationFrequency = oscFreq,
                currentSpeed = BASE_SPEED * speedFactor
            )
        }
    }

    suspend fun start() = coroutineScope {
        if (_isRunning.value) return@coroutineScope
        _isRunning.value = true

        var tick = 0L
        while (isActive && _isRunning.value) {
            tick++
            advanceAll(tick)
            emitPositions()
            delay(TICK_MS)
        }
    }

    fun stop() {
        _isRunning.value = false
    }

    private fun advanceAll(tick: Long) {
        val segmentCount = segments.size
        val time = tick * TICK_MS / 1000.0

        for ((driverId, state) in driverStates) {
            // Speed varies over time with a unique oscillation per driver
            val oscillation = sin(time * state.oscillationFrequency + state.oscillationPhase.toDouble()).toFloat()
            var speed = BASE_SPEED * state.baseSpeedFactor * (1f + SPEED_VARIATION * oscillation)

            // DRS boost on designated segments
            if (state.segmentIndex in TrackData.drsZones) {
                speed *= DRS_BONUS
            }

            // Adjust speed based on segment length (go faster on shorter segments to maintain
            // visual consistency — otherwise cars would appear to slow down on short chicanes)
            val segLen = segmentLengths.getOrElse(state.segmentIndex) { 1f }
            val avgLen = totalTrackLength / segmentCount
            val lengthFactor = avgLen / segLen.coerceAtLeast(0.001f)
            speed *= lengthFactor.coerceIn(0.5f, 2.0f)

            state.currentSpeed = speed
            state.segmentProgress += speed

            // Wrap to next segment(s)
            while (state.segmentProgress >= 1f) {
                state.segmentProgress -= 1f
                state.segmentIndex++
                if (state.segmentIndex >= segmentCount) {
                    state.segmentIndex = 0
                    state.lap++
                }
            }
        }
    }

    private suspend fun emitPositions() {
        // Standings order determines racePosition (1-based)
        val standings = getStandings()
        val positionByDriver = standings.withIndex().associate { (i, id) -> id to i + 1 }
        val now = System.currentTimeMillis()

        val positions = driverStates.mapValues { (driverId, state) ->
            val segIndex = state.segmentIndex.coerceIn(0, segments.size - 1)
            val t = BezierInterpolator.arcLengthToT(arcLengthTables[segIndex], state.segmentProgress)
            val point = BezierInterpolator.evaluate(segments[segIndex], t)
            DriverPosition(
                driverId = driverId,
                x = point.x,
                y = point.y,
                lap = state.lap,
                racePosition = positionByDriver[driverId] ?: 0,
                speedKmh = toKmh(state),
                gapToLeader = null,
                timestamp = now
            )
        }
        _positions.emit(PositionsUpdate(positions, TICK_MS))
    }

    /**
     * Convert the sim's per-tick segment-progress speed into km/h:
     * progress fraction × segment length = normalized distance per tick;
     * scale by real track length and the tick duration.
     */
    private fun toKmh(state: DriverSimState): Float {
        if (totalTrackLength <= 0f) return 0f
        val segLen = segmentLengths.getOrElse(state.segmentIndex) { 0f }
        val normDistPerTick = state.currentSpeed * segLen
        val kmPerTick = normDistPerTick / totalTrackLength * TRACK_LENGTH_KM
        return kmPerTick / (TICK_MS / 1000f) * 3600f
    }

    /**
     * Get the race standings sorted by position (most laps + furthest along track).
     */
    fun getStandings(): List<String> {
        return driverStates.entries.sortedWith(
            compareByDescending<Map.Entry<String, DriverSimState>> { it.value.lap }
                .thenByDescending { it.value.segmentIndex }
                .thenByDescending { it.value.segmentProgress }
        ).map { it.key }
    }
}
