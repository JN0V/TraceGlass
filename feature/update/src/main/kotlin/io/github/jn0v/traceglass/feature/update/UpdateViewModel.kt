package io.github.jn0v.traceglass.feature.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class UpdateViewModel(
    private val checker: UpdateChecker
) : ViewModel() {

    private val _uiState = MutableStateFlow(UpdateUiState())
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    /** The check that runs, or the "Later" being written: one at a time. */
    private var job: Job? = null

    /** The app starts, or comes back to the screen. */
    fun onAppShown() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            // Nothing found, as with no network, keeps what shows: only "Later" hides it.
            checker.versionToOffer()?.let { version ->
                _uiState.update { it.copy(offeredVersion = version.toString()) }
            }
        }
    }

    fun onLater() {
        job?.cancel()
        _uiState.update { it.copy(offeredVersion = null) }
        job = viewModelScope.launch { checker.snooze() }
    }
}
