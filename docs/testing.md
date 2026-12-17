# Testing

JVM unit tests live under `app/src/test/java/com/vvasilev/f1race/`. Tooling: **JUnit4**,
**MockK** (mocking), **Turbine** (Flow assertions), and **kotlinx-coroutines-test**.

## Running tests

```bash
./gradlew testDebugUnitTest                # all JVM unit tests

# a single class:
./gradlew testDebugUnitTest --tests "com.vvasilev.f1race.util.BezierInterpolatorTest"

# a single method:
./gradlew testDebugUnitTest --tests "com.vvasilev.f1race.util.BezierInterpolatorTest.someTestMethod"
```

> Requires JDK 17–21 (see [overview.md](overview.md) for the `JAVA_HOME` note).

Instrumented Compose UI tests are configured (`compose-ui-test-junit4`,
`compose-ui-test-manifest`) but there are no `androidTest` sources today.

## Test inventory

| Test file | Under test | `@Test`s | Focus |
|---|---|---|---|
| `util/BezierInterpolatorTest.kt` | `BezierInterpolator` | 7 | evaluate, arc-length table, arcLengthToT, polyline sampling, segment length |
| `util/TrackPathBuilderTest.kt` | `TrackPathBuilder` | 3 | `normalizedToCanvas` padding transform, path building |
| `data/remote/dto/DtoMappersTest.kt` | `DtoMappers` | 7 | team-color parsing, DTO→domain mappings, `toPositionsUpdate` coercion & unit conversion |
| `data/repository/RaceRepositoryImplTest.kt` | `RaceRepositoryImpl` | 4 | source routing, `setDataSource`, streaming start/stop |
| `data/source/LiveRaceDataSourceTest.kt` | `LiveRaceDataSource` | 5 | position mapping, retry-then-propagate, recovery after transient failures, `Notice`/`RaceNotAvailable` handling |
| `data/simulation/SimulationDataSourceTest.kt` | `SimulationDataSource` | 2 | deterministic tick output / standings |
| `presentation/viewmodel/RaceViewModelTest.kt` | `RaceViewModel` | 6 | intent handling, standings by `racePosition`, state updates, auto-fallback, feed-notice |

> Several of these test files are **new/untracked** (the live-API migration added
> `data/remote/`, `data/repository/`, `data/source/`, and `presentation/` test packages plus
> `util/TrackPathBuilderTest.kt`). `SimulationDataSourceTest.kt` was **modified**. See
> [uncommitted-changes.md](uncommitted-changes.md).

## Conventions

- Test package mirrors the production package path.
- Use Turbine (`flow.test { … }`) for asserting `Flow` emissions and coroutines-test
  (`runTest`, virtual time) for time-based logic like the simulation tick loop and backoff.
- Prefer the smallest targeted `--tests` selector while iterating; run the full
  `testDebugUnitTest` before concluding.
