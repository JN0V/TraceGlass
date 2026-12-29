package io.github.jn0v.traceglass.feature.onboarding

enum class WalkthroughStep {
    DETECTING_MARKERS,
    MARKERS_FOUND,
    PICK_IMAGE,
    SHOW_TOOLTIP,
    COMPLETED
}

data class WalkthroughUiState(
    val step: WalkthroughStep = WalkthroughStep.DETECTING_MARKERS,
    val elapsedSeconds: Int = 0,
    val markersDetected: Boolean = false,
    /** How many of the sheet's four markers the camera sees, shown while searching. */
    val markersInView: Int = 0,
    val showGuidance: Boolean = false,
    val imageUri: String? = null
) {
    /** "Skip" is offered only while searching for markers or waiting for a picture. */
    val canSkip: Boolean
        get() = step == WalkthroughStep.DETECTING_MARKERS || step == WalkthroughStep.PICK_IMAGE
}
