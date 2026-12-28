package io.github.jn0v.traceglass

import android.net.Uri
import io.github.jn0v.traceglass.core.session.SessionData
import io.github.jn0v.traceglass.feature.tracing.PermissionState
import io.github.jn0v.traceglass.feature.tracing.TracingUiState
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/** The banner of a newer version never gets in the way of a drawing: where it may show. */
class UpdateOfferPlaceTest {

    private val picture: Uri = mockk(name = "picture")
    private val emptyScreen = TracingUiState(permissionState = PermissionState.GRANTED)
    private val nothingSaved = SessionData()
    private val pictureSaved = SessionData(imageUri = "file:///picture.jpg")

    @Nested
    inner class OverTheTracingScreen {
        @Test
        fun `shows on the empty screen, before any drawing`() {
            assertTrue(mayOfferOverTracing(emptyScreen, nothingSaved))
        }

        @Test
        fun `never shows over a picture, whether a session runs or not`() {
            assertFalse(mayOfferOverTracing(emptyScreen.copy(overlayImageUri = picture), nothingSaved))
            assertFalse(
                mayOfferOverTracing(emptyScreen.copy(overlayImageUri = picture, isSessionActive = true), nothingSaved)
            )
        }

        @Test
        fun `never shows during a session`() {
            assertFalse(mayOfferOverTracing(emptyScreen.copy(isSessionActive = true), nothingSaved))
        }

        @Test
        fun `waits while a saved picture is about to come back or its resuming is asked`() {
            assertFalse(mayOfferOverTracing(emptyScreen, pictureSaved))
            assertFalse(mayOfferOverTracing(emptyScreen.copy(showResumeSessionDialog = true), pictureSaved))
        }

        @Test
        fun `never covers the request for the camera`() {
            listOf(PermissionState.NOT_REQUESTED, PermissionState.DENIED).forEach {
                assertFalse(mayOfferOverTracing(TracingUiState(permissionState = it), nothingSaved), "$it")
            }
        }

        @Test
        fun `waits until the saved session is read`() {
            assertFalse(mayOfferOverTracing(emptyScreen, saved = null))
        }
    }

    @Nested
    inner class InSettings {
        @Test
        fun `shows with a picture chosen and no session running`() {
            assertTrue(mayOfferInSettings(pictureSaved))
        }

        @Test
        fun `never shows while a session runs`() {
            assertFalse(mayOfferInSettings(pictureSaved.copy(isSessionActive = true)))
        }

        @Test
        fun `waits until the saved session is read`() {
            assertFalse(mayOfferInSettings(saved = null))
        }
    }
}
