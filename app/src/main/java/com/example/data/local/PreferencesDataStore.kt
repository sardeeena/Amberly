package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.AppCurrency
import com.example.data.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.amberlyPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "amberly_settings",
)

interface SettingsStore {
    val settingsFlow: Flow<AppSettings>
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings)
}

class DataStoreSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) : SettingsStore {

    constructor(context: Context) : this(context.applicationContext.amberlyPreferencesDataStore)

    private object Keys {
        val CURRENCY = stringPreferencesKey("currency_code")
        val LANGUAGE = stringPreferencesKey("language")
        val NOTIFY_SURVEYS = booleanPreferencesKey("notify_new_surveys")
        val NOTIFY_PAYOUTS = booleanPreferencesKey("notify_payouts")
        val NOTIFY_WEEKLY = booleanPreferencesKey("notify_weekly_digest")
        val NOTIFY_OFFERS = booleanPreferencesKey("notify_special_offers")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val PERSONALIZED_MATCHES = booleanPreferencesKey("personalized_matches")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
    }

    override val settingsFlow: Flow<AppSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val currencyCode = prefs[Keys.CURRENCY]
            val currency = AppCurrency.entries.firstOrNull { it.code == currencyCode } ?: AppCurrency.USD
            AppSettings(
                currency = currency,
                language = prefs[Keys.LANGUAGE] ?: "English",
                notifyNewSurveys = prefs[Keys.NOTIFY_SURVEYS] ?: true,
                notifyPayouts = prefs[Keys.NOTIFY_PAYOUTS] ?: true,
                notifyWeeklyDigest = prefs[Keys.NOTIFY_WEEKLY] ?: false,
                notifySpecialOffers = prefs[Keys.NOTIFY_OFFERS] ?: true,
                biometricLock = prefs[Keys.BIOMETRIC_LOCK] ?: true,
                personalizedMatches = prefs[Keys.PERSONALIZED_MATCHES] ?: true,
                darkMode = prefs[Keys.DARK_MODE] ?: false,
            )
        }

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val currentCurrency = AppCurrency.entries.firstOrNull { it.code == prefs[Keys.CURRENCY] } ?: AppCurrency.USD
            val current = AppSettings(
                currency = currentCurrency,
                language = prefs[Keys.LANGUAGE] ?: "English",
                notifyNewSurveys = prefs[Keys.NOTIFY_SURVEYS] ?: true,
                notifyPayouts = prefs[Keys.NOTIFY_PAYOUTS] ?: true,
                notifyWeeklyDigest = prefs[Keys.NOTIFY_WEEKLY] ?: false,
                notifySpecialOffers = prefs[Keys.NOTIFY_OFFERS] ?: true,
                biometricLock = prefs[Keys.BIOMETRIC_LOCK] ?: true,
                personalizedMatches = prefs[Keys.PERSONALIZED_MATCHES] ?: true,
                darkMode = prefs[Keys.DARK_MODE] ?: false,
            )
            val updated = transform(current)
            prefs[Keys.CURRENCY] = updated.currency.code
            prefs[Keys.LANGUAGE] = updated.language
            prefs[Keys.NOTIFY_SURVEYS] = updated.notifyNewSurveys
            prefs[Keys.NOTIFY_PAYOUTS] = updated.notifyPayouts
            prefs[Keys.NOTIFY_WEEKLY] = updated.notifyWeeklyDigest
            prefs[Keys.NOTIFY_OFFERS] = updated.notifySpecialOffers
            prefs[Keys.BIOMETRIC_LOCK] = updated.biometricLock
            prefs[Keys.PERSONALIZED_MATCHES] = updated.personalizedMatches
            prefs[Keys.DARK_MODE] = updated.darkMode
        }
    }
}
