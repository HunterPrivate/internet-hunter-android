package org.internethunter.android.health

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** A successful tunnel start is not enough: at least one real HTTPS check must pass. */
object ConnectivityProbe {
    data class Result(val connected: Boolean, val latencyMs: Long?, val successfulEndpoint: String?)

    private val endpoints = listOf(
        "https://cp.cloudflare.com/generate_204",
        "https://www.gstatic.com/generate_204",
        "https://connectivitycheck.gstatic.com/generate_204",
    )

    suspend fun check(): Result = withContext(Dispatchers.IO) {
        for (endpoint in endpoints) {
            var connection: HttpURLConnection? = null
            try {
                val endpointStart = System.nanoTime()
                connection = URI(endpoint).toURL().openConnection() as HttpURLConnection
                connection.connectTimeout = 5_000
                connection.readTimeout = 5_000
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.setRequestProperty("Cache-Control", "no-cache")
                connection.requestMethod = "GET"
                val code = connection.responseCode
                if (code == 204) {
                    return@withContext Result(true, (System.nanoTime() - endpointStart) / 1_000_000L, endpoint)
                }
            } catch (_: Exception) {
                // Do not log endpoints with profile data or exception strings.
            } finally {
                connection?.disconnect()
            }
        }
        Result(false, null, null)
    }
}
