# Overview

## What the app does

F1Race renders a live Formula 1 race as animated colored dots moving around a track
polyline, with a live-updating standings leaderboard, lap counter, and race-status
banner. It has two interchangeable data sources selectable from the UI:

- **LIVE** — streams real session data from the **f1-api** FastAPI backend (REST for
  static session/track/driver data, WebSocket for the position stream).
- **SIMULATION** — a fully offline, deterministic Monza simulation built from cubic
  Bezier segments. Used as the automatic fallback when the live feed is unavailable.

The app launches in **LIVE** mode and auto-falls back to SIMULATION on any live failure.

## Tech stack

| Layer | Library | Version |
|---|---|---|
| Language | Kotlin | 2.1.0 |
| UI | Jetpack Compose + Material3 | BOM 2024.12.01 |
| Async/State | Kotlin Coroutines + Flow | 1.9.0 |
| DI | Koin | BOM 4.0.2 |
| Networking | Ktor (OkHttp engine, WebSockets, ContentNegotiation, Logging) | 3.0.3 |
| Database | Room + KSP | 2.6.1 |
| Serialization | kotlinx.serialization JSON | 1.7.3 |
| Build | Android Gradle Plugin | 8.7.3 |
| Lifecycle | androidx.lifecycle | 2.8.7 |

Versions are managed centrally in `gradle/libs.versions.toml` and referenced as `libs.*`.

## SDK / toolchain

- `minSdk` 26, `compileSdk` / `targetSdk` 35, `jvmTarget` 17.
- **JDK 17–21 required.** System Java 25 is too new for Gradle 8.10.2 — use Android
  Studio's bundled JBR:
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
  ```

## Package map

Root package: `com.vvasilev.f1race`

```
com.vvasilev.f1race/
├── data/
│   ├── local/          # Room: F1Database, DAOs, entities, converters, EntityMappers
│   ├── remote/         # F1ApiClient, ApiConfig, RaceWebSocketClient, dto/ (ApiDtos, DtoMappers)
│   ├── repository/     # RaceRepositoryImpl (routes between sources)
│   ├── simulation/     # SimulationDataSource (tick loop), TrackData (Monza Beziers + roster)
│   └── source/         # RaceDataSource strategy + Live/Simulation implementations
├── di/                 # Koin modules (Network, Database, Simulation, Repository, UseCase, ViewModel)
├── domain/
│   ├── model/          # Track, Driver, DriverPosition, Team, RaceStatus, DataSource, PositionsUpdate, …
│   ├── repository/     # RaceRepository (interface)
│   └── usecase/        # GetTrack, GetDrivers, ObservePositions, Start/Stop, SetDataSource
├── presentation/
│   ├── intent/         # RaceIntent (sealed interface)
│   ├── state/          # RaceState (immutable data class)
│   ├── ui/             # MainActivity, RaceScreen, components/, theme/
│   └── viewmodel/      # RaceViewModel
├── util/               # BezierInterpolator, TrackPathBuilder, PositionInterpolator
└── F1RaceApplication.kt
```

## Build, run, and test

Everything runs through the Gradle wrapper (`gradlew.bat` on Windows; POSIX `./gradlew` shown).

```bash
./gradlew assembleDebug          # Build debug APK
./gradlew installDebug           # Install on a connected device/emulator
./gradlew testDebugUnitTest      # Run all JVM unit tests
./gradlew lint                   # Android lint

# Run a single test class or method:
./gradlew testDebugUnitTest --tests "com.vvasilev.f1race.util.BezierInterpolatorTest"
./gradlew testDebugUnitTest --tests "com.vvasilev.f1race.util.BezierInterpolatorTest.someTestMethod"
```

## Companion backend (f1-api)

- Local repo: `C:\Users\VladimirVasilev\Projects\f1-api`; production: `https://f1-api.fly.dev`.
- Run locally: `.venv\Scripts\uvicorn app.main:app --port 8000` (set
  `F1_LIVE_REFRESH_INTERVAL=1.0` for 1s ticks).
- Debug builds target `http(s)://10.0.2.2:8000` (emulator loopback); release targets Fly.io.
- The API's **first request after a cold start can block for minutes** while FastF1
  downloads session data — prime it with `curl http://127.0.0.1:8000/live/positions`.
- URLs and the API key are injected via `BuildConfig` per build type; the key comes from
  git-ignored `local.properties` (`f1.apiKey=...`). See [api-integration.md](api-integration.md).

## Secrets

The API key is never committed. It lives in git-ignored `local.properties` and is read in
`app/build.gradle.kts`, surfaced as `BuildConfig.F1_API_KEY`.
