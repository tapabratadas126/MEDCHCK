package com.mediwell.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.mediwellPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mediwell_preferences"
)

/**
 * Local persistence contract for per-user onboarding completion.
 */
interface OnboardingStore {
    suspend fun hasSeenOnboarding(userId: String): Boolean
    suspend fun markOnboardingSeen(userId: String)
}

/**
 * DataStore-backed implementation of [OnboardingStore] that survives Activity recreation
 * and process death.
 */
class DataStoreOnboardingStore(context: Context) : OnboardingStore {
    private val dataStore = context.applicationContext.mediwellPreferencesDataStore

    override suspend fun hasSeenOnboarding(userId: String): Boolean {
        if (userId.isBlank()) return false
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map { prefs -> userId in (prefs[ONBOARDED_USER_IDS] ?: emptySet()) }
            .first()
    }

    override suspend fun markOnboardingSeen(userId: String) {
        if (userId.isBlank()) return
        dataStore.edit { prefs ->
            val current = prefs[ONBOARDED_USER_IDS] ?: emptySet()
            prefs[ONBOARDED_USER_IDS] = current + userId
        }
    }

    private companion object {
        val ONBOARDED_USER_IDS = stringSetPreferencesKey("onboarded_user_ids")
    }
}
