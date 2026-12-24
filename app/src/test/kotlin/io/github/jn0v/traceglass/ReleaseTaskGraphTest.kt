package io.github.jn0v.traceglass

import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * No secrets, no APK: `ReleaseSigningTest` runs `:app:verifyReleaseSigning` on its own, which
 * proves the check fails but not that a release build runs it. This test asks Gradle, with
 * `--dry-run` (nothing is built, nothing is written to `app/build`, a few seconds on the warm
 * TestKit daemon), for the tasks a tag build of the release runs, and checks the signing check
 * comes before the task that writes the APK or the bundle. Removing the wiring in
 * `app/build.gradle.kts` turns it red.
 */
class ReleaseTaskGraphTest {

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return requireNotNull(dir) { "repository root not found from user.dir" }
    }

    // Given a release build with a version and no signing variables,
    // When it runs,
    // Then the signing check runs before the task producing the APK (or the bundle).
    @Test
    fun `an APK release build runs the signing check before packaging`() =
        assertCheckRunsBefore("assembleRelease", "packageRelease")

    @Test
    fun `a bundle release build runs the signing check before packaging`() =
        assertCheckRunsBefore("bundleRelease", "packageReleaseBundle")

    private fun assertCheckRunsBefore(task: String, producer: String) {
        val env = System.getenv().filterKeys { !it.startsWith("TRACEGLASS_") } +
            mapOf("TRACEGLASS_VERSION_NAME" to "1.2.3")
        val output = GradleRunner.create()
            .withProjectDir(repoRoot())
            .withArguments("--console=plain", "--offline", "--dry-run", ":app:$task")
            .withEnvironment(env)
            .build()
            .output
        val planned = output.lines()
            .filter { it.endsWith(" SKIPPED") }
            .map { it.removeSuffix(" SKIPPED").trim() }

        val check = planned.indexOf(":app:verifyReleaseSigning")
        val produce = planned.indexOf(":app:$producer")
        assertTrue(produce >= 0, ":app:$task must plan :app:$producer:\n$output")
        assertTrue(check >= 0, ":app:$task must run :app:verifyReleaseSigning:\n$output")
        assertTrue(check < produce, ":app:verifyReleaseSigning must run before :app:$producer:\n$output")
    }
}
