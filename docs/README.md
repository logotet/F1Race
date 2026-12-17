# F1Race — Technical Documentation

Deep-reference documentation for the **F1Race** Android app: a real-time Formula 1
race visualization that streams live positions from the **f1-api** backend and falls
back to a local Monza simulation when the live feed is unavailable.

> **Source of truth: the current working tree.** These docs describe the code **as it
> exists on disk today**, which includes a substantial body of **uncommitted** work
> (the live f1-api integration, the `data/source/` strategy layer, new domain models,
> and their tests). The committed `README.md` describes an older "stub WebSocket"
> design and is **stale**. See [uncommitted-changes.md](uncommitted-changes.md) for the
> exact committed-vs-working-tree delta.

## Document map

| Doc | Read this to understand… |
|---|---|
| [overview.md](overview.md) | What the app does, tech stack + versions, package map, build/run/test commands |
| [architecture.md](architecture.md) | Clean Architecture layers, the dependency rule, and Koin DI wiring |
| [data-layer.md](data-layer.md) | The two-data-source strategy, repository routing, and Room persistence |
| [api-integration.md](api-integration.md) | The f1-api REST + WebSocket client, DTOs, mappers, and network config |
| [domain-layer.md](domain-layer.md) | Domain models, the repository interface, and use cases |
| [presentation-layer.md](presentation-layer.md) | MVI (state/intent/ViewModel), `RaceScreen`, and Compose components |
| [data-flow.md](data-flow.md) | End-to-end sequences: load, stream, switch source, auto-fallback |
| [geometry-util.md](geometry-util.md) | Bezier math, the shared canvas transform, and position interpolation |
| [testing.md](testing.md) | Test inventory, tooling, and how to run a single test |
| [uncommitted-changes.md](uncommitted-changes.md) | The in-flight change set (new/modified/deleted files) |

## How the docs are organized

- Each doc goes down to **per-file / per-class / per-function** detail for the code it
  covers. Simple data classes get a compact field table; non-trivial logic (ViewModel,
  repository, data sources, geometry) is described function by function.
- Diagrams are ASCII / Mermaid so they render on GitHub without extra tooling.
- Fully-qualified package root throughout: `com.vvasilev.f1race`.

## One-paragraph orientation

`RaceViewModel` (MVI) drives a single immutable `RaceState`. It calls use cases that
delegate to `RaceRepository`. `RaceRepositoryImpl` routes every call to one of two
`RaceDataSource` strategies — **LIVE** (`LiveRaceDataSource`, REST + WebSocket against
f1-api) or **SIMULATION** (`SimulationRaceDataSource`, an offline Monza Bezier sim) —
switching via `flatMapLatest` over a `MutableStateFlow<DataSource>`. Both sources emit a
source-agnostic `LiveStreamEvent` stream — `Positions` ticks carrying
`PositionsUpdate(positions, tickIntervalMs)` plus non-fatal `Notice` events; the tick
interval drives dot animation duration in `TrackCanvas`. If LIVE fails, the ViewModel
auto-falls back to SIMULATION with an error banner. Everything is wired by Koin.
