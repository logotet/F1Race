# Copilot Instructions for F1Race

Real-time Formula 1 race visualization app for Android. Clean Architecture (data / domain / presentation) with an MVI presentation layer, wired by Koin DI. Package root: `com.vvasilev.f1race`.

## Build, test, lint

Everything runs through the Gradle wrapper (`gradlew.bat` on Windows).

```bash
./gradlew assembleDebug          # Build debug APK
./gradlew installDebug           # Install on connected device/emulator
./gradlew testDebugUnitTest      # Run all JVM unit tests
./gradlew lint                   # Android lint

# Run a single test class or method:
./gradlew testDebugUnitTest --tests "com.vvasilev.f1race.util.BezierInterpolatorTest"
./gradlew testDebugUnitTest --tests "com.vvasilev.f1race.util.BezierInterpolatorTest.someTestMethod"
```

Requires JDK 17–21 (system Java 25 is too new for Gradle 8.10.2 — use Android Studio's JBR:
`$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'`). `minSdk` 26, `compileSdk`/`targetSdk` 35, `jvmTarget` 17.

Tests use JUnit4 + MockK + Turbine (Flow testing) + coroutines-test.

## Companion API

The app streams from the **f1-api** FastAPI backend (local repo: `C:\Users\VladimirVasilev\Projects\f1-api`, prod: `https://f1-api.fly.dev`). Run locally with `.venv\Scripts\uvicorn app.main:app --port 8000` (set `F1_LIVE_REFRESH_INTERVAL=1.0` for 1s ticks). Debug builds target `http(s)://10.0.2.2:8000` (emulator loopback; cleartext allowed only for that host via `network_security_config.xml`); release targets Fly.io. URLs and API key come from `BuildConfig` fields defined per build type in `app/build.gradle.kts`; the key is read from git-ignored `local.properties` (`f1.apiKey=...`). The API's first request after a cold start can block for minutes while FastF1 downloads session data — prime it with `curl http://127.0.0.1:8000/live/positions`.

## Architecture

**Two data sources behind one repository.** `RaceRepositoryImpl` routes between two `RaceDataSource` strategy implementations (`data/source/`) via `flatMapLatest` over a `MutableStateFlow<DataSource>` (default **LIVE**):
- **`LiveRaceDataSource`** — REST (`F1ApiClient`) for session/track/drivers, WebSocket (`KtorRaceWebSocketClient` → `/ws/live`) for the position stream, with exponential-backoff reconnect (5 attempts, 1s→15s). DTOs in `data/remote/dto/ApiDtos.kt` mirror the API's snake_case Pydantic schemas; mapping in `DtoMappers.kt` (hex team colors without `#`, epoch-seconds→ms, coords coerced to [0,1]).
- **`SimulationRaceDataSource`** — offline fallback wrapping `SimulationDataSource` (80ms tick loop, hard-coded Monza Beziers in `TrackData`, deterministic `Random(42)`).

**Source-agnostic domain model.** `DriverPosition` carries normalized `x/y` (same [0,1] space as `Track.points`), plus authoritative `racePosition`, `lap`, `speedKmh`, `gapToLeader`. `Track` is a closed polyline (`points`); the sim samples its Bezier segments into a polyline via `BezierInterpolator.samplePolyline`. Position streams emit `PositionsUpdate(positions, tickIntervalMs)` — the tick interval drives `TrackCanvas` dot animation duration (80ms sim, ~1-1.5s live), so **never hardcode animation timing**.

**MVI in the presentation layer:**
- A single immutable `RaceState` data class is the whole UI state; `RaceViewModel` exposes it as a `StateFlow` and only ever mutates via `_state.update { it.copy(...) }`.
- All UI events flow through `RaceViewModel.onIntent(RaceIntent)` (a sealed interface). To add a UI behavior: add a `RaceIntent` case, handle it in the `when` in `onIntent`, and update state.
- Standings come from the source's `racePosition` (sorted ascending in the ViewModel) — do not derive order from coordinates.
- **Auto-fallback:** if LIVE loading or streaming fails, the ViewModel switches to SIMULATION with an error banner (`fallBackToSimulation`). Switching sources clears positions and reloads track/drivers (`RaceIntent.SwitchDataSource`, LIVE/SIM chips in `RaceControls`).
- `RaceScreen` (Compose) renders `TrackCanvas`, `DriverLeaderboard`, `RaceControls`, plus loading/error overlays. `MainActivity` is the single activity.

**Track geometry math** lives in `util/`: `BezierInterpolator` (cubic Bezier evaluate/arc-length/polyline sampling — sim-internal), `TrackPathBuilder` (polyline path + the shared `PADDING` transform used by both track and dots — keep them on the same transform), `PositionInterpolator`.

**DI:** Koin modules in `di/` are aggregated in `AppModules.kt` (`appModules`) and started in `F1RaceApplication`. One module per concern (network, database, simulation, repository, usecase, viewModel). Add new bindings to the matching module.

**Persistence:** Room `F1Database` (version 2, `fallbackToDestructiveMigration`) with `DriverDao`/`TrackDao`, entities in `data/local/entity/`, type converters in `data/local/converter/`. It's a write-through cache of whichever source loaded last; the UI never reads from it today. Room schemas export to `app/schemas`.

## Conventions

- Dependencies are managed via the version catalog `gradle/libs.versions.toml` — add/upgrade libraries there, referenced as `libs.*`, not with hardcoded coordinates.
- Domain ↔ data/entity ↔ dto conversions go through mapper extension functions (`EntityMappers.kt`, `DtoMappers.kt`, `toDomain()`/`toEntity()`).
- Secrets never go in source: API key lives in git-ignored `local.properties`, surfaced via `BuildConfig`.

> Note: `README.md` describes an older "stub WebSocket" design; the live f1-api integration above is the current state.
