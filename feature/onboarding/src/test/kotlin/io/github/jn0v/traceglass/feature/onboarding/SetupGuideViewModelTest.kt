package io.github.jn0v.traceglass.feature.onboarding

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertNotNull
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SetupGuideViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var vm: SetupGuideViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        vm = SetupGuideViewModel()
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Nested
    inner class InitialState {
        @Test
        fun `default section is MARKER_GUIDE`() {
            assertEquals(SetupGuideSection.MARKER_GUIDE, vm.uiState.value.selectedSection)
        }

        @Test
        fun `initial state matches default constructor`() {
            assertEquals(SetupGuideUiState(), vm.uiState.value)
        }
    }

    @Nested
    inner class SectionNavigation {
        @Test
        fun `onSectionSelected changes to MACGYVER_GUIDE`() {
            vm.onSectionSelected(SetupGuideSection.MACGYVER_GUIDE)
            assertEquals(SetupGuideSection.MACGYVER_GUIDE, vm.uiState.value.selectedSection)
        }

        @Test
        fun `onSectionSelected changes back to MARKER_GUIDE`() {
            vm.onSectionSelected(SetupGuideSection.MACGYVER_GUIDE)
            vm.onSectionSelected(SetupGuideSection.MARKER_GUIDE)
            assertEquals(SetupGuideSection.MARKER_GUIDE, vm.uiState.value.selectedSection)
        }

        @Test
        fun `selecting same section is idempotent`() {
            val before = vm.uiState.value
            vm.onSectionSelected(SetupGuideSection.MARKER_GUIDE)
            assertEquals(before, vm.uiState.value)
        }

        @Test
        fun `all enum values are selectable`() {
            SetupGuideSection.entries.forEach { section ->
                vm.onSectionSelected(section)
                assertEquals(section, vm.uiState.value.selectedSection)
            }
        }
    }

    @Nested
    inner class UrlConstants {
        @Test
        fun `marker sheet URL is not blank`() {
            assertTrue(SetupGuideViewModel.MARKER_SHEET_URL.isNotBlank())
        }

        @Test
        fun `stand model URL is not blank`() {
            assertTrue(SetupGuideViewModel.STAND_MODEL_URL.isNotBlank())
        }

        @Test
        fun `marker sheet URL ends with pdf extension`() {
            assertTrue(SetupGuideViewModel.MARKER_SHEET_URL.endsWith(".pdf"))
        }

        @Test
        fun `stand model URL ends with stl extension`() {
            assertTrue(SetupGuideViewModel.STAND_MODEL_URL.endsWith(".stl"))
        }

        @Test
        fun `URLs use https`() {
            assertTrue(SetupGuideViewModel.MARKER_SHEET_URL.startsWith("https://"))
            assertTrue(SetupGuideViewModel.STAND_MODEL_URL.startsWith("https://"))
        }
    }

    @Nested
    inner class MarkerSheetLink {
        /*
         * Marker sheet, and Link stays true.
         * Given the setup guide, whose "Printable marker sheet (opens browser)"
         * button opens MARKER_SHEET_URL,
         * When the address is read,
         * Then it is a raw download of the project's own marker sheet,
         * docs/aruco-markers-a4.pdf of github.com/JN0V/TraceGlass on main,
         * and that file, in this repository's tree, exists and is a PDF.
         * Given the sheet later moved or renamed, When the tests run, Then this
         * test fails, and its message names the address.
         *
         * Clauses:
         * - the project's own repository, raw download on main: the address must
         *   match a raw GitHub form for JN0V/TraceGlass on main, else fails naming it;
         * - the project's own marker sheet: the path the address names must be
         *   docs/aruco-markers-a4.pdf, else fails naming it;
         * - a file the repository holds: the path it names must be a file under the
         *   repository root (found by settings.gradle.kts), else fails naming it;
         * - a PDF: that file must start with "%PDF-", else fails naming it;
         * - moved or renamed: the file check fails, its message holding the address.
         * Cheapest cheat: a raw URL to another PDF (a stub) is refused by the
         * path check; a releases/ URL (today's 404) is refused by the address form.
         */
        @Test
        fun `marker sheet URL opens the PDF the repository holds`() {
            val url = SetupGuideViewModel.MARKER_SHEET_URL
            val path = repoPathOf(url)
            assertNotNull(
                path,
                "MARKER_SHEET_URL <$url> is not a raw download of a file of github.com/JN0V/TraceGlass on main"
            )
            assertEquals(
                "docs/aruco-markers-a4.pdf", path,
                "MARKER_SHEET_URL <$url> does not name the project's marker sheet"
            )
            val file = File(repoRoot(), path!!)
            assertTrue(
                file.isFile,
                "MARKER_SHEET_URL <$url> names '$path', which the repository does not hold"
            )
            val head = String(file.readBytes().copyOfRange(0, minOf(5, file.length().toInt())), Charsets.ISO_8859_1)
            assertEquals(
                "%PDF-", head,
                "MARKER_SHEET_URL <$url> names '$path', which is not a PDF"
            )
        }

        private fun repoPathOf(url: String): String? {
            val forms = listOf(
                Regex(
                    "^https://github\\.com/jn0v/traceglass/raw/(?:refs/heads/)?(?:main|HEAD)/([^?#]+)$",
                    RegexOption.IGNORE_CASE
                ),
                Regex(
                    "^https://raw\\.githubusercontent\\.com/jn0v/traceglass/(?:refs/heads/)?(?:main|HEAD)/([^?#]+)$",
                    RegexOption.IGNORE_CASE
                ),
            )
            for (form in forms) {
                val match = form.find(url) ?: continue
                val p = match.groupValues[1]
                if (p.split('/').any { it == ".." || it.isEmpty() }) return null
                return p
            }
            return null
        }

        private fun repoRoot(): File {
            var dir: File? = File(System.getProperty("user.dir")).absoluteFile
            while (dir != null && !File(dir, "settings.gradle.kts").isFile) {
                dir = dir.parentFile
            }
            return dir ?: error("repository root (settings.gradle.kts) not found from ${System.getProperty("user.dir")}")
        }
    }
}
