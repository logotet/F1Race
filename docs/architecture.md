# Architecture

F1Race follows **Clean Architecture** with three layers — **presentation**, **domain**,
and **data** — and an **MVI** presentation layer. Dependencies point inward: presentation
and data depend on domain; domain depends on nothing. Everything is wired with **Koin**.

## Layer diagram

```
┌──────────────────────────── presentation ────────────────────────────┐
│ MainActivity → RaceScreen (Compose)                                    │
│ RaceViewModel ── holds ──▶ StateFlow<RaceState>  (single immutable UI  │
│      │  onIntent(RaceIntent)                        state)             │
│      ▼                                                                 │
│ components: TrackCanvas · DriverLeaderboard · RaceControls ·          │
│             ErrorBanner · LoadingOverlay                              │
└───────────────────────────────┬───────────────────────────────────────┘
                                │ use cases (operator invoke)
┌───────────────────────────────▼─────────────────── domain ────────────┐
│ GetTrack · GetDrivers · ObserveDriverPositions ·                       │
│ StartRaceStreaming · StopRaceStreaming · SetDataSource                 │
│ RaceRepository (interface)                                             │
│ models: Track · Driver · DriverPosition · Team · RaceStatus ·         │
│         DataSource · PositionsUpdate · TrackPoint · TrackSegment      │
└───────────────────────────────┬───────────────────────────────────────┘
                                │ implements
┌───────────────────────────────▼──────────────────── data ─────────────┐
│ RaceRepositoryImpl ── flatMapLatest(MutableStateFlow<DataSource>) ──▶  │
│   ├── LiveRaceDataSource ──▶ F1ApiClient (REST) + KtorRaceWebSocket    │
│   └── SimulationRaceDataSource ──▶ SimulationDataSource + TrackData    │
│ write-through cache: Room F1Database (DriverDao / TrackDao)            │
└────────────────────────────────────────────────────────────────────────┘
        ▲ wired by Koin (di/)            ▲ math helpers (util/)
```

## The dependency rule in practice

- **domain** has no Android/framework imports except `androidx.compose.ui.graphics.Color`
  (used by `Driver.teamColor` and the `Team` enum) and kotlinx.serialization annotations
  on `TrackPoint`/`TrackSegment`. It defines the `RaceRepository` interface and the models.
- **data** implements `RaceRepository` and converts external shapes (DTOs, Room entities)
  to/from domain models via mapper extension functions.
- **presentation** depends only on domain (use cases + models); it never touches `data`
  types directly.

## MVI at a glance

- One immutable `RaceState` data class = the entire UI state, exposed as `StateFlow`.
- All events go through `RaceViewModel.onIntent(RaceIntent)` where `RaceIntent` is a
  sealed interface. State is only ever mutated via `_state.update { it.copy(...) }`.
- To add a UI behavior: add a `RaceIntent` case → handle it in the `when` in `onIntent`
  → update state. See [presentation-layer.md](presentation-layer.md).

## Koin DI wiring

Koin is started in `F1RaceApplication.onCreate` with `modules(appModules)`. `appModules`
(in `di/AppModules.kt`) aggregates six single-concern modules:

| Module | File | Provides |
|---|---|---|
| `networkModule` | `NetworkModule.kt` | `HttpClient` (OkHttp + WebSockets + ContentNegotiation + HttpTimeout + Logging), `ApiConfig` (from `BuildConfig`), `F1ApiClient`, `RaceWebSocketClient` → `KtorRaceWebSocketClient` |
| `databaseModule` | `DatabaseModule.kt` | Room `F1Database` (`fallbackToDestructiveMigration`, db name `f1race.db`), `DriverDao`, `TrackDao` |
| `simulationModule` | `SimulationModule.kt` | `SimulationDataSource`, `SimulationRaceDataSource`, `LiveRaceDataSource` |
| `repositoryModule` | `RepositoryModule.kt` | `RaceRepository` → `RaceRepositoryImpl` (injects both sources + both DAOs) |
| `useCaseModule` | `UseCaseModule.kt` | All six use cases (as `factory`) |
| `viewModelModule` | `ViewModelModule.kt` | `RaceViewModel` (Koin `viewModel { }`) |

**Scoping notes:**
- Network, database, simulation, and repository bindings are `single` (app-wide singletons).
- Use cases are `factory` (new instance per injection — they are stateless wrappers).
- `RaceViewModel` uses Koin's `viewModel { }` and is obtained in Compose via
  `koinViewModel()` in `RaceScreen`.

**Convention:** add new bindings to the module that matches the concern; if you add a new
module, register it in `appModules`.

## Where key cross-cutting concerns live

- **Source routing / switching:** `RaceRepositoryImpl` (`data/repository/`).
- **Auto-fallback to simulation:** `RaceViewModel.fallBackToSimulation` (`presentation/viewmodel/`).
- **Track geometry math:** `util/` (`BezierInterpolator`, `TrackPathBuilder`, `PositionInterpolator`).
- **Animation timing:** driven by `PositionsUpdate.tickIntervalMs` → `TrackCanvas`
  `animationDurationMs`. Never hardcode animation duration.
