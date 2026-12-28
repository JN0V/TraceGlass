package io.github.jn0v.traceglass.feature.update

import kotlinx.coroutines.delay

class FakeLatestReleaseSource(var answer: () -> String) : LatestReleaseSource {

    var askCount: Int = 0
        private set

    /** How long GitHub takes to answer, on the test's clock. */
    var answersAfterMs: Long = 0

    override suspend fun fetch(): String {
        askCount++
        delay(answersAfterMs)
        return answer()
    }

    companion object {
        /** The part of GitHub's answer that matters, among fields that do not. */
        fun release(tag: String, vararg files: String): String =
            """
            {
              "url": "https://api.github.com/repos/JN0V/TraceGlass/releases/1",
              "tag_name": "$tag",
              "draft": false,
              "assets": [${files.joinToString { """{"name": "$it", "size": 1}""" }}]
            }
            """.trimIndent()
    }
}
