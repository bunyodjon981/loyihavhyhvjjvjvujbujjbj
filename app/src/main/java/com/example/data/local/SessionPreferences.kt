package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "aloqa_session")

data class UserSession(
    val phoneNumber: String = "",
    val countryCode: String = "UZB",
    val displayName: String = ""
) {
    val isLoggedIn: Boolean get() = phoneNumber.isNotBlank()
}

class SessionPreferences(private val context: Context) {
    private val keyPhone = stringPreferencesKey("logged_in_phone")
    private val keyCountry = stringPreferencesKey("logged_in_country")
    private val keyName = stringPreferencesKey("logged_in_name")

    val sessionFlow: Flow<UserSession> = context.sessionDataStore.data.map { prefs ->
        UserSession(
            phoneNumber = prefs[keyPhone].orEmpty(),
            countryCode = prefs[keyCountry] ?: "UZB",
            displayName = prefs[keyName].orEmpty()
        )
    }

    suspend fun getSession(): UserSession = sessionFlow.first()

    suspend fun saveSession(phone: String, country: String, displayName: String) {
        context.sessionDataStore.edit { prefs ->
            prefs[keyPhone] = phone
            prefs[keyCountry] = country
            prefs[keyName] = displayName
        }
    }

    suspend fun clearSession() {
        context.sessionDataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
