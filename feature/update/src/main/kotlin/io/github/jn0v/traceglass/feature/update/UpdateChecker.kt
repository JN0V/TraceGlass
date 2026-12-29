package io.github.jn0v.traceglass.feature.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/**
 * Says which newer version to offer, asking GitHub at most once a day.
 *
 * Any answer counts for the day, even one the app cannot use (a refusal, no release yet); only an
 * ask that got none, with no network or not in time, is made again the next time. A time kept in
 * the future, as after the phone's clock was set back, is ignored, so that it can hold back
 * neither the asks nor the offers.
 *
 * @param installed the version of this build, null when it was not released: it then never asks.
 */
class UpdateChecker(
    private val installed: AppVersion?,
    private val source: LatestReleaseSource,
    private val repository: UpdateRepository,
    private val now: () -> Long = System::currentTimeMillis
) {

    /** The version to offer, or null. Never fails: without an answer the app goes on as before. */
    suspend fun versionToOffer(): AppVersion? {
        if (installed == null) return null
        return orNull {
            val at = now()
            val known = repository.updateData.first()
            if (known.snoozedAt.isWithin(SNOOZE_MS, at)) return@orNull null

            val latest = if (known.lastCheckAt.isWithin(CHECK_INTERVAL_MS, at)) {
                AppVersion.parse(known.latestVersion)
            } else {
                ask(at)
            }

            // "Later" may have been tapped while GitHub was being asked: it still holds.
            if (repository.updateData.first().snoozedAt.isWithin(SNOOZE_MS, now())) return@orNull null
            latest?.takeIf { it > installed }
        }
    }

    /** "Later": nothing is offered for seven days. */
    suspend fun snooze() {
        orNull { repository.saveSnooze(now()) }
    }

    /** The latest release's version, null when there is none to offer or when nobody answered. */
    private suspend fun ask(at: Long): AppVersion? {
        val answer = withTimeoutOrNull(ASK_TIMEOUT_MS) { source.fetch() } ?: return null
        val offered = LatestRelease.read(answer)?.takeIf { it.hasApk }?.version
        orNull { repository.saveCheck(at, offered?.toString()) }
        return offered
    }

    private fun Long?.isWithin(durationMs: Long, at: Long): Boolean =
        this != null && at - this in 0 until durationMs

    private suspend fun <T> orNull(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        val CHECK_INTERVAL_MS = TimeUnit.DAYS.toMillis(1)
        val SNOOZE_MS = TimeUnit.DAYS.toMillis(7)
        const val ASK_TIMEOUT_MS = 30_000L
    }
}
