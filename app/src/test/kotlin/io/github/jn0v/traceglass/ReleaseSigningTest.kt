package io.github.jn0v.traceglass

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Checks the release pipeline's build side: the release signing and versioning in
 * `app/build.gradle.kts`. The workflow cannot run in a unit test, and it is CI
 * configuration outside what the change may write, so these tests read what the
 * build script says.
 */
class ReleaseSigningTest {

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return requireNotNull(dir) { "repository root not found from user.dir" }
    }

    private fun appBuildScript(): String = File(repoRoot(), "app/build.gradle.kts").readText()

    // Drives the project's own build with Gradle TestKit, in the repository root, with every
    // TRACEGLASS_* variable of the machine removed and only `env` set on top of the rest of the
    // environment (PATH, JAVA_HOME, ANDROID_HOME ...).
    private fun runGradle(
        task: String,
        env: Map<String, String>,
        expectFailure: Boolean,
        extraArgs: List<String> = emptyList()
    ): BuildResult {
        val clean = System.getenv().filterKeys { !it.startsWith("TRACEGLASS_") } + env
        val runner = GradleRunner.create()
            .withProjectDir(repoRoot())
            .withArguments(listOf("--console=plain", "--offline") + extraArgs + task)
            .withEnvironment(clean)
        return if (expectFailure) runner.buildAndFail() else runner.build()
    }

    // Configures the build only (the `help` task, no app task runs, nothing written in
    // app/build) with an init script, kept in a temporary file, that prints the versionCode
    // the app's build script set on android.defaultConfig once the projects are evaluated.
    private fun configureWithVersion(versionName: String, expectFailure: Boolean): BuildResult {
        val init = File.createTempFile("print-version-code", ".gradle")
        try {
            init.writeText(
                """
                gradle.projectsEvaluated {
                    def app = rootProject.findProject(':app')
                    println "app versionCode = " + app.android.defaultConfig.versionCode
                }
                """.trimIndent()
            )
            return runGradle(
                "help",
                mapOf("TRACEGLASS_VERSION_NAME" to versionName),
                expectFailure,
                listOf("--init-script", init.absolutePath)
            )
        } finally {
            init.delete()
        }
    }

    // Given the tag 1.2.3,
    // When the build computes the version code,
    // Then it is 10203.
    // Given the tag 1.2.100,
    // Then the build fails with a message saying the version is not major.minor.patch.
    //
    // Clauses:
    // - the tag 1.2.3 reaches the build: TRACEGLASS_VERSION_NAME=1.2.3, the machine's own
    //   TRACEGLASS_* removed;
    // - the version code is exactly 10203: read from android.defaultConfig, the value the
    //   build puts in the APK and BuildConfig, compared with assertEquals;
    // - the tag 1.2.100 fails the build: buildAndFail, so a build that passes fails the test;
    // - its message says the version is not major.minor.patch: the output holds that phrase.
    // Cheapest wrong change: a fixed versionCode = 10203 would pass the first half, and
    // still fail the second, as no tag 1.2.100 would make the build fail.
    @Test
    fun `the version code comes from the tag`() {
        val ok = configureWithVersion("1.2.3", expectFailure = false)
        val versionCode = Regex("""app versionCode = (\S+)""").find(ok.output)?.groupValues?.get(1)
        assertEquals("10203", versionCode, "the version code of tag 1.2.3:\n${ok.output}")

        val bad = configureWithVersion("1.2.100", expectFailure = true)
        assertTrue(
            bad.output.contains("not major.minor.patch"),
            "the failure must say the version is not major.minor.patch:\n${bad.output}"
        )
    }

    // Given a release build with a version and no signing variables,
    // When it runs,
    // Then it fails before producing an APK, and the message names each missing variable.
    //
    // Clauses:
    // - a release build with a version: the task run is :app:assembleRelease itself, the one
    //   a release runs, with TRACEGLASS_VERSION_NAME=1.2.3;
    // - no signing variables: every TRACEGLASS_* of the machine removed, none set;
    // - the check runs before the APK is packaged: the dry run of :app:assembleRelease lists
    //   :app:verifyReleaseSigning, and lists it before :app:packageRelease, the task that
    //   writes the APK; a build whose release does not depend on the check fails this;
    // - it fails: buildAndFail on the real :app:assembleRelease;
    // - the message names each missing variable: the output holds each of the four names;
    // - before producing an APK: no .apk written under app/build/outputs/apk since the run
    //   started; a release that packages an unsigned APK first, then fails, fails this.
    // Cheapest wrong change: a check task that is never wired into the release would name
    // the variables when run alone, but the release runs without it: the dry-run order
    // fails, and the real release packages an APK or does not fail.
    @Test
    fun `a release without signing variables fails naming each one`() {
        val env = mapOf("TRACEGLASS_VERSION_NAME" to "1.2.3")

        val plan = runGradle(":app:assembleRelease", env, expectFailure = false, listOf("--dry-run"))
        val lines = plan.output.lines().map { it.trim() }
        val verifyAt = lines.indexOfFirst { it.startsWith(":app:verifyReleaseSigning ") }
        val packageAt = lines.indexOfFirst { it.startsWith(":app:packageRelease ") }
        assertTrue(
            verifyAt >= 0 && packageAt >= 0 && verifyAt < packageAt,
            "the release must run :app:verifyReleaseSigning before :app:packageRelease:\n${plan.output}"
        )

        val start = System.currentTimeMillis()
        val result = runGradle(":app:assembleRelease", env, expectFailure = true)
        listOf(
            "TRACEGLASS_KEYSTORE_FILE",
            "TRACEGLASS_KEYSTORE_PASSWORD",
            "TRACEGLASS_KEY_ALIAS",
            "TRACEGLASS_KEY_PASSWORD"
        ).forEach { name ->
            assertTrue(result.output.contains(name), "the failure message must name $name:\n${result.output}")
        }
        val produced = File(repoRoot(), "app/build/outputs/apk")
            .walkTopDown()
            .filter { it.isFile && it.extension == "apk" && it.lastModified() >= start }
            .toList()
        assertTrue(produced.isEmpty(), "no APK may be produced, found $produced")
    }

    // Given a `v*` tag pushed,
    // When the release workflow runs,
    // Then a GitHub Release holds a release APK signed with the project key.
    //
    // The workflow file is CI configuration, outside what the change may write, so this
    // test checks the part the change owns: the release build is signed with the project
    // key, read from the environment the workflow provides.
    @Test
    fun `a tag makes a release`() {
        val script = appBuildScript()
        assertTrue(script.contains("signingConfigs"), "app/build.gradle.kts must define a signingConfig")
        assertTrue(
            Regex("""signingConfig\s*=\s*signingConfigs""").containsMatchIn(script),
            "the release build type must use the signing config"
        )
        listOf(
            "TRACEGLASS_KEYSTORE_PASSWORD",
            "TRACEGLASS_KEY_ALIAS",
            "TRACEGLASS_KEY_PASSWORD"
        ).forEach { name ->
            assertTrue(script.contains(name), "the signing config must read $name from the environment")
        }
        assertTrue(script.contains("System.getenv"), "the signing config must read env vars")
    }

    // Given two successive release tags,
    // When both APKs are built,
    // Then the second has a higher versionCode, and its versionName matches the tag.
    //
    // The workflow file is CI configuration, outside what the change may write, so this
    // test checks the part the change owns: the build script computes versionCode and
    // versionName from an outside source (the tag the workflow passes, a property or a
    // file) instead of fixing them, so two tags cannot build the same version.
    @Test
    fun `versions go up`() {
        val script = appBuildScript()

        val code = Regex("""(?m)^\s*versionCode\s*=\s*(.+?)\s*$""").find(script)
        val name = Regex("""(?m)^\s*versionName\s*=\s*(.+?)\s*$""").find(script)
        assertTrue(code != null, "app/build.gradle.kts must set versionCode")
        assertTrue(name != null, "app/build.gradle.kts must set versionName")

        assertTrue(
            !Regex("""\d+""").matches(code!!.groupValues[1]),
            "versionCode must come from the tag or a file, not a fixed number"
        )
        assertTrue(
            !Regex(""""[^"]*"""").matches(name!!.groupValues[1]),
            "versionName must come from the tag or a file, not a fixed string"
        )

        val outside = Regex("""System\.getenv|providers\.|findProperty|getProperty|gradleProperty|readText|File\(""")
        assertTrue(
            outside.containsMatchIn(code.groupValues[1]) || outside.containsMatchIn(script),
            "versionCode must be read from the environment, a property or a file"
        )
        assertTrue(
            outside.containsMatchIn(name.groupValues[1]) || outside.containsMatchIn(script),
            "versionName must be read from the environment, a property or a file"
        )
    }

    // Given the signing secrets are missing,
    // When the release workflow runs,
    // Then it fails with a clear message and publishes no unsigned APK.
    //
    // The workflow file is CI configuration, outside what the change may write, so this
    // test checks the part the change owns: building the release without the signing
    // secrets in the environment fails the build with a message saying a secret is
    // missing, scoped to release builds so debug builds and unit tests still run, and
    // the release never falls back to the debug key or to an unsigned APK.
    @Test
    fun `no secrets, no APK`() {
        val script = appBuildScript()

        assertTrue(script.contains("signingConfigs"), "app/build.gradle.kts must define a signingConfig")
        listOf(
            "TRACEGLASS_KEYSTORE_PASSWORD",
            "TRACEGLASS_KEY_ALIAS",
            "TRACEGLASS_KEY_PASSWORD"
        ).forEach { name ->
            assertTrue(script.contains(name), "the build must check $name")
        }

        assertTrue(
            Regex("""throw\s+\w*Exception|GradleException\(|\berror\(|\brequire\(|\bcheck\(""")
                .containsMatchIn(script),
            "the build must fail when a signing secret is missing"
        )
        assertTrue(
            script.lowercase().contains("missing"),
            "the failure message must say a signing secret is missing"
        )
        assertTrue(
            Regex("""taskGraph|taskNames|doFirst|tasks\.(register|named|matching|configureEach|withType)|gradle\.""")
                .containsMatchIn(script),
            "the failure must be scoped to release builds, not every build"
        )

        assertTrue(!script.contains("app-release-unsigned"), "the build must never publish an unsigned APK")
        assertTrue(
            !script.contains("""signingConfigs.getByName("debug")"""),
            "the release build must not fall back to the debug key"
        )
    }
}
