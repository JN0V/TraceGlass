package io.github.jn0v.traceglass.feature.update

/** A released version, `1.2.3`: its numbers, compared one by one (1.10.0 is after 1.9.0). */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int =
        compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val PATTERN = Regex("""v?(\d+)\.(\d+)\.(\d+)""")

        /** Reads `1.2.3` or a release's tag, `v1.2.3`; null for anything else, as `0.1.0-dev`. */
        fun parse(text: String?): AppVersion? {
            val match = PATTERN.matchEntire(text?.trim().orEmpty()) ?: return null
            val numbers = match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
            return AppVersion(numbers[0], numbers[1], numbers[2])
        }

        /**
         * The version of a build that was released, null for any other build: a debug build,
         * or one made without a version (`0.1.0-dev`). A build with none never asks.
         */
        fun ofBuild(versionName: String, isDebug: Boolean): AppVersion? =
            if (isDebug) null else parse(versionName)
    }
}
