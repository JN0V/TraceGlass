package io.github.jn0v.traceglass

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Checks that the README and the reference docs give the same lowest Android version
 * as the build. The build script at the repository root is the source of truth:
 * these tests read its `minSdk` and expect the pages to say that value. If the build
 * changes and the pages do not, a test here fails.
 */
class MinSdkDocsTest {

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return requireNotNull(dir) { "repository root not found from user.dir" }
    }

    private fun read(path: String): String = File(repoRoot(), path).readText()

    /** The lowest API level the build sets, the same for the app and the libraries. */
    private fun buildMinSdk(): Int {
        val values = Regex("""minSdk\s*=\s*(\d+)""")
            .findAll(read("build.gradle.kts"))
            .map { it.groupValues[1].toInt() }
            .toSet()
        assertEquals(1, values.size, "build.gradle.kts must set one minSdk, found $values")
        return values.single()
    }

    private val androidVersion = mapOf(
        26 to "8.0", 27 to "8.1", 28 to "9", 29 to "10", 30 to "11",
        31 to "12", 32 to "12L", 33 to "13", 34 to "14", 35 to "15", 36 to "16"
    )

    private fun versionOf(api: Int): String =
        requireNotNull(androidVersion[api]) { "no Android version known for API $api" }

    /** A markdown line without emphasis, table bars or colons, spaces collapsed. */
    private fun plain(line: String): String =
        line.replace(Regex("""[*|:`]"""), " ").replace(Regex("""^\s*-\s"""), " ")
            .replace(Regex("""\s+"""), " ").trim()

    // Scenario "README" (and "Stays true" for the README):
    // Given a build whose lowest Android version is API 31 (build.gradle.kts, minSdk),
    // When I read the README,
    // Then its badge says "API 31+", and "Tech Stack" says "Min SDK: 31 (Android 12)".
    // If the build's minSdk later changes alone, this fails saying the README no
    // longer matches the build.
    //
    // Clauses and their checks:
    // - the build's lowest version: read from build.gradle.kts, not written here,
    //   so a later build-only change turns this red;
    // - the badge (the shields.io "API" badge on the README) says API <minSdk>+:
    //   its image path is badge/API-<minSdk>%2B-;
    // - the "Tech Stack" section, not elsewhere, holds "Min SDK: <minSdk> (Android <v>)";
    // - the failure message says the README no longer matches the build.
    // Cheapest wrong change: editing only one of the two places; each is asserted.
    @Test
    fun `README badge and Tech Stack give the build's min SDK`() {
        val api = buildMinSdk()
        val version = versionOf(api)
        val readme = read("README.md")

        val badge = readme.lines().firstOrNull { it.contains("img.shields.io/badge/API-") }
        assertTrue(badge != null, "README no longer matches the build: no API badge found")
        assertTrue(
            badge!!.contains("img.shields.io/badge/API-$api%2B-"),
            "README no longer matches the build: its badge must say API $api+ " +
                "(build.gradle.kts minSdk = $api), but reads: $badge"
        )

        val techStack = readme.substringAfter("## Tech Stack", "")
            .let { section -> Regex("""(?m)^## """).find(section)?.let { section.substring(0, it.range.first) } ?: section }
        assertTrue(techStack.isNotBlank(), "README no longer matches the build: no Tech Stack section")
        val minSdkLines = techStack.lines().filter { it.contains("Min SDK") }.map(::plain)
        assertEquals(
            listOf("Min SDK $api (Android $version)"),
            minSdkLines,
            "README no longer matches the build: Tech Stack must say " +
                "\"Min SDK: $api (Android $version)\" (build.gradle.kts minSdk = $api)"
        )
    }

    // Scenario "Docs":
    // Given the same build (build.gradle.kts, minSdk = 31),
    // When I read the docs index and the project overview,
    // Then both say Min SDK 31 (Android 12).
    //
    // Clauses and their checks:
    // - both pages, each checked on its own: docs/index.md and docs/project-overview.md;
    // - each "Min SDK" line there (markdown list or table row) reads
    //   Min SDK <minSdk> (Android <v>), the value taken from the build;
    // - a page with no Min SDK line fails, so removing the line does not pass.
    // Cheapest wrong change: fixing only one page; both are asserted.
    @Test
    fun `docs index and project overview give the build's min SDK`() {
        val api = buildMinSdk()
        val version = versionOf(api)
        listOf("docs/index.md", "docs/project-overview.md").forEach { page ->
            val lines = read(page).lines().filter { it.contains("Min SDK") }.map(::plain)
            assertTrue(lines.isNotEmpty(), "$page no longer matches the build: it gives no Min SDK")
            lines.forEach { line ->
                assertEquals(
                    "Min SDK $api (Android $version)",
                    line,
                    "$page no longer matches the build: it must say Min SDK $api (Android $version) " +
                        "(build.gradle.kts minSdk = $api)"
                )
            }
        }
    }
}
