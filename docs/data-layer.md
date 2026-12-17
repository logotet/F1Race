# Data Layer

The data layer implements `RaceRepository` and hides two interchangeable data sources
behind a single strategy interface. It also maintains a write-through Room cache.

Package: `com.vvasilev.f1race.data`

## `RaceDataSource` — the strategy interface

`data/source/RaceDataSource.kt`

```kotlin
interface RaceDataSource {
    suspend fun loadTrack(): Track
    suspend fun loadDrivers(): List<Driver>
    fun observePositions(): Flow<LiveStreamEvent>
    suspend fun start()
    suspend fun stop()
}
```

Two implementations exist: `LiveRaceDataSource` and `SimulationRaceDataSource`. The
repository picks one based on the current `DataSource` enum.

- `loadTrack` / `loadDrivers` — one-shot static data.
- `observePositions` — the hot stream, emitting `LiveStreamEvent` (`Positions` ticks and
  non-fatal `Notice` events; see [domain-layer.md](domain-layer.md)).
- `start` / `stop` — begin/end streaming. Semantics differ per source (see below).

## `LiveRaceDataSource`

`data/source/LiveRaceDataSource.kt` — wraps `F1ApiClient` (REST) and `RaceWebSocketClient`
(WS). Full REST/WS/DTO detail is in [api-integration.md](api-integration.md).

**State & session caching:**
- Holds a nullable `SessionInfoDto? session`, guarded by a `Mutex` (`sessionMutex`).
- `session()` lazily fetches `api.getCurrentSession()` once and memoizes it; concurrent
  callers wait on the mutex so only one network call happens.

**Functions:**
| Function | Behavior |
|---|---|
| `loadTrack()` | Resolves session, then `api.getTrack(year, round).toDomain(country = s.country)`. |
| `loadDrivers()` | Resolves session, then `api.getDrivers(year, round).drivers.map { it.toDomain() }`. |
| `observePositions()` | `flow { emitAll(wsClient.connect(year, round).map { … }) }`: maps each `LiveWsEvent.Update` → `LiveStreamEvent.Positions(update.toPositionsUpdate())` and each `LiveWsEvent.Notice` → `LiveStreamEvent.Notice(detail, retryAfterSec)`. Wrapped in `retryWhen` with **exponential backoff** (`1000L shl attempt`, capped at `MAX_BACKOFF_MS = 15_000`, up to `MAX_RETRIES = 5`) — but **`RaceNotAvailableException` is never retried** (a missing race won't fix itself between reconnects). |
| `start()` / `stop()` | No-ops (`= Unit`). The WS stream is driven by collection, not an explicit start. |

**Backoff schedule:** attempt 0 → 1s, 1 → 2s, 2 → 4s, 3 → 8s, 4 → 15s (capped), then the
flow gives up (which surfaces to the ViewModel as a stream error → fallback). A
`RaceNotAvailableException` short-circuits retries and propagates immediately.

> **Notice vs. error:** a transient server outage arrives as `LiveWsEvent.Notice` (socket
> stays open) and becomes a `LiveStreamEvent.Notice` — the ViewModel shows a banner but
> keeps streaming. A missing race arrives as a thrown `RaceNotAvailableException` — no
> retry, propagates to the ViewModel which falls back to simulation.

## `SimulationRaceDataSource`

`data/source/SimulationRaceDataSource.kt` — wraps `SimulationDataSource` and `TrackData`.
Works fully offline.

- Owns a `CoroutineScope(SupervisorJob() + Dispatchers.Default)` and a `simulationJob`.
- `loadTrack()` → `TrackData.track`; `loadDrivers()` → `TrackData.drivers`.
- `observePositions()` → `simulation.positions.map { LiveStreamEvent.Positions(it) }` (a
  replay-1 `SharedFlow` of `PositionsUpdate`, wrapped as `Positions` events; the sim never
  emits `Notice`).
- `start()` → `simulation.initialize(TrackData.segments, TrackData.drivers)`, cancels any
  prior job, then launches `simulation.start()` on its scope.
- `stop()` → `simulation.stop()` and cancels the job.

### `SimulationDataSource`

`data/simulation/SimulationDataSource.kt` — the deterministic tick engine.

**Constants:** `TICK_MS = 80`, `BASE_SPEED = 0.012f` (normalized segments/tick),
`SPEED_VARIATION = 0.003f`, `DRS_BONUS = 1.15f`, `TRACK_LENGTH_KM = 5.793f` (Monza).

**Streams:** `positions: SharedFlow<PositionsUpdate>` (replay 1); `isRunning: StateFlow<Boolean>`.

**Per-driver state (`DriverSimState`):** `segmentIndex`, `segmentProgress`, `lap`,
`baseSpeedFactor`, `oscillationPhase`, `oscillationFrequency`, `currentSpeed`.

**Functions:**
| Function | Behavior |
|---|---|
| `initialize(segments, drivers)` | Precomputes per-segment lengths (`BezierInterpolator.segmentLength`) and arc-length tables (`buildArcLengthTable`), sums `totalTrackLength`. Seeds `Random(42)` (**deterministic**), staggers each driver's start progress, and assigns a unique speed factor (±4%), oscillation phase, and frequency. |
| `start()` | Guards against double-start; loops while active: `advanceAll(tick)` → `emitPositions()` → `delay(TICK_MS)`. |
| `stop()` | Sets `isRunning=false` (loop exits). |
| `advanceAll(tick)` | For each driver: sinusoidal speed variation, DRS boost on `TrackData.drsZones`, a length-normalization factor (clamped 0.5–2.0) so short chicanes don't visually slow cars, advances `segmentProgress`, wraps segments and increments `lap` on lap completion. |
| `emitPositions()` | Computes standings, maps each driver to a 1-based `racePosition`, converts `(segmentIndex, segmentProgress)` → arc-length `t` → `(x,y)` via `BezierInterpolator`, builds `DriverPosition`, emits `PositionsUpdate(positions, TICK_MS)`. |
| `toKmh(state)` | Converts per-tick normalized speed to km/h using segment length, total track length, `TRACK_LENGTH_KM`, and tick duration. |
| `getStandings()` | Sorts drivers by `lap` desc, then `segmentIndex` desc, then `segmentProgress` desc. |

### `TrackData`

`data/simulation/TrackData.kt` — hard-coded Monza layout and the 2024 grid.

- `drsZones: Set<Int> = {0, 1, 7, 8}` — straight segment indices that get the DRS boost.
- `segments: List<TrackSegment>` — 10 cubic Bezier segments forming a **closed** Monza-
  inspired loop (Start/Finish straight → Rettifilo → Curva Grande → Roggia → Lesmo 1/2 →
  Serraglio → Ascari back to start). All coords normalized to [0,1].
- `track: Track` — name "Autodromo Nazionale Monza", country "Italy", `totalLaps = 53`,
  `points = BezierInterpolator.samplePolyline(segments)` (the domain-facing polyline).
- `drivers: List<Driver>` — all 20 2024 drivers, colored via the `Team` enum.

> The Bezier `segments` are **simulation-internal** geometry (motion, DRS). The domain
> `track` exposes the same shape as a sampled polyline — the same [0,1] space the live
> API also produces.

## `RaceRepositoryImpl`

`data/repository/RaceRepositoryImpl.kt` — routes between the two sources and caches.

Constructor: `(simulationSource, liveSource, driverDao, trackDao, initialSource = DataSource.LIVE)`.

- Owns `scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)` for fire-and-forget cache writes.
- `_dataSource: MutableStateFlow<DataSource>` (exposed as `dataSource: StateFlow`).
- `current(source)` maps the enum to the concrete `RaceDataSource`.
- Tracks a `streaming` boolean so a source switch can resume streaming.

**Routing via `flatMapLatest`** (`@OptIn(ExperimentalCoroutinesApi::class)`):

| Method | Behavior |
|---|---|
| `getTrack()` | `_dataSource.flatMapLatest { flow { emit(current(it).loadTrack()) } }`, with a **write-through** `trackDao.insert(...)` launched on `scope` and wrapped in `runCatching` (cache failures never break the UI). |
| `getDrivers()` | Same pattern with `driverDao.insertAll(...)`. |
| `observePositions()` | `_dataSource.flatMapLatest { current(it).observePositions() }` (`Flow<LiveStreamEvent>`) — switching source cancels the old stream and starts the new one. |
| `setDataSource(source)` | No-op if unchanged. Otherwise: if streaming, `stopStreaming()`; set `_dataSource.value`; if it was streaming, `startStreaming()`. |
| `startStreaming()` | `streaming = true`; `current(...).start()`. |
| `stopStreaming()` | `streaming = false`; `current(...).stop()`. |

## Room persistence (`data/local`)

A **write-through cache** of whichever source loaded last. The UI does **not** read from
Room today; DAOs expose read flows but they are currently unused by the app.

**`F1Database`** — `@Database(version = 2, exportSchema = true)`, entities `DriverEntity`
and `TrackEntity`, `@TypeConverters(Converters::class)`. Built with
`fallbackToDestructiveMigration()` (schema changes wipe the cache — acceptable since it's
derived data). Schemas export to `app/schemas` (`room.schemaLocation` in `build.gradle.kts`).

**DAOs:**
- `DriverDao`: `getAll(): Flow<List<DriverEntity>>`, `insertAll(...)` (REPLACE), `deleteAll()`.
- `TrackDao`: `getByName(name): Flow<TrackEntity?>`, `insert(...)` (REPLACE).

**Entities:**
- `DriverEntity(id PK, name, abbreviation, number, teamName, teamColor: Long /* ARGB */)`.
- `TrackEntity(name PK, country, pointsJson: String, totalLaps)`.

**`Converters`** — serializes `List<TrackPoint>` ↔ JSON string via kotlinx.serialization
(registered for Room column conversion).

**`EntityMappers`** — `Driver.toEntity()/DriverEntity.toDomain()` (Color ↔ ARGB `Long` via
`toArgb()`/`Color(Int)`), and `Track.toEntity()/TrackEntity.toDomain()` (points list ↔ JSON).

> **Mapping convention:** all domain ↔ entity ↔ dto conversions go through `toDomain()` /
> `toEntity()` extension functions, never inline.
