package com.example.llama

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

object Prefs {
    val PORT = intPreferencesKey("port")
    val AUTO_START = booleanPreferencesKey("auto_start")
    val LAST_MODEL_PATH = stringPreferencesKey("last_model_path")
    val DARK_THEME = booleanPreferencesKey("dark_theme")
    val TEMPERATURE = stringPreferencesKey("temperature")
    val MAX_TOKENS = intPreferencesKey("max_tokens")
    val CONTEXT_SIZE = intPreferencesKey("context_size")
    val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
    val ACTIVE_SESSION_ID = stringPreferencesKey("active_session_id")

    fun port(context: Context): Flow<Int> =
        context.settingsDataStore.data.map { it[PORT] ?: 2345 }

    fun autoStart(context: Context): Flow<Boolean> =
        context.settingsDataStore.data.map { it[AUTO_START] ?: true }

    fun lastModelPath(context: Context): Flow<String?> =
        context.settingsDataStore.data.map { it[LAST_MODEL_PATH] }

    fun darkTheme(context: Context): Flow<Boolean> =
        context.settingsDataStore.data.map { it[DARK_THEME] ?: true }

    suspend fun setPort(context: Context, port: Int) {
        context.settingsDataStore.edit { it[PORT] = port }
    }

    suspend fun setAutoStart(context: Context, value: Boolean) {
        context.settingsDataStore.edit { it[AUTO_START] = value }
    }

    suspend fun setLastModelPath(context: Context, path: String?) {
        context.settingsDataStore.edit {
            if (path == null) it.remove(LAST_MODEL_PATH) else it[LAST_MODEL_PATH] = path
        }
    }

    suspend fun setDarkTheme(context: Context, value: Boolean) {
        context.settingsDataStore.edit { it[DARK_THEME] = value }
    }

    fun temperature(context: Context): Flow<Float> =
        context.settingsDataStore.data.map { it[TEMPERATURE]?.toFloatOrNull() ?: 0.3f }

    fun maxTokens(context: Context): Flow<Int> =
        context.settingsDataStore.data.map { it[MAX_TOKENS] ?: 512 }

    fun contextSize(context: Context): Flow<Int> =
        context.settingsDataStore.data.map { it[CONTEXT_SIZE] ?: 8192 }

    fun systemPrompt(context: Context): Flow<String> =
        context.settingsDataStore.data.map { it[SYSTEM_PROMPT] ?: "You are a helpful assistant." }

    fun activeSessionId(context: Context): Flow<String?> =
        context.settingsDataStore.data.map { it[ACTIVE_SESSION_ID] }

    suspend fun setTemperature(context: Context, v: Float) {
        context.settingsDataStore.edit { it[TEMPERATURE] = v.toString() }
    }

    suspend fun setMaxTokens(context: Context, v: Int) {
        context.settingsDataStore.edit { it[MAX_TOKENS] = v }
    }

    suspend fun setContextSize(context: Context, v: Int) {
        context.settingsDataStore.edit { it[CONTEXT_SIZE] = v }
    }

    suspend fun setSystemPrompt(context: Context, v: String) {
        context.settingsDataStore.edit { it[SYSTEM_PROMPT] = v }
    }

    suspend fun setActiveSessionId(context: Context, id: String?) {
        context.settingsDataStore.edit {
            if (id == null) it.remove(ACTIVE_SESSION_ID) else it[ACTIVE_SESSION_ID] = id
        }
    }
}
