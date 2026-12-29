package io.github.jn0v.traceglass.feature.update

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException

class FakeUpdateRepository(data: UpdateData = UpdateData()) : UpdateRepository {

    private val _updateData = MutableStateFlow(data)
    override val updateData: Flow<UpdateData> = _updateData

    val current: UpdateData get() = _updateData.value

    /** When true, every write fails, as with a full storage. */
    var refusesWrites = false

    /** How long "Later" takes to be written, on the test's clock. */
    var snoozeTakesMs: Long = 0

    override suspend fun saveCheck(at: Long, latestVersion: String?) {
        if (refusesWrites) throw IOException("storage full")
        _updateData.value = _updateData.value.copy(lastCheckAt = at, latestVersion = latestVersion)
    }

    override suspend fun saveSnooze(at: Long) {
        delay(snoozeTakesMs)
        if (refusesWrites) throw IOException("storage full")
        _updateData.value = _updateData.value.copy(snoozedAt = at)
    }
}
