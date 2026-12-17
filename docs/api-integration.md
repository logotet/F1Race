# API Integration (f1-api)

The **LIVE** data source talks to the **f1-api** FastAPI backend: REST for static
session/track/driver data and a WebSocket for the position stream. All remote code lives
in `com.vvasilev.f1race.data.remote`.

- Local backend repo: `C:\Users\VladimirVasilev\Projects\f1-api`
- Production: `https://f1-api.fly.dev`

## Configuration & secrets

### `ApiConfig`

`data/remote/ApiConfig.kt`

```kotlin
data class ApiConfig(val httpBaseUrl: String, val wsBaseUrl: String, val apiKey: String)
```

Provided as a Koin `single` in `NetworkModule`, populated from `BuildConfig`:

```kotlin
ApiConfig(
    httpBaseUrl = BuildConfig.BASE_HTTP_URL,
    wsBaseUrl   = BuildConfig.BASE_WS_URL,
    apiKey      = BuildConfig.F1_API_KEY,
)
```

### BuildConfig fields (per build type, `app/build.gradle.kts`)

| Build type | `BASE_HTTP_URL` | `BASE_WS_URL` |
|---|---|---|
| **debug** | `http://10.0.2.2:8000` | `ws://10.0.2.2:8000` |
| **release** | `https://f1-api.fly.dev` | `wss://f1-api.fly.dev` |

`10.0.2.2` is the Android emulator's loopback to the host machine. The API key is read
from git-ignored `local.properties` (`f1.apiKey=...`) in `build.gradle.kts` and injected as
`BuildConfig.F1_API_KEY` for both build types.

### Network security config

`app/src/main/res/xml/network_security_config.xml`, referenced from `AndroidManifest.xml`
via `android:networkSecurityConfig`. HTTPS is enforced everywhere except two cleartext
loopback hosts for local dev:

- `10.0.2.2` — emulator → host.
- `127.0.0.1` — physical device via `adb reverse tcp:8000 tcp:8000`.

`AndroidManifest.xml` also declares `<uses-permission android:name="android.permission.INTERNET" />`.

### Cold-start warning

The API's **first request after a cold start can block for minutes** while FastF1
downloads session data. Prime it before running the app:

```bash
curl http://127.0.0.1:8000/live/positions
```

The Ktor client's `requestTimeoutMillis` is set to 30s partly to tolerate slow first loads.

## HTTP client (`NetworkModule`)

A single `HttpClient(OkHttp)` is provided with:

- `WebSockets`
- `ContentNegotiation` with kotlinx `json { ignoreUnknownKeys = true; isLenient = true }`
- `HttpTimeout` (`requestTimeoutMillis = 30_000`, `connectTimeoutMillis = 10_000`)
- `Logging` (`level = LogLevel.NONE`)
- `expectSuccess = true` + an `HttpResponseValidator` that maps **non-2xx REST responses**
  to typed exceptions (decoding the `ApiErrorDto` body for a `detail` message):

  | Status | Exception |
  |---|---|
  | 404 | `RaceNotAvailableException` |
  | 429 | `RateLimitedException` |
  | 503 | `ServiceUnavailableException(detail, retryAfterSec = Retry-After header)` |

## Typed API exceptions (`data/remote/ApiExceptions.kt`)

| Exception | Raised on | Retry? |
|---|---|---|
| `RaceNotAvailableException(detail)` | HTTP 404, or a WS error frame **without** `retry_after` | **No** — permanent until the race is ingested |
| `ServiceUnavailableException(detail, retryAfterSec)` | HTTP 503 + `Retry-After` | Yes, after `retryAfterSec` |
| `RateLimitedException(detail)` | HTTP 429 (per-IP rate limit) | Caller's discretion |

These drive the ViewModel's fallback messaging and `LiveRaceDataSource`'s retry decision.

## REST client — `F1ApiClient`

`data/remote/F1ApiClient.kt`. Every request adds the `X-API-Key` header when the key is
non-empty (`HttpRequestBuilder.apiKey()`). Non-2xx responses throw the typed exceptions
above (via the client's `HttpResponseValidator`).

| Method | Endpoint | Returns |
|---|---|---|
| `getCurrentSession()` | `GET {http}/session/current` | `SessionInfoDto` |
| `getTrack(year, round)` | `GET {http}/track/{year}/{round}` | `TrackLayoutDto` |
| `getDrivers(year, round)` | `GET {http}/drivers/{year}/{round}` | `DriversResponseDto` |

## WebSocket client — `RaceWebSocketClient`

`data/remote/RaceWebSocketClient.kt`

```kotlin
sealed interface LiveWsEvent {
    data class Update(val update: LiveUpdateDto) : LiveWsEvent   // a position/timing tick
    data class Notice(val detail: String, val retryAfterSec: Int?) : LiveWsEvent  // temporary outage
}

interface RaceWebSocketClient {
    fun connect(year: Int? = null, round: Int? = null): Flow<LiveWsEvent>
}
```

Implementation `KtorRaceWebSocketClient`:

- Builds `"{ws}/ws/live"` with optional `?year=&round=` query params (server resolves the
  current session when omitted).
- Adds the `X-API-Key` header when present.
- Uses a lenient `Json { ignoreUnknownKeys = true; isLenient = true }`.
- For each incoming `Frame.Text`, parses to a `JsonObject` and **discriminates on the
  `type` field** (defaulting to `"update"`):
  - **`"error"`** → decodes `WsErrorDto`. If `retry_after` is present, it's a **temporary**
    outage: emits `LiveWsEvent.Notice(detail, retryAfter)` and **keeps the socket open**.
    If `retry_after` is absent, the race has no data: **throws `RaceNotAvailableException`**
    (the server closes right after this frame).
  - **anything else** → decodes `LiveUpdateDto` and emits `LiveWsEvent.Update`. Frames of
    unknown shape are **skipped** (not fatal) for forward compatibility with new frame types.
- Reconnection/backoff is **not** here — it's in `LiveRaceDataSource.observePositions()`
  via `retryWhen` (which skips `RaceNotAvailableException`).

## DTOs — `data/remote/dto/ApiDtos.kt`

All `@Serializable`, mirroring the API's snake_case Pydantic schemas (`@SerialName` maps
snake_case → camelCase).

| DTO | Notable fields |
|---|---|
| `SessionInfoDto` | `year`, `round`, `eventName`, `sessionType`, `sessionName`, `location`, `country`, `startTimeUtc?`, `isLive` |
| `TrackPointDto` | `x`, `y` |
| `TrackLayoutDto` | `year`, `round`, `circuitName`, `points: List<TrackPointDto>` |
| `ApiDriverDto` | `driverId`, `number`, `abbreviation`, `fullName`, `team`, `teamColor` (hex **without** `#`) |
| `DriversResponseDto` | `year`, `round`, `drivers: List<ApiDriverDto>` |
| `LiveDriverStateDto` | `driverId`, `number`, `x`, `y`, `speed?`, `position`, `lap`, `lastLapTime?`, `gapToLeader?` |
| `LiveUpdateDto` | `type`, `year`, `round`, `timestamp` (epoch **seconds**), `interval` (tick **seconds**), `drivers` |
| `WsErrorDto` | `type` (default `"error"`), `detail`, `retryAfter` (`@SerialName("retry_after")`, `Int?`) — present on temporary outages, absent when the race isn't available |
| `ApiErrorDto` | `detail` — shared error-body shape for all non-2xx REST responses |

## Mappers — `data/remote/dto/DtoMappers.kt`

| Mapper | Notes |
|---|---|
| `parseTeamColor(hex)` | Parses `team_color` (hex without `#`) to a Compose `Color`; ORs `0xFF000000` for full alpha; falls back to `Color.White` on parse failure (`runCatching`). |
| `TrackLayoutDto.toDomain(country, totalLaps = 53)` | `circuitName → name`, maps `points` to `TrackPoint`; caller passes `country` from the session. |
| `ApiDriverDto.toDomain()` | `driverId → id`, `fullName → name`, `team → teamName`, `teamColor` via `parseTeamColor`. |
| `LiveUpdateDto.toPositionsUpdate()` | Converts `timestamp`×1000 → ms; builds `DriverPosition` per driver with **`x`/`y` coerced into [0,1]** (telemetry can slightly exceed the reference-lap bounds), `speed ?: 0f`, and `gapToLeader`; sets `tickIntervalMs = interval×1000`. |

> `data/remote/dto/DriverPositionDto.kt` was **deleted** in the live-API migration; the
> stream now decodes into `LiveUpdateDto` / `LiveDriverStateDto` and maps to the domain
> `PositionsUpdate`. See [uncommitted-changes.md](uncommitted-changes.md).
