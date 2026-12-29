package io.github.jn0v.traceglass.feature.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executor

/**
 * Asks GitHub's public API for the latest release: the app's only network call.
 *
 * It says nothing about the phone or the person. Without a `User-Agent` of its own, Android
 * would send the phone's model and system version; GitHub refuses a request that has none.
 *
 * A cancelled ask returns at once, even while the phone is still looking for GitHub's address:
 * the connection is then closed behind it.
 */
class GitHubLatestReleaseSource(
    private val url: URL = URL(LATEST_RELEASE_API),
    private val executor: Executor = Dispatchers.IO.asExecutor()
) : LatestReleaseSource {

    override suspend fun fetch(): String = suspendCancellableCoroutine { continuation ->
        val connection = url.openConnection() as HttpURLConnection
        continuation.invokeOnCancellation { executor.execute { connection.disconnect() } }
        executor.execute { continuation.resumeWith(runCatching { read(connection) }) }
    }

    private fun read(connection: HttpURLConnection): String =
        try {
            connection.connectTimeout = STEP_TIMEOUT_MS
            connection.readTimeout = STEP_TIMEOUT_MS
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "TraceGlass")
            if (connection.responseCode == HttpURLConnection.HTTP_OK) readText(connection.inputStream) else ""
        } finally {
            connection.disconnect()
        }

    /** The whole text, or an empty one past [MAX_ANSWER_BYTES]: it must not fill the memory. */
    private fun readText(body: InputStream): String = body.use {
        val text = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = it.read(buffer)
            if (count < 0) break
            if (text.size() + count > MAX_ANSWER_BYTES) return@use ""
            text.write(buffer, 0, count)
        }
        text.toByteArray().decodeToString()
    }

    private companion object {
        const val LATEST_RELEASE_API = "https://api.github.com/repos/JN0V/TraceGlass/releases/latest"

        /** The longest wait of one step; [UpdateChecker] bounds the whole ask. */
        const val STEP_TIMEOUT_MS = 30_000

        /** GitHub's answer is a few KB. */
        const val MAX_ANSWER_BYTES = 1024 * 1024
    }
}
