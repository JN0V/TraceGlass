package io.github.jn0v.traceglass.feature.update

import java.io.IOException

/** Where the app asks for the latest release. */
interface LatestReleaseSource {
    /**
     * The answer as it came, a JSON text; empty when GitHub answered something else, as a refusal
     * or far too much. Throws [IOException] when there is no answer.
     */
    suspend fun fetch(): String
}
