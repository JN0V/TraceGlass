package io.github.jn0v.traceglass.feature.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

class DataStoreUpdateRepository(
    private val dataStore: DataStore<Preferences>
) : UpdateRepository {

    override val updateData: Flow<UpdateData> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            UpdateData(
                lastCheckAt = prefs[KEY_LAST_CHECK_AT],
                latestVersion = prefs[KEY_LATEST_VERSION],
                snoozedAt = prefs[KEY_SNOOZED_AT]
            )
        }

    override suspend fun saveCheck(at: Long, latestVersion: String?) {
        dataStore.edit {
            it[KEY_LAST_CHECK_AT] = at
            if (latestVersion == null) it.remove(KEY_LATEST_VERSION) else it[KEY_LATEST_VERSION] = latestVersion
        }
    }

    override suspend fun saveSnooze(at: Long) {
        dataStore.edit { it[KEY_SNOOZED_AT] = at }
    }

    companion object {
        private val KEY_LAST_CHECK_AT = longPreferencesKey("update_last_check_at")
        private val KEY_LATEST_VERSION = stringPreferencesKey("update_latest_version")
        private val KEY_SNOOZED_AT = longPreferencesKey("update_snoozed_at")
    }
}
