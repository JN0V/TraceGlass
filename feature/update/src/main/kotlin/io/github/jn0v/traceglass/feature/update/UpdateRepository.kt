package io.github.jn0v.traceglass.feature.update

import kotlinx.coroutines.flow.Flow

interface UpdateRepository {
    val updateData: Flow<UpdateData>
    suspend fun saveCheck(at: Long, latestVersion: String?)
    suspend fun saveSnooze(at: Long)
}
