package io.github.jn0v.traceglass.feature.update

import io.github.jn0v.traceglass.feature.update.FakeLatestReleaseSource.Companion.release
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateCheckerTest {

    private val repository = FakeUpdateRepository()
    private val source = FakeLatestReleaseSource { release("v1.10.0", "TraceGlass.apk") }

    /** The phone's clock, moved by hand. */
    private var clock = TimeUnit.DAYS.toMillis(20_000)
    private val day = TimeUnit.DAYS.toMillis(1)
    private val minute = TimeUnit.MINUTES.toMillis(1)

    private fun checker(installed: AppVersion? = AppVersion(1, 9, 0)) =
        UpdateChecker(installed, source, repository, now = { clock })

    @Nested
    inner class Offer {
        @Test
        fun `a newer release holding the APK is offered`() = runTest {
            assertEquals(AppVersion(1, 10, 0), checker().versionToOffer())
        }

        @Test
        fun `the installed version and an older one are not offered`() = runTest {
            assertNull(checker(AppVersion(1, 10, 0)).versionToOffer())
            assertNull(checker(AppVersion(2, 0, 0)).versionToOffer())
        }

        @Test
        fun `a newer release without the APK is not offered, and the day is used`() = runTest {
            source.answer = { release("v1.10.0", "notes.txt") }

            assertNull(checker().versionToOffer())
            assertNull(checker().versionToOffer())
            assertEquals(1, source.askCount)
        }

        @Test
        fun `a build that was not released never asks`() = runTest {
            assertNull(checker(installed = null).versionToOffer())

            assertEquals(0, source.askCount)
            assertEquals(UpdateData(), repository.current)
        }

        @Test
        fun `a storage that refuses writes does not hide the offer`() = runTest {
            repository.refusesWrites = true

            assertEquals(AppVersion(1, 10, 0), checker().versionToOffer())
        }
    }

    @Nested
    inner class OnceADay {
        @Test
        fun `within a day the last answer serves, without asking again`() = runTest {
            checker().versionToOffer()
            clock += day - minute

            assertEquals(AppVersion(1, 10, 0), checker().versionToOffer())
            assertEquals(1, source.askCount)
        }

        @Test
        fun `once the update is installed, the kept answer offers nothing`() = runTest {
            checker().versionToOffer()

            assertNull(checker(AppVersion(1, 10, 0)).versionToOffer())
            assertEquals(1, source.askCount)
        }

        @Test
        fun `after a day it asks again`() = runTest {
            checker().versionToOffer()
            clock += day
            source.answer = { release("v1.11.0", "TraceGlass.apk") }

            assertEquals(AppVersion(1, 11, 0), checker().versionToOffer())
            assertEquals(2, source.askCount)
        }

        @Test
        fun `a clock set back does not stop the asks`() = runTest {
            checker().versionToOffer()
            clock -= 365 * day

            checker().versionToOffer()
            assertEquals(2, source.askCount)
        }
    }

    @Nested
    inner class FailedAsk {
        private suspend fun assertSilentAndNotCounted() {
            assertNull(checker().versionToOffer())
            assertNull(repository.current.lastCheckAt, "a failed ask must not count for the day")
        }

        @Test
        fun `no network is silent, and the next return asks again`() = runTest {
            source.answer = { throw IOException("no network") }
            assertSilentAndNotCounted()

            source.answer = { release("v1.10.0", "TraceGlass.apk") }
            assertEquals(AppVersion(1, 10, 0), checker().versionToOffer())
            assertEquals(2, source.askCount)
        }

        @Test
        fun `no answer within 30 seconds is silent and does not count`() = runTest {
            source.answersAfterMs = 31_000
            assertSilentAndNotCounted()
            assertEquals(30_000, currentTime)
        }

        @Test
        fun `an answer just before 30 seconds serves`() = runTest {
            source.answersAfterMs = 29_000
            assertEquals(AppVersion(1, 10, 0), checker().versionToOffer())
        }

        @Test
        fun `a failed ask keeps the time of the last good one`() = runTest {
            checker().versionToOffer()
            val lastGood = repository.current
            clock += 2 * day
            source.answer = { throw IOException("no network") }

            assertNull(checker().versionToOffer())
            assertEquals(lastGood, repository.current)
        }
    }

    @Nested
    inner class UnusableAnswer {
        @Test
        fun `an answer the app cannot use is silent, and counts for the day`() = runTest {
            val refusal = ""
            listOf(refusal, "<html>", "{}", release("nightly", "TraceGlass.apk")).forEach { text ->
                val source = FakeLatestReleaseSource { text }
                val checker = UpdateChecker(AppVersion(1, 9, 0), source, FakeUpdateRepository(), now = { clock })

                repeat(3) { assertNull(checker.versionToOffer()) }
                assertEquals(1, source.askCount, "asks for: ${text.take(40)}")
            }
        }

        @Test
        fun `the next day it asks again`() = runTest {
            source.answer = { "" }
            checker().versionToOffer()
            clock += day
            source.answer = { release("v1.10.0", "TraceGlass.apk") }

            assertEquals(AppVersion(1, 10, 0), checker().versionToOffer())
        }
    }

    @Nested
    inner class Later {
        @Test
        fun `Later offers nothing for seven days, not even a newer version, and does not ask`() = runTest {
            checker().versionToOffer()
            checker().snooze()
            source.answer = { release("v1.11.0", "TraceGlass.apk") }

            assertNull(checker().versionToOffer())
            clock += 7 * day - minute
            assertNull(checker().versionToOffer())
            assertEquals(1, source.askCount)
        }

        @Test
        fun `after seven days the offer comes back`() = runTest {
            checker().versionToOffer()
            checker().snooze()
            clock += 7 * day

            assertEquals(AppVersion(1, 10, 0), checker().versionToOffer())
        }

        @Test
        fun `a clock set back does not make Later last longer`() = runTest {
            checker().snooze()
            clock -= 365 * day

            assertEquals(AppVersion(1, 10, 0), checker().versionToOffer())
        }

        @Test
        fun `Later tapped while GitHub is being asked still holds`() = runTest {
            source.answersAfterMs = 5_000
            val offer = async { checker().versionToOffer() }
            runCurrent()
            delay(1_000)
            checker().snooze()

            assertNull(offer.await())
        }

        @Test
        fun `a storage that refuses writes does not stop the app`() = runTest {
            repository.refusesWrites = true
            checker().snooze()
        }
    }
}
