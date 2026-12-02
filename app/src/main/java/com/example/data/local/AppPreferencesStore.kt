package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "man_diag_prefs")

data class UserPreferences(
    val isDarkTheme: Boolean = true,
    val isArabicRtl: Boolean = true,
    val selectedTruckRecordId: String? = null,
    val fontScaleMultiplier: Float = 1.0f,
    val technicianName: String = ""
)

class AppPreferencesStore(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val ARABIC_RTL = booleanPreferencesKey("arabic_rtl")
        val SELECTED_TRUCK_ID = stringPreferencesKey("selected_truck_id")
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val TECHNICIAN_NAME = stringPreferencesKey("technician_name")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            isDarkTheme = prefs[Keys.DARK_THEME] ?: true,
            isArabicRtl = prefs[Keys.ARABIC_RTL] ?: true,
            selectedTruckRecordId = prefs[Keys.SELECTED_TRUCK_ID],
            fontScaleMultiplier = prefs[Keys.FONT_SCALE] ?: 1.0f,
            technicianName = prefs[Keys.TECHNICIAN_NAME] ?: ""
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setArabicRtl(arabicRtl: Boolean) {
        context.dataStore.edit { it[Keys.ARABIC_RTL] = arabicRtl }
    }

    suspend fun setSelectedTruckId(truckId: String?) {
        context.dataStore.edit {
            if (truckId == null) it.remove(Keys.SELECTED_TRUCK_ID)
            else it[Keys.SELECTED_TRUCK_ID] = truckId
        }
    }

    suspend fun setFontScale(scale: Float) {
        context.dataStore.edit { it[Keys.FONT_SCALE] = scale.coerceIn(0.85f, 1.35f) }
    }

    suspend fun setTechnicianName(name: String) {
        context.dataStore.edit { it[Keys.TECHNICIAN_NAME] = name }
    }
}
