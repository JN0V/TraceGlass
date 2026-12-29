package io.github.jn0v.traceglass.feature.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

class DataStoreUpdateRepositoryTest {

    @TempDir
    lateinit var folder: File

    private fun TestScope.repository() = DataStoreUpdateRepository(
        PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder, "update.preferences_pb") }
    )

    @Test
    fun `nothing is remembered at first`() = runTest {
        assertEquals(UpdateData(), repository().updateData.first())
    }

    @Test
    fun `a check and a Later are kept side by side`() = runTest {
        val repository = repository()
        repository.saveCheck(at = 1_000, latestVersion = "1.10.0")
        repository.saveSnooze(at = 2_000)

        assertEquals(UpdateData(1_000, "1.10.0", 2_000), repository.updateData.first())
    }

    @Test
    fun `a check that found no APK forgets the version kept before`() = runTest {
        val repository = repository()
        repository.saveCheck(at = 1_000, latestVersion = "1.10.0")
        repository.saveCheck(at = 3_000, latestVersion = null)

        assertEquals(UpdateData(lastCheckAt = 3_000), repository.updateData.first())
    }

    @Test
    fun `an unreadable store reads as nothing remembered`() = runTest {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("corrupt file") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("corrupt file")
        }

        assertEquals(UpdateData(), DataStoreUpdateRepository(broken).updateData.first())
    }
}
