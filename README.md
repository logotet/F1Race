# F1Race

> A real-time Formula 1 race visualization app for Android — streams a replay of the latest completed Grand Prix from a companion [f1-api](https://f1-api.fly.dev) backend, with an offline simulation fallback. Built as a showcase of modern Android development and a playground for [Claude Code](https://claude.ai/code).

![Min SDK](https://img.shields.io/badge/min%20SDK-26-brightgreen)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-blue)
![Compose](https://img.shields.io/badge/Compose%20BOM-2024.12.01-purple)
![License](https://img.shields.io/badge/license-MIT-lightgrey)

---

## Features

- **LIVE mode** — real track layouts, driver rosters, and fastest-lap telemetry for the most recently completed Grand Prix, streamed over a WebSocket from the f1-api backend (~1–1.5 s ticks)
- **SIM mode** — fully offline Monza simulation: cubic Bezier track with arc-length parameterization for uniform-speed motion, 80 ms ticks, deterministic
- **Runtime source switching** with automatic fallback: if the live feed fails to load or drops (after backoff reconnect attempts), the app switches to simulation and shows an error banner
- Animated driver dots colored by constructor and scaled by current speed (km/h)
- Dot animation duration driven by the source's tick interval — smooth on both 80 ms sim and ~1 s live updates
- Real-time leaderboard sorted by the source's authoritative race positions (never derived from coordinates)
- Lap counter, race status banner, tap a driver on the track or leaderboard to select them
- MVI architecture — single immutable `RaceState`, all mutations via `RaceIntent`
- Room v2 write-through cache of whichever source loaded last

## Architecture

```
┌──────────────────────────────────────────────────────┐
│                    Presentation                       │
│  RaceScreen → RaceViewModel → RaceState / RaceIntent  │
│  TrackCanvas · DriverLeaderboard · RaceControls       │
│  (LIVE/SIM chips · auto-fallback with error banner)   │
└────────────────────┬─────────────────────────────────┘
                     │ use cases
┌────────────────────▼─────────────────────────────────┐
│                     Domain                            │
│  Track · Driver · DriverPosition · PositionsUpdate    │
│  DataSource (LIVE / SIMULATION) · RaceStatus          │
│  GetTrack · GetDrivers · ObservePositions ·           │
│  SetDataSource · Start/StopStreaming                  │
│  RaceRepository (interface)                           │
└────────────────────┬─────────────────────────────────┘
                     │ implements
┌────────────────────▼─────────────────────────────────┐
│                      Data                             │
│  RaceRepositoryImpl ── flatMapLatest ──┐              │
│    ├─ LiveRaceDataSource               │ strategy     │
│    │    F1ApiClient (REST)             │ (data/source)│
│    │    KtorRaceWebSocketClient        │              │
│    │    (/ws/live, backoff reconnect)  │              │
│    └─ SimulationRaceDataSource ────────┘              │
│         SimulationDataSource · TrackData (Monza)      │
│  Room (F1Database v2) — write-through cache           │
└──────────────────────────────────────────────────────┘
        ↑ wired by Koin DI (di/)
        ↑ math helpers in util/ (BezierInterpolator …)
```

---

## Companion API

The app streams from **f1-api**, a FastAPI backend that serves precomputed race bundles (track layout, roster, fastest-lap telemetry) over REST and pushes merged position+timing updates on the `/ws/live` WebSocket. "Live" is a replay of the most recently completed race — drivers traverse their real fastest-lap traces, staggered by grid position.

| Build type | Base URL | Notes |
|---|---|---|
| debug | `http://10.0.2.2:8000` | emulator loopback to a local `uvicorn app.main:app --port 8000`; cleartext is allowed only for this host |
| release | `https://f1-api.fly.dev` | Fly.io deployment |

URLs and the API key come from `BuildConfig` fields. The key is **never committed** — put it in git-ignored `local.properties`:

```properties
f1.apiKey=<your key>
```

---

## Tech Stack

| Layer | Library | Version |
|---|---|---|
| UI | Jetpack Compose + Material3 | BOM 2024.12.01 |
| State | Kotlin Coroutines + Flow | 1.9.0 |
| DI | Koin | 4.0.2 |
| Networking | Ktor (OkHttp engine, WebSockets, kotlinx-serialization) | 3.0.3 |
| Database | Room + KSP | 2.6.1 |
| Serialization | kotlinx.serialization | 1.7.3 |
| Language | Kotlin | 2.1.0 |
| Build | AGP | 8.7.3 |
| Testing | JUnit4 + MockK + Turbine + coroutines-test | — |

---

## Project Structure

```
app/src/main/java/com/vvasilev/f1race/
├── data/
│   ├── local/          # Room database (v2), DAOs, entities, converters
│   ├── remote/         # F1ApiClient, ApiConfig, KtorRaceWebSocketClient, DTOs, mappers
│   ├── repository/     # RaceRepositoryImpl (flatMapLatest source routing)
│   ├── simulation/     # SimulationDataSource, TrackData (Monza Beziers)
│   └── source/         # RaceDataSource strategy: Live / Simulation
├── di/                 # Koin modules (Network, Database, Repo, UseCase, VM …)
├── domain/
│   ├── model/          # Track, Driver, DriverPosition, PositionsUpdate, DataSource …
│   ├── repository/     # RaceRepository interface
│   └── usecase/        # GetTrack, GetDrivers, ObservePositions, SetDataSource, Start/Stop
├── presentation/
│   ├── intent/         # RaceIntent (sealed interface)
│   ├── state/          # RaceState (immutable data class)
│   ├── ui/
│   │   ├── components/ # TrackCanvas, DriverLeaderboard, RaceControls, ErrorBanner …
│   │   └── theme/      # Color, Type, Theme
│   └── viewmodel/      # RaceViewModel
├── util/               # BezierInterpolator, TrackPathBuilder, PositionInterpolator
└── F1RaceApplication.kt
```

---

## Getting Started

**Prerequisites**
- Android Studio Iguana or newer
- JDK 17–21 (newer JDKs are not supported by Gradle 8.10.2 — Android Studio's bundled JBR works)
- Android device / emulator running API 26+
- API key in `local.properties` (see [Companion API](#companion-api)); without it, LIVE mode falls back to simulation

**Build & run**
```bash
git clone https://github.com/logotet/F1Race.git
cd F1Race
./gradlew assembleDebug
# Install on connected device:
./gradlew installDebug
```

**LIVE mode in debug builds** — run the API locally so the emulator can reach it:
```bash
cd ../f1-api
.venv/Scripts/uvicorn app.main:app --port 8000
```

**Run unit tests**
```bash
./gradlew testDebugUnitTest
```

---

## Claude Code Playground

This project is intentionally well-layered so it works as a hands-on demo of what [Claude Code](https://claude.ai/code) can do on a real Android codebase.

### Extend the App

```
Add a race picker backed by the API's GET /races endpoint so the user can replay any ingested Grand Prix.
```
```
Add a pit-stop mechanic to the simulation: once per race, each driver pauses for 3 seconds at segment 5.
```
```
Show a reconnect indicator while the live WebSocket is backing off, before the simulation fallback kicks in.
```
```
Add a race countdown: show "3 … 2 … 1 … GO" before StartStreaming triggers the stream.
```

### Refactor & Improve

```
Extract the driver dot drawing logic from TrackCanvas into its own composable function.
```
```
Add a dark/light theme toggle button to RaceControls and wire it to the app theme.
```
```
Serve the leaderboard from the Room cache while the track and drivers are loading, so the UI is never empty on a warm start.
```

---

## License

MIT — see [LICENSE](LICENSE) for details.
