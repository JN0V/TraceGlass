package io.github.jn0v.traceglass.feature.update

import io.github.jn0v.traceglass.feature.update.FakeLatestReleaseSource.Companion.release
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LatestReleaseTest {

    private val version = AppVersion(1, 2, 3)

    @Test
    fun `a release holding TraceGlass_apk is read with its version`() {
        assertEquals(
            LatestRelease(version, hasApk = true),
            LatestRelease.read(release("v1.2.3", "notes.txt", "TraceGlass.apk"))
        )
    }

    @Test
    fun `a release without that file is read as holding no APK`() {
        val expected = LatestRelease(version, hasApk = false)
        assertEquals(expected, LatestRelease.read(release("v1.2.3")))
        assertEquals(expected, LatestRelease.read(release("v1.2.3", "TraceGlass.apk.sha256", "app-release.apk")))
        assertEquals(expected, LatestRelease.read("""{"tag_name": "v1.2.3"}"""))
    }

    @Test
    fun `an answer that is not a release is unreadable`() {
        listOf(
            "",
            "<html>Sign in to this network</html>",
            "[]",
            "null",
            "{}",
            """{"tag_name": null, "assets": []}""",
            release("nightly", "TraceGlass.apk")
        ).forEach { assertNull(LatestRelease.read(it), "must be unreadable: $it") }
    }
}
