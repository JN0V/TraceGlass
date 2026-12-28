package io.github.jn0v.traceglass.feature.update

/** What the app remembers of its asks. Times are in milliseconds since 1970. */
data class UpdateData(
    /** When GitHub last gave a readable answer. */
    val lastCheckAt: Long? = null,
    /** The version that answer offered, null when it held no `TraceGlass.apk`. */
    val latestVersion: String? = null,
    /** When "Later" was last tapped. */
    val snoozedAt: Long? = null
)
