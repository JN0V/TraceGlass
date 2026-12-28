package io.github.jn0v.traceglass.feature.update

data class UpdateUiState(
    /** The newer version to offer, `1.2.3`; null when there is nothing to say. */
    val offeredVersion: String? = null
)
