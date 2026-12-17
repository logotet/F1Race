# Domain Layer

Pure Kotlin business layer: models, the repository interface, and use cases. It has no
dependency on `data` or `presentation`. Package: `com.vvasilev.f1race.domain`.

## Models (`domain/model`)

### `DriverPosition`
A driver's state at one instant, **source-agnostic**.

| Field | Type | Notes |
|---|---|---|
| `driverId` | `String` | |
| `x`, `y` | `Float` | normalized [0,1], same space as `Track.points` |
| `lap` | `Int` | |
| `racePosition` | `Int` | 1-based, **authoritative from the data source** |
| `speedKmh` | `Float` | |
| `gapToLeader` | `String?` | display string like `"+1.200s"`; null for leader |
| `timestamp` | `Long` | epoch millis |

> Standings order comes from `racePosition`, **never** derived from coordinates.

### `Track`
A **closed polyline** of normalized [0,1] points. Both the simulation (sampled from Bezier
segments) and the live API (FastF1 telemetry) produce this shape.

`name: String`, `country: String`, `points: List<TrackPoint>`, `totalLaps: Int = 53`.

### `Driver`
`id`, `name`, `abbreviation`, `number: Int`, `teamName: String`, `teamColor: Color`.

### `Team` (enum)
The 10 constructors with display name + Compose `Color` (2024 palette): `RED_BULL`,
`FERRARI`, `MCLAREN`, `MERCEDES`, `ASTON_MARTIN`, `ALPINE`, `WILLIAMS`, `RB`, `SAUBER`,
`HAAS`. Used by `TrackData` to build the offline roster.

### `RaceStatus` (enum)
`NOT_STARTED`, `IN_PROGRESS`, `SAFETY_CAR`, `RED_FLAG`, `FINISHED`. The ViewModel currently
drives only `NOT_STARTED` ↔ `IN_PROGRESS`; the others are rendered by `RaceHeader` if set.

### `DataSource` (enum)
`LIVE`, `SIMULATION`. Selects the active `RaceDataSource`.

### `PositionsUpdate`
One tick of position data plus the source's cadence:
`positions: Map<String, DriverPosition>`, `tickIntervalMs: Long`.
The tick interval lets the UI animate dots over **exactly one interval** (80ms sim,
~1–1.5s live). **Never hardcode animation timing** — read it from here.

### `LiveStreamEvent` (sealed interface)
What the position stream actually emits (both sources produce it). Lets the stream carry a
**non-fatal degradation notice** alongside position ticks without tearing down the feed.

| Case | Fields | Meaning |
|---|---|---|
| `Positions` | `update: PositionsUpdate` | New driver positions to render. |
| `Notice` | `message: String`, `retryAfterSec: Int? = null` | Feed temporarily degraded; the stream **stays connected** and positions resume on their own after ~`retryAfterSec`. **No** simulation fallback. |

> This replaced the earlier `Flow<PositionsUpdate>` stream type. `RaceDataSource`,
> `RaceRepository`, and `ObserveDriverPositionsUseCase` all now expose
> `Flow<LiveStreamEvent>`.

### `TrackPoint` / `TrackSegment`
Both `@Serializable` (so they can be JSON-persisted / cached).
- `TrackPoint(x: Float, y: Float)`.
- `TrackSegment(start, controlPoint1, controlPoint2, end)` — a cubic Bezier (sim geometry).

## Repository interface (`domain/repository/RaceRepository`)

```kotlin
interface RaceRepository {
    fun getTrack(): Flow<Track>
    fun getDrivers(): Flow<List<Driver>>
    fun observePositions(): Flow<LiveStreamEvent>
    val dataSource: StateFlow<DataSource>
    suspend fun setDataSource(source: DataSource)
    suspend fun startStreaming()
    suspend fun stopStreaming()
}
```

Implemented by `RaceRepositoryImpl` — see [data-layer.md](data-layer.md).

## Use cases (`domain/usecase`)

Thin, single-responsibility wrappers exposing `operator fun invoke(...)` so callers use
them like functions. All are Koin `factory` bindings. They exist to keep the ViewModel
decoupled from the repository interface and to read as intent-named verbs.

| Use case | Signature | Delegates to |
|---|---|---|
| `GetTrackUseCase` | `operator fun invoke(): Flow<Track>` | `repository.getTrack()` |
| `GetDriversUseCase` | `operator fun invoke(): Flow<List<Driver>>` | `repository.getDrivers()` |
| `ObserveDriverPositionsUseCase` | `operator fun invoke(): Flow<LiveStreamEvent>` | `repository.observePositions()` |
| `StartRaceStreamingUseCase` | `suspend operator fun invoke()` | `repository.startStreaming()` |
| `StopRaceStreamingUseCase` | `suspend operator fun invoke()` | `repository.stopStreaming()` |
| `SetDataSourceUseCase` | `suspend operator fun invoke(source: DataSource)` | `repository.setDataSource(source)` |
