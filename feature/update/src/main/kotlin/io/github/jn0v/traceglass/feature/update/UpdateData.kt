package io.github.jn0v.traceglass.feature.update

/** What the app remembers of its asks. Times are in milliseconds since 1970. */
data class UpdateData(
    /** When GitHub last answered, whatever it said. */
    val lastCheckAt: Long? = null,
    /** The version that answer offered, null when it held none the app can use. */
    val latestVersion: String? = null,
    /** When "Later" was last tapped. */
    val snoozedAt: Long? = null
)
