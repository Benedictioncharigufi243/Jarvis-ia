package com.example.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.JarvisMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "jarvis_preferences")

class JarvisPreferences(private val context: Context) {
    private val modeKey = stringPreferencesKey("jarvis_mode")
    private val autoSpeakKey = booleanPreferencesKey("jarvis_autospeak")

    val selectedMode: Flow<JarvisMode> = context.dataStore.data.map { prefs ->
        JarvisMode.fromWire(prefs[modeKey])
    }

    val autoSpeak: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[autoSpeakKey] ?: false
    }

    suspend fun setSelectedMode(mode: JarvisMode) {
        context.dataStore.edit { prefs ->
            prefs[modeKey] = mode.wireValue
        }
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[autoSpeakKey] = enabled
        }
    }
}
