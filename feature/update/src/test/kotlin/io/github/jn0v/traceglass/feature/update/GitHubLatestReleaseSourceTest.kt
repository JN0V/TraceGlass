package io.github.jn0v.traceglass.feature.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Asks a small server on this machine: what goes out, and what is made of its answer. */
class GitHubLatestReleaseSourceTest {

    private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    private val request = CompletableFuture<List<String>>()

    @AfterEach
    fun tearDown() {
        server.close()
    }

    /** Takes one request and gives [answer]; with null, says nothing and keeps the line open. */
    private fun serve(answer: String?) {
        thread(isDaemon = true) {
            runCatching {
                val socket = server.accept()
                val lines = socket.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }
                request.complete(lines.toList())
                if (answer != null) socket.use { it.getOutputStream().write(answer.toByteArray()) }
            }
        }
    }

    private fun source() = GitHubLatestReleaseSource(
        URL("http://${server.inetAddress.hostAddress}:${server.localPort}/repos/JN0V/TraceGlass/releases/latest")
    )

    @Test
    fun `gives the answer's text`() = runBlocking {
        serve("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}")

        assertEquals("{}", source().fetch())
    }

    @Test
    fun `says nothing of the phone or the person`() = runBlocking {
        System.setProperty("http.agent", "Dalvik/2.1.0 (Linux; U; Android 16; Pixel 9 Pro)")
        try {
            serve("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}")
            source().fetch()
        } finally {
            System.clearProperty("http.agent")
        }

        val lines = request.get(5, TimeUnit.SECONDS)
        assertEquals("GET /repos/JN0V/TraceGlass/releases/latest HTTP/1.1", lines.first())
        assertTrue("User-Agent: TraceGlass" in lines, "the app names itself and nothing more: $lines")
        val names = lines.drop(1).map { it.substringBefore(':').lowercase() }.toSet()
        val expected = setOf("accept", "user-agent", "host", "connection", "cache-control", "pragma")
        assertTrue(expected.containsAll(names), "unexpected headers: ${names - expected}")
    }

    @Test
    fun `a refusal is an answer, with nothing to use in it`() {
        listOf("404 Not Found", "403 Forbidden", "500 Internal Server Error").forEach { status ->
            serve("HTTP/1.1 $status\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}")

            assertEquals("", runBlocking { source().fetch() }, status)
        }
    }

    @Test
    fun `no server is a failure`() {
        server.close()

        assertThrows(IOException::class.java) { runBlocking { source().fetch() } }
    }

    @Test
    fun `an answer of 1 MB is read whole`() = runBlocking {
        val body = "x".repeat(1024 * 1024)
        serve("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$body")

        assertEquals(body.length, source().fetch().length)
    }

    @Test
    fun `a longer answer is dropped, not read to its end`() = runBlocking {
        val sentMb = CompletableFuture<Int>()
        thread(isDaemon = true) {
            var sent = 0
            runCatching {
                server.accept().use { socket ->
                    val out = socket.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n".toByteArray())
                    val megabyte = ByteArray(1024 * 1024) { 'x'.code.toByte() }
                    while (sent < 100) {
                        out.write(megabyte)
                        sent++
                    }
                }
            }
            sentMb.complete(sent)
        }

        assertEquals("", source().fetch())
        val sent = sentMb.get(20, TimeUnit.SECONDS)
        assertTrue(sent < 100, "the app took all $sent MB")
    }

    @Test
    fun `a server that never answers does not hold the caller past its time`() = runBlocking {
        serve(answer = null)
        val start = System.nanoTime()

        val answer = withContext(Dispatchers.Default) { withTimeoutOrNull(300) { source().fetch() } }

        assertNull(answer)
        val waitedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
        assertFalse(waitedMs > 5_000, "waited $waitedMs ms")
    }
}
