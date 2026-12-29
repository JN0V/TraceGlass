package io.github.jn0v.traceglass.feature.update

import org.json.JSONException
import org.json.JSONObject

/** The part of GitHub's answer the app uses. */
data class LatestRelease(val version: AppVersion, val hasApk: Boolean) {

    companion object {
        const val APK_NAME = "TraceGlass.apk"

        /** Reads GitHub's answer; null when it is not a release with a `vX.Y.Z` tag. */
        fun read(json: String): LatestRelease? = try {
            val release = JSONObject(json)
            AppVersion.parse(release.optString("tag_name"))?.let { version ->
                val assets = release.optJSONArray("assets")
                val names = (0 until (assets?.length() ?: 0)).map { assets?.optJSONObject(it)?.optString("name") }
                LatestRelease(version, hasApk = APK_NAME in names)
            }
        } catch (_: JSONException) {
            null
        } catch (_: StackOverflowError) {
            // Android's reader calls itself for each level: an answer nested too deep ends here.
            null
        }
    }
}
