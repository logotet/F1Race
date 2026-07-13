package com.vvasilev.f1race.data.remote

/**
 * The requested race has no ingested bundle on the server (HTTP 404, or a
 * WebSocket error frame without retry_after). Permanent until the race is
 * ingested — callers must not retry.
 */
class RaceNotAvailableException(detail: String) : Exception(detail)

/**
 * Temporary upstream outage (HTTP 503 + Retry-After). Safe to retry after
 * [retryAfterSec] seconds.
 */
class ServiceUnavailableException(
    detail: String,
    val retryAfterSec: Int?
) : Exception(detail)

/** This client exceeded the API's per-IP rate limit (HTTP 429). */
class RateLimitedException(detail: String) : Exception(detail)
