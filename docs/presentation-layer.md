# Presentation Layer

An **MVI** layer: a single immutable state, a sealed intent set, one ViewModel, and Compose
UI. Package: `com.vvasilev.f1race.presentation`.

## MVI contract

- **State:** `RaceState` — one immutable data class = the entire UI state.
- **Intent:** `RaceIntent` — a sealed interface; every user/system event is a case.
- **ViewModel:** `RaceViewModel` — exposes `StateFlow<RaceState>`; mutates only via
  `_state.update { it.copy(...) }`; all events enter through `onIntent(RaceIntent)`.

To add a behavior: add a `RaceIntent` case → handle it in the `when` in `onIntent` → update
state.

## `RaceState` (`state/RaceState.kt`)

| Field | Type | Default | Meaning |
|---|---|---|---|
| `isLoading` | `Boolean` | `true` | shows `LoadingOverlay` |
| `track` | `Track?` | `null` | current track polyline |
| `drivers` | `List<Driver>` | `[]` | roster |
| `positions` | `Map<String, DriverPosition>` | `{}` | latest tick, keyed by driverId |
| `standings` | `List<String>` | `[]` | driverIds sorted by `racePosition` asc |
| `selectedDriverId` | `String?` | `null` | tap-to-select (toggle) |
| `raceStatus` | `RaceStatus` | `NOT_STARTED` | drives header + Start/Stop button |
| `leaderLap` | `Int` | `0` | max lap across drivers |
| `totalLaps` | `Int` | `53` | from `track.totalLaps` |
| `dataSource` | `DataSource` | `LIVE` | active source (chip selection) |
| `tickIntervalMs` | `Long` | `80` | animation duration source for `TrackCanvas` |
| `error` | `String?` | `null` | shows `ErrorBanner` when non-null (fatal / fell-back) |
| `feedNotice` | `String?` | `null` | shows `NoticeBanner` — **non-fatal** live-feed degradation; stream stays connected and clears this on the next position update |

## `RaceIntent` (`intent/RaceIntent.kt`)

`LoadRace`, `StartStreaming`, `StopStreaming`, `Refresh`, `SelectDriver(driverId: String?)`,
`SwitchDataSource(source: DataSource)`, `ClearError`, `ClearFeedNotice`.

## `RaceViewModel` (`viewmodel/RaceViewModel.kt`)

Constructor-injects all six use cases. Holds `_state: MutableStateFlow<RaceState>` (exposed
as `state`) and a nullable `positionCollectionJob: Job?`. Fires `RaceIntent.LoadRace` in
`init`.

**`onIntent(intent)`** dispatches:
| Intent | Handler |
|---|---|
| `LoadRace` | `loadRace()` |
| `StartStreaming` | `startRaceStreaming()` |
| `StopStreaming` | `stopRaceStreaming()` |
| `Refresh` | `refresh()` |
| `SelectDriver` | `selectDriver(driverId)` |
| `SwitchDataSource` | `switchDataSource(source)` |
| `ClearError` | `_state.update { it.copy(error = null) }` |
| `ClearFeedNotice` | `_state.update { it.copy(feedNotice = null) }` |

**Key functions:**

- **`doLoadRace(clearError = true)`** — sets `isLoading`, then `getTrack().first()` and
  `getDrivers().first()` (one-shot reads), updates `track`/`drivers`/`totalLaps`. On
  exception: if the current source is `LIVE`, calls `fallBackToSimulation(loadFailureMessage(e))`;
  otherwise sets an `error`.

- **`loadFailureMessage(e)`** — maps the typed API exception to a user message:
  `RaceNotAvailableException` → "Race not available yet — switched to simulation";
  `ServiceUnavailableException` → "Live service busy (retry in Ns) — switched to simulation";
  otherwise → "Live data unavailable — switched to simulation".

- **`startRaceStreaming()`** — no-op if already `IN_PROGRESS`. Calls `startStreaming()`,
  sets `raceStatus = IN_PROGRESS`, cancels any prior `positionCollectionJob`, then launches
  a new collector on `observePositions()` (a `Flow<LiveStreamEvent>`):
  - `.catch { }` — on `LIVE`, falls back to simulation (distinguishing
    `RaceNotAvailableException` for its message); otherwise sets `error`.
  - `.collect { event }` — branches on the sealed event:
    - **`LiveStreamEvent.Notice`** → sets `feedNotice` (appends "(retrying in Ns)" when
      `retryAfterSec` is present). **No fallback** — the feed is still connected.
    - **`LiveStreamEvent.Positions`** → sets `positions`, derives `standings` by sorting
      entries by `racePosition` (**authoritative order, not coordinates**), computes
      `leaderLap` as the max `lap`, stores `tickIntervalMs`, and **clears `feedNotice`**.

- **`stopRaceStreaming()`** — cancels the collector, `stopStreaming()`, sets
  `raceStatus = NOT_STARTED`.

- **`refresh()`** — `stopRaceStreaming()` then `loadRace()` (the "RESET" button).

- **`switchDataSource(source)`** — no-op if unchanged. Remembers if it was streaming,
  cancels the collector, `stopStreaming()`, `setDataSource(source)`, **clears stale
  positions/standings/selection** (so dots from the other track never render), reloads via
  `doLoadRace()`, and resumes streaming if it was running.

- **`fallBackToSimulation(message)`** — same teardown as switch, forces
  `setDataSource(SIMULATION)`, sets the `error` banner message, reloads with
  `clearError = false` (keeps the banner), resumes streaming if it was running. This is the
  **auto-fallback** invoked whenever LIVE load/stream fails.

- **`selectDriver(driverId)`** — toggles selection (re-selecting the same driver deselects).

- **`onCleared()`** — cancels `positionCollectionJob`.

## `MainActivity` (`ui/MainActivity.kt`)

Single activity. `enableEdgeToEdge()`, then `setContent { F1RaceTheme { RaceScreen() } }`.

## `RaceScreen` (`ui/RaceScreen.kt`)

Root composable. Collects state via `collectAsStateWithLifecycle()`; obtains the ViewModel
with `koinViewModel()`. A `DisposableEffect` fires `StopStreaming` on dispose (e.g., when
backgrounded).

Layout:
- `LoadingOverlay` while `isLoading`.
- `RaceHeader` (private composable) — track name, status text (color-coded per
  `RaceStatus`), and a `LAP x / y` counter shown only while `IN_PROGRESS`.
- A `Row`: `TrackCanvas` (60% width) + a `STANDINGS` column with `DriverLeaderboard` (40%).
  `TrackCanvas` receives `animationDurationMs = state.tickIntervalMs.toInt()`.
- `RaceControls` at the bottom.
- A bottom-aligned `Column` overlay holding a `NoticeBanner` (when `feedNotice != null`)
  and/or an `ErrorBanner` (when `error != null`).

All UI callbacks funnel into `viewModel.onIntent(...)`.

## Components (`ui/components`)

### `TrackCanvas`
Draws the track and animated driver dots on a Compose `Canvas`.
- Keeps one `Animatable<Offset>` per driver in a remembered map. A `LaunchedEffect(positions,
  animationDurationMs)` animates each dot to its new normalized target using
  `tween(durationMillis = animationDurationMs * 1.1f, easing = LinearEasing)` — slightly
  past one tick so dots glide continuously instead of freezing between updates.
- **Tap handling:** `detectTapGestures` finds the closest dot within a 30dp threshold and
  calls `onDriverTap(driverId)` (or `null` to clear).
- **Track rendering:** builds a closed path via `TrackPathBuilder.buildPath`, then layers
  strokes (curb → surface → edge highlight → inner fill → dashed center line) plus a
  start/finish line at the first point.
- **Dots (`drawDriverDots`):** non-selected drawn first, selected on top; radius scales
  with `speedKmh` (0.8×–1.3×), selected dots are enlarged with an abbreviation label;
  non-selected dots are dimmed to 0.4 alpha when a selection exists.
- **Coordinate transform:** dot positions use `TrackPathBuilder.normalizedToCanvas(x, y,
  1f, 1f)` (unit space) and are scaled by canvas size at draw time, so dots and track share
  the same `PADDING` transform. See [geometry-util.md](geometry-util.md).

### `DriverLeaderboard`
`LazyColumn` over `standings` (keyed by driverId). Each `DriverRow` shows position (index+1),
a team-color bar, abbreviation + full name, and `Lx` lap. Selected row is highlighted;
others dim to 0.5 alpha when a selection exists. Rows call `onDriverClick(driverId)`.

### `RaceControls`
A `Row` with a **START RACE / STOP** button (toggles on `raceStatus`), a **RESET**
`OutlinedButton` (→ `Refresh`), and **LIVE** / **SIM** `FilterChip`s (→ `SwitchDataSource`).

### `ErrorBanner` / `NoticeBanner`
Both in `ErrorBanner.kt`, same dismissible row layout (tap anywhere or "DISMISS").
- `ErrorBanner` — error-colored; dismiss → `ClearError`. Used for fatal / fell-back states.
- `NoticeBanner` — secondary-container colored; dismiss → `ClearFeedNotice`. Used for
  **non-fatal** live-feed degradation notices (stream still connected).

### `LoadingOverlay`
Centered `CircularProgressIndicator` + "Loading race data...".

## Theme (`ui/theme`)

- `Color.kt` — dark app palette (`DarkBackground`, `DarkSurface`, `AccentRed`, …), track
  colors (`TrackSurface`, `TrackEdge`, `TrackCurb`, `StartFinishLine`) consumed by
  `TrackCanvas`, and the 2024 team-color constants.
- `Theme.kt` / `Type.kt` — `F1RaceTheme` wrapper and typography.
