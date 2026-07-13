package com.vvasilev.f1race.data.remote

/** Endpoint configuration, sourced from BuildConfig per build type. */
data class ApiConfig(
    val httpBaseUrl: String,
    val wsBaseUrl: String,
    val apiKey: String
)
