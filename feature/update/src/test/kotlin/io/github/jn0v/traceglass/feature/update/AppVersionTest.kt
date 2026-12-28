package io.github.jn0v.traceglass.feature.update

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class AppVersionTest {

    private fun version(text: String) = requireNotNull(AppVersion.parse(text)) { "$text must be read" }

    @Nested
    inner class Comparison {
        @Test
        fun `1_10_0 is newer than 1_9_0`() {
            assertTrue(version("1.10.0") > version("1.9.0"))
        }

        @Test
        fun `the major number counts before the minor, the minor before the patch`() {
            assertTrue(version("2.0.0") > version("1.99.99"))
            assertTrue(version("1.2.0") > version("1.1.99"))
            assertTrue(version("1.1.10") > version("1.1.9"))
        }

        @Test
        fun `a tag and the version it names are the same`() {
            assertEquals(version("1.2.3"), version("v1.2.3"))
            assertEquals(0, version("v1.2.3").compareTo(version("1.2.3")))
        }
    }

    @Nested
    inner class Reading {
        @Test
        fun `a tag is shown without its v`() {
            assertEquals("1.10.0", version("v1.10.0").toString())
        }

        @Test
        fun `anything but three numbers is not read`() {
            listOf(null, "", "1.2", "1.2.3.4", "v1.2.3-rc1", "release-1.2.3", "1.2.x", "1.2.99999999999").forEach {
                assertNull(AppVersion.parse(it), "'$it' must not be read as a version")
            }
        }
    }

    @Nested
    inner class OfBuild {
        @Test
        fun `a released build has its version`() {
            assertEquals(version("1.2.3"), AppVersion.ofBuild("1.2.3", isDebug = false))
        }

        @Test
        fun `a debug build has none, even with a released version's name`() {
            assertNull(AppVersion.ofBuild("1.2.3", isDebug = true))
        }

        @Test
        fun `a build made without a version has none`() {
            assertNull(AppVersion.ofBuild("0.1.0-dev", isDebug = false))
        }
    }
}
