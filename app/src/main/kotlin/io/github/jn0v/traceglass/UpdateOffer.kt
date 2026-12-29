package io.github.jn0v.traceglass

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jn0v.traceglass.core.session.SessionData
import io.github.jn0v.traceglass.core.session.SessionRepository
import io.github.jn0v.traceglass.feature.tracing.PermissionState
import io.github.jn0v.traceglass.feature.tracing.TracingUiState
import io.github.jn0v.traceglass.feature.tracing.TracingViewModel
import io.github.jn0v.traceglass.feature.update.UpdateBanner
import io.github.jn0v.traceglass.feature.update.UpdateViewModel
import io.github.jn0v.traceglass.feature.update.openApkDownload
import kotlinx.coroutines.flow.catch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

// Where the banner of a newer version shows. It must never get in the way of a drawing, so it
// has two places, and no other:
// - the tracing screen while it is empty: no picture, no session, none waiting to be resumed;
// - Settings, unless a session runs. Settings opens only from a tracing screen that holds a
//   picture. Someone who resumes the same picture at each start sees the offer there only, if
//   they open Settings. Someone who never presses "Stop" is not told before they do: a drawing
//   goes first.

/**
 * [saved] is null until the saved session is read: nothing shows before, so nothing flashes.
 * Without the camera permission the screen explains why it is needed: the banner would hide it.
 */
internal fun mayOfferOverTracing(tracing: TracingUiState, saved: SessionData?): Boolean =
    saved != null && !saved.hasSavedOverlay &&
        tracing.permissionState == PermissionState.GRANTED &&
        tracing.overlayImageUri == null && !tracing.isSessionActive

/** The saved session tells of one that runs: "Start" and "Stop" save it at once. */
internal fun mayOfferInSettings(saved: SessionData?): Boolean =
    saved != null && !saved.isSessionActive

/** Asks for a newer version each time the app comes to the screen; kept for the whole activity. */
@Composable
internal fun rememberUpdateOffer(): UpdateViewModel {
    val offer: UpdateViewModel = koinViewModel()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { offer.onAppShown() }
    return offer
}

@Composable
internal fun UpdateOfferOverTracing(
    offer: UpdateViewModel,
    tracing: TracingViewModel,
    content: @Composable () -> Unit
) {
    val tracingState = tracing.uiState.collectAsStateWithLifecycle()
    val saved = savedSession()
    // Derived, so that a gesture that moves the picture does not recompose this.
    val mayOffer by remember(saved) { derivedStateOf { mayOfferOverTracing(tracingState.value, saved) } }
    Box(modifier = Modifier.fillMaxSize()) {
        content()
        if (mayOffer) {
            // Below the marker indicator, away from the "+" button at the bottom.
            Offer(
                offer = offer,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(start = 16.dp, top = 64.dp, end = 16.dp)
            )
        }
    }
}

@Composable
internal fun UpdateOfferUnderSettings(offer: UpdateViewModel, content: @Composable () -> Unit) {
    val offerState by offer.uiState.collectAsStateWithLifecycle()
    val shows = offerState.offeredVersion != null && mayOfferInSettings(savedSession())
    // The banner stands above it, so Settings need not; a bar at the side still counts for both.
    val bottomBar = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .then(if (shows) Modifier.consumeWindowInsets(bottomBar) else Modifier)
        ) {
            content()
        }
        if (shows) {
            Offer(
                offer = offer,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                    )
                    .padding(16.dp)
            )
        }
    }
}

/** Null until it is read, and for good when it cannot be: nothing is offered then. */
@Composable
private fun savedSession(): SessionData? {
    val sessionRepository: SessionRepository = koinInject()
    val readable = remember(sessionRepository) {
        sessionRepository.sessionData.catch { Log.w("UpdateOffer", "Saved session unreadable", it) }
    }
    val saved by readable.collectAsStateWithLifecycle(initialValue = null)
    return saved
}

@Composable
private fun Offer(offer: UpdateViewModel, modifier: Modifier) {
    val state by offer.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    state.offeredVersion?.let { version ->
        UpdateBanner(
            version = version,
            onDownload = { openApkDownload(context) },
            onLater = offer::onLater,
            modifier = modifier
        )
    }
}
