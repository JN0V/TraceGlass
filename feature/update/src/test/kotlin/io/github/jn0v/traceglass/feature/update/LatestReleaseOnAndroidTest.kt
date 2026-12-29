package io.github.jn0v.traceglass.feature.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * GitHub's answer read by Android's own `org.json`, as on a phone: the one of the other tests
 * guards itself against deep nesting, Android's does not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LatestReleaseOnAndroidTest {

    @Test
    fun `a release is read`() {
        assertEquals(
            LatestRelease(AppVersion(1, 2, 3), hasApk = true),
            LatestRelease.read(FakeLatestReleaseSource.release("v1.2.3", "TraceGlass.apk"))
        )
    }

    @Test
    fun `an answer nested too deep is unreadable, and does not stop the app`() {
        assertNull(LatestRelease.read("""{"tag_name": "v1.2.3", "assets": """ + "[".repeat(1_000_000)))
    }
}
