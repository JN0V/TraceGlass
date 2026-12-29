package io.github.jn0v.traceglass

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Checks how a release is made: `app/build.gradle.kts` gives the APK its version and
 * leaves it unsigned, `.github/workflows/release.yml` signs and publishes it, and the
 * README links to it. The workflow cannot run in a unit test, so these tests read what
 * the files say.
 */
class ReleaseSigningTest {

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return requireNotNull(dir) { "repository root not found from user.dir" }
    }

    private fun read(path: String): String = File(repoRoot(), path).readText()

    private fun appBuildScript(): String = read("app/build.gradle.kts")

    private fun workflow(): String = read(".github/workflows/release.yml")

    /** The workflow's job that builds, then the one that signs and publishes. */
    private fun jobs(): Pair<String, String> {
        val parts = workflow().split(Regex("""(?m)^  (?:build|publish):$"""))
        assertEquals(3, parts.size, "release.yml must have a job build, then a job publish")
        return parts[1] to parts[2]
    }

    // Given two releases, one after the other,
    // When both APKs are built,
    // Then the second has a higher versionCode, and its versionName is the release's.
    @Test
    fun `versions go up`() {
        val script = appBuildScript()

        val code = Regex("""(?m)^\s*versionCode\s*=\s*(.+?)\s*$""").find(script)
        val name = Regex("""(?m)^\s*versionName\s*=\s*(.+?)\s*$""").find(script)
        assertEquals("releaseVersionCode", code?.groupValues?.get(1), "versionCode must follow the release")
        assertEquals("releaseVersionName", name?.groupValues?.get(1), "versionName must follow the release")

        assertTrue(
            script.contains("""System.getenv("TRACEGLASS_VERSION_NAME")"""),
            "the build must read the version it is given"
        )
        assertTrue(
            jobs().first.contains("TRACEGLASS_VERSION_NAME: \${{ steps.version.outputs.version }}"),
            "release.yml must give the build the version it computed"
        )
    }

    // Given the job that runs the project's code and its packages,
    // When it builds the release APK,
    // Then it can read no key, and the APK is not signed, not even with the debug key.
    @Test
    fun `the build holds no key`() {
        assertTrue(!Regex("(?i)signingConfigs|keystore").containsMatchIn(appBuildScript()), "Gradle must sign no release")

        val (build, _) = jobs()
        assertTrue(!build.contains("secrets."), "the job build must read no secret")
        assertTrue(!build.contains("environment:"), "the job build must not enter the environment release")
    }

    // Given a phone, arm64-v8a or armeabi-v7a,
    // When the release APK is built,
    // Then it holds the libraries of both, no other, and the workflow checks it.
    @Test
    fun `the release is for phones only`() {
        val release = appBuildScript().substringAfter("        release {").substringBefore("\n        }\n")
        assertTrue(
            release.contains("""abiFilters += listOf("arm64-v8a", "armeabi-v7a")"""),
            "the release build must hold arm64-v8a and armeabi-v7a alone"
        )
        assertTrue(
            jobs().first.contains("[ \"\$abis\" = \"arm64-v8a armeabi-v7a\" ]"),
            "release.yml must check which phones the APK is for"
        )
    }

    // Given the job that holds the key,
    // When it publishes the APK,
    // Then it runs nothing of the project, and stops on a missing secret or another key.
    @Test
    fun `the key signs apart from the project's code`() {
        val (_, publish) = jobs()
        assertTrue(publish.contains("    environment: release\n"), "the key belongs to the environment release")
        assertTrue(!publish.contains("actions/checkout"), "the job publish must not check the project out")
        assertTrue(!publish.contains("gradlew"), "the job publish must not run the project's build")
        listOf(
            "TRACEGLASS_KEYSTORE_B64: \${{ secrets.TRACEGLASS_KEYSTORE_B64 }}",
            "TRACEGLASS_KEYSTORE_PASSWORD: \${{ secrets.TRACEGLASS_KEYSTORE_PASSWORD }}",
            "TRACEGLASS_KEY_ALIAS: \${{ secrets.TRACEGLASS_KEY_ALIAS }}",
            "TRACEGLASS_KEY_PASSWORD: \${{ secrets.TRACEGLASS_KEY_PASSWORD }}",
            "ANDROID_CERT_SHA256: \${{ vars.ANDROID_CERT_SHA256 }}"
        ).forEach { assertTrue(publish.contains(it), "the job publish must read $it") }
        assertTrue(
            publish.contains(
                "for name in TRACEGLASS_KEYSTORE_B64 TRACEGLASS_KEYSTORE_PASSWORD " +
                    "TRACEGLASS_KEY_ALIAS TRACEGLASS_KEY_PASSWORD;"
            ),
            "a missing secret must stop the release"
        )
        assertTrue(
            publish.contains("[ -n \"\$ANDROID_CERT_SHA256\" ] ||"),
            "a certificate nobody has checked yet must stop the release"
        )
        assertTrue(
            publish.contains("[ \"\$cert\" = \"\$ANDROID_CERT_SHA256\" ] ||"),
            "another certificate must stop the release"
        )
    }

    // Given a branch nobody has reviewed, whose jobs can write the repository's caches,
    // When a release is built,
    // Then nothing of those caches is in it, and no action can change under its name.
    @Test
    fun `no shared cache, and every action pinned`() {
        val workflow = workflow()
        assertTrue(!Regex("""actions/cache|(?m)^\s*cache:""").containsMatchIn(workflow), "release.yml must use no cache")

        val actions = Regex("""uses:\s*(\S+)""").findAll(workflow).map { it.groupValues[1] }.toList()
        assertTrue(actions.isNotEmpty(), "release.yml uses no action")
        val loose = actions.filterNot { Regex(""".+@[0-9a-f]{40}""").matches(it) }
        assertEquals(emptyList<String>(), loose, "pin each action to a full commit SHA")
    }

    // Given a person who follows the README to install the app,
    // When they open its link,
    // Then it is the file the workflow publishes.
    @Test
    fun `the README links to the published APK`() {
        assertTrue(
            jobs().second.contains("gh release create \"v\$VERSION\" TraceGlass.apk "),
            "release.yml must publish TraceGlass.apk"
        )
        assertTrue(
            read("README.md").contains("https://github.com/JN0V/TraceGlass/releases/latest/download/TraceGlass.apk"),
            "the README must link to the published APK"
        )
    }
}
