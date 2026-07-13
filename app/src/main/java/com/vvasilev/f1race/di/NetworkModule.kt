package com.vvasilev.f1race.di

import com.vvasilev.f1race.BuildConfig
import com.vvasilev.f1race.data.remote.ApiConfig
import com.vvasilev.f1race.data.remote.F1ApiClient
import com.vvasilev.f1race.data.remote.KtorRaceWebSocketClient
import com.vvasilev.f1race.data.remote.RaceNotAvailableException
import com.vvasilev.f1race.data.remote.RaceWebSocketClient
import com.vvasilev.f1race.data.remote.RateLimitedException
import com.vvasilev.f1race.data.remote.ServiceUnavailableException
import com.vvasilev.f1race.data.remote.dto.ApiErrorDto
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.statement.bodyAsText
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import org.koin.dsl.module

private val errorJson = Json { ignoreUnknownKeys = true; isLenient = true }

val networkModule = module {
    single {
        HttpClient(OkHttp) {
            install(WebSockets)
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                })
            }
            install(HttpTimeout) {
                // Cold FastF1 cache on the server can make first loads slow
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 10_000
            }
            install(Logging) {
                level = LogLevel.NONE
            }
            // Throw on non-2xx so status codes can be mapped to typed errors
            expectSuccess = true
            HttpResponseValidator {
                handleResponseExceptionWithRequest { cause, _ ->
                    val response = (cause as? ResponseException)?.response
                        ?: return@handleResponseExceptionWithRequest
                    val detail = runCatching {
                        errorJson.decodeFromString<ApiErrorDto>(response.bodyAsText()).detail
                    }.getOrNull()?.takeIf { it.isNotEmpty() }
                    when (response.status.value) {
                        404 -> throw RaceNotAvailableException(detail ?: "race not available")
                        429 -> throw RateLimitedException(detail ?: "too many requests")
                        503 -> throw ServiceUnavailableException(
                            detail ?: "service temporarily unavailable",
                            response.headers["Retry-After"]?.toIntOrNull()
                        )
                    }
                }
            }
        }
    }

    single {
        ApiConfig(
            httpBaseUrl = BuildConfig.BASE_HTTP_URL,
            wsBaseUrl = BuildConfig.BASE_WS_URL,
            apiKey = BuildConfig.F1_API_KEY
        )
    }

    single { F1ApiClient(get(), get()) }

    single<RaceWebSocketClient> { KtorRaceWebSocketClient(get(), get()) }
}
