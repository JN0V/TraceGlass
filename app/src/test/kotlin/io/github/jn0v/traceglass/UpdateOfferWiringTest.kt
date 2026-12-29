package io.github.jn0v.traceglass

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import io.github.jn0v.traceglass.core.camera.CameraManager
import io.github.jn0v.traceglass.core.camera.FlashlightController
import io.github.jn0v.traceglass.core.cv.MarkerDetector
import io.github.jn0v.traceglass.core.session.SessionData
import io.github.jn0v.traceglass.core.session.SessionRepository
import io.github.jn0v.traceglass.feature.onboarding.OnboardingRepository
import io.github.jn0v.traceglass.feature.update.AppVersion
import io.github.jn0v.traceglass.feature.update.LatestReleaseSource
import io.github.jn0v.traceglass.feature.update.UpdateChecker
import io.github.jn0v.traceglass.feature.update.UpdateData
import io.github.jn0v.traceglass.feature.update.UpdateRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException

/**
 * The offer of a newer version in the app as it starts: its own TraceGlassApp, MainActivity and
 * screens. Only what a JVM lacks is replaced (camera, markers), with what is stored and GitHub.
 * The rules themselves are tested apart, in UpdateOfferPlaceTest and in :feature:update.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpdateOfferWiringTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private val gitHub = object : LatestReleaseSource {
        var askCount = 0
        var hasNetwork = true

        override suspend fun fetch(): String {
            askCount++
            if (!hasNetwork) throw IOException("no network")
            return """{"tag_name": "v1.10.0", "assets": [{"name": "TraceGlass.apk"}]}"""
        }
    }

    private val updates = object : UpdateRepository {
        override val updateData = MutableStateFlow(UpdateData())
        override suspend fun saveCheck(at: Long, latestVersion: String?) {
            updateData.value = updateData.value.copy(lastCheckAt = at, latestVersion = latestVersion)
        }
        override suspend fun saveSnooze(at: Long) {
            updateData.value = updateData.value.copy(snoozedAt = at)
        }
    }

    private val sessions = object : SessionRepository {
        override val sessionData = MutableStateFlow(SessionData())
        override suspend fun save(data: SessionData) { sessionData.value = data }
        override suspend fun clear() { sessionData.value = SessionData() }
    }

    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val banner get() = composeTestRule.onNodeWithText("TraceGlass 1.10.0 is available")

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        loadKoinModules(module {
            single<LatestReleaseSource> { gitHub }
            single<UpdateRepository> { updates }
            single<SessionRepository> { sessions }
            single<OnboardingRepository> {
                mockk(relaxed = true) { every { isOnboardingCompleted } returns flowOf(true) }
            }
            single<CameraManager> {
                mockk(relaxed = true) { every { cameraError } returns MutableStateFlow(null) }
            }
            single<FlashlightController> {
                mockk(relaxed = true) { every { isTorchOn } returns MutableStateFlow(false) }
            }
            single<MarkerDetector> { mockk(relaxed = true) }
        })
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    /** As if this build were the released 1.9.0. */
    private fun installReleasedVersion() {
        loadKoinModules(module { single { UpdateChecker(AppVersion(1, 9, 0), get(), get()) } })
    }

    private fun tapText(text: String) = composeTestRule.onNodeWithText(text).performClick()

    private fun tapIcon(description: String) =
        composeTestRule.onNodeWithContentDescription(description).performClick()

    private fun openSettings() {
        tapIcon("Open menu")
        tapIcon("Settings")
        composeTestRule.onNodeWithText("Audio feedback").assertIsDisplayed()
    }

    @Test
    fun `the app asks when it starts and when it comes back, and offers on the empty screen`() {
        installReleasedVersion()
        gitHub.hasNetwork = false
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            composeTestRule.waitForIdle()
            assertEquals("asks at start", 1, gitHub.askCount)
            banner.assertDoesNotExist()

            gitHub.hasNetwork = true
            activity.moveToState(Lifecycle.State.CREATED)
            activity.moveToState(Lifecycle.State.RESUMED)
            composeTestRule.waitForIdle()
            assertEquals("asks on the return", 2, gitHub.askCount)
            banner.assertIsDisplayed()

            tapText("Download")
            assertEquals(
                "https://github.com/JN0V/TraceGlass/releases/latest/download/TraceGlass.apk",
                shadowOf(app).nextStartedActivity.dataString
            )
            tapText("Later")
            banner.assertDoesNotExist()
        }
    }

    @Test
    fun `with a picture the offer is in Settings only, and nowhere during a session`() {
        installReleasedVersion()
        sessions.sessionData.value = SessionData(imageUri = "file:///picture.png")
        ActivityScenario.launch(MainActivity::class.java).use {
            composeTestRule.onNodeWithText("Start").assertIsDisplayed()
            banner.assertDoesNotExist()
            openSettings()
            banner.assertIsDisplayed()

            tapIcon("Back")
            tapText("Start")
            banner.assertDoesNotExist()
            openSettings()
            banner.assertDoesNotExist()
        }
    }

    // CI runs this on the debug and the release build. The release workflow gives the release
    // build a version: that one asks, so that the published app does.
    @Test
    fun `this build asks only if it is a released one`() {
        val released = !BuildConfig.DEBUG && BuildConfig.VERSION_NAME != "0.1.0-dev"
        ActivityScenario.launch(MainActivity::class.java).use {
            composeTestRule.waitForIdle()

            assertEquals(if (released) 1 else 0, gitHub.askCount)
        }
    }
}
