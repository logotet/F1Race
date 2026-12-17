# Data Flow

End-to-end sequences across all three layers. In every flow, the ViewModel talks only to
use cases → `RaceRepository` → `RaceRepositoryImpl`, which routes to the active
`RaceDataSource`.

## 1. Initial load (app start)

`RaceViewModel.init` fires `RaceIntent.LoadRace`.

```
RaceViewModel.init → onIntent(LoadRace) → loadRace() → doLoadRace()
  isLoading = true
  getTrack().first()      ─▶ GetTrackUseCase ─▶ Repository.getTrack()
                                                 ─▶ flatMapLatest(LIVE)
                                                    ─▶ LiveRaceDataSource.loadTrack()
                                                       ─▶ session() (memoized) + api.getTrack()
                                                    (write-through: trackDao.insert on IO scope)
  getDrivers().first()    ─▶ GetDriversUseCase ─▶ ... LiveRaceDataSource.loadDrivers()
  state = { isLoading=false, track, drivers, totalLaps }

  on exception & dataSource == LIVE → fallBackToSimulation("Live data unavailable …")
```

Default `dataSource` is `LIVE`, so a missing/cold backend at startup triggers the fallback
path (flow #5).

## 2. Start streaming (START RACE)

```
onIntent(StartStreaming) → startRaceStreaming()
  if raceStatus == IN_PROGRESS → return
  startStreaming()  ─▶ Repository.startStreaming() ─▶ current.start()
       (SIMULATION: initialize + launch tick loop; LIVE: no-op)
  raceStatus = IN_PROGRESS
  positionCollectionJob = launch {
    observePositions()            ─▶ Repository.observePositions()  (Flow<LiveStreamEvent>)
                                     ─▶ flatMapLatest(source).observePositions()
      .catch { LIVE → fallback (RaceNotAvailable → distinct message) ; else → error }
      .collect { event ->
          when (event) {
            Notice    -> feedNotice = message (+ "retrying in Ns")   // stream stays connected
            Positions -> positions      = event.update.positions
                         standings      = positions sorted by racePosition (asc)
                         leaderLap      = max(lap)
                         tickIntervalMs = event.update.tickIntervalMs
                         feedNotice     = null                       // cleared on resume
          }
      }
  }
```

The `tickIntervalMs` from each update flows into `RaceScreen` → `TrackCanvas
animationDurationMs`, so dot animation duration always matches the source cadence (80ms sim,
~1–1.5s live).

## 3. Stop streaming (STOP) / Reset (RESET)

```
StopStreaming → stopRaceStreaming():
  positionCollectionJob.cancel(); stopStreaming() (→ current.stop()); raceStatus = NOT_STARTED

Refresh (RESET) → refresh(): stopRaceStreaming() then loadRace()
```

## 4. Switch data source (LIVE / SIM chips)

```
SwitchDataSource(source) → switchDataSource(source)
  if source == current → return
  wasStreaming = (raceStatus == IN_PROGRESS)
  cancel collector; stopStreaming()
  setDataSource(source)  ─▶ Repository.setDataSource() (updates _dataSource StateFlow;
                            flatMapLatest re-routes getTrack/getDrivers/observePositions)
  state clear: positions={}, standings=[], leaderLap=0, raceStatus=NOT_STARTED,
               selectedDriverId=null, dataSource=source
  doLoadRace()  (reload track + drivers for the new source)
  if wasStreaming → startRaceStreaming()
```

Clearing positions before reload prevents dots from the previous track rendering on the new
one.

## 5. Auto-fallback (LIVE failure → SIMULATION)

Triggered from two places: `doLoadRace` (load failure) and the stream `.catch` (stream
failure), only when `dataSource == LIVE`.

```
fallBackToSimulation(message)
  wasStreaming = (raceStatus == IN_PROGRESS)
  cancel collector; stopStreaming()
  setDataSource(SIMULATION)
  state: dataSource=SIMULATION, positions/standings cleared, raceStatus=NOT_STARTED,
         error = message                       ← banner shown
  doLoadRace(clearError = false)               ← reload sim data, keep banner
  if wasStreaming → startRaceStreaming()
```

Result: on any LIVE problem the user sees the offline Monza simulation plus a dismissible
banner instead of a dead screen.

## 6. Driver selection (tap)

Tapping a dot in `TrackCanvas` or a row in `DriverLeaderboard` →
`SelectDriver(driverId)` → `selectDriver` toggles `selectedDriverId`. The canvas enlarges
and labels the selected dot and dims others; the leaderboard highlights the selected row.

## Reconnection, notices, and fallback

Three distinct degradation paths — only the last swaps to simulation:

- **Non-fatal feed notice** (`LiveWsEvent.Notice` with `retry_after`) — the socket stays
  open; it surfaces as `LiveStreamEvent.Notice` → ViewModel sets `feedNotice` (a
  `NoticeBanner`), keeps streaming, and clears the notice on the next `Positions` tick.
- **Transient LIVE stream drops** are absorbed inside `LiveRaceDataSource.observePositions()`
  by `retryWhen` (exponential backoff, ≤5 attempts). The ViewModel never sees these.
- **Fatal / exhausted** — either retries are exhausted, or a **`RaceNotAvailableException`**
  is thrown (which `retryWhen` **never retries**). The flow errors into the ViewModel's
  `.catch`, which triggers `fallBackToSimulation` (with a message tailored to the exception
  type via `loadFailureMessage`).
