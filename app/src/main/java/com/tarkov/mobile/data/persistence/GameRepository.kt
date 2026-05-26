package com.tarkov.mobile.data.persistence

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.tarkov.mobile.config.GameConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * Persistence layer using DataStore<Preferences>.
 * Stores all player progression data locally.
 *
 * Thread-safety: DataStore handles thread-safety internally.
 * All operations are suspended and should be called from a coroutine.
 */
class GameRepository(private val context: Context) {

    private val TAG = "GameRepository"
    private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "tarkov_mobile_prefs")

    // Keys
    private val KEY_PLAYER_LEVEL = intPreferencesKey("player_level")
    private val KEY_PLAYER_XP = intPreferencesKey("player_xp")
    private val KEY_TOTAL_ROUBLES = longPreferencesKey("total_roubles")
    private val KEY_TOTAL_RAIDS = intPreferencesKey("total_raids")
    private val KEY_TOTAL_SURVIVED = intPreferencesKey("total_survived")
    private val KEY_TOTAL_KIA = intPreferencesKey("total_kia")
    private val KEY_DEBUG_MODE = booleanPreferencesKey("debug_mode")
    private val KEY_SFX_VOLUME = floatPreferencesKey("sfx_volume")
    private val KEY_MUSIC_VOLUME = floatPreferencesKey("music_volume")

    /** Get player level as a Flow. */
    val playerLevel: Flow<Int> = context.dataStore.data
        .catch { e ->
            Log.e(TAG, "Error reading player level: ${e.message}")
            emit(emptyPreferences())
        }
        .map { it[KEY_PLAYER_LEVEL] ?: 1 }

    /** Save player level. */
    suspend fun savePlayerLevel(level: Int) {
        try {
            context.dataStore.edit { it[KEY_PLAYER_LEVEL] = level }
        } catch (e: IOException) {
            Log.e(TAG, "Error saving player level: ${e.message}", e)
        }
    }

    /** Save player XP. */
    suspend fun savePlayerXp(xp: Int) {
        try {
            context.dataStore.edit { it[KEY_PLAYER_XP] = xp }
        } catch (e: IOException) {
            Log.e(TAG, "Error saving player XP: ${e.message}", e)
        }
    }

    /** Save roubles. */
    suspend fun saveRoubles(roubles: Long) {
        try {
            context.dataStore.edit { it[KEY_TOTAL_ROUBLES] = roubles }
        } catch (e: IOException) {
            Log.e(TAG, "Error saving roubles: ${e.message}", e)
        }
    }

    /** Save raid stats. */
    suspend fun saveRaidStats(raids: Int, survived: Int, kia: Int) {
        try {
            context.dataStore.edit {
                it[KEY_TOTAL_RAIDS] = raids
                it[KEY_TOTAL_SURVIVED] = survived
                it[KEY_TOTAL_KIA] = kia
            }
        } catch (e: IOException) {
            Log.e(TAG, "Error saving raid stats: ${e.message}", e)
        }
    }

    /** Save settings. */
    suspend fun saveSettings(debugMode: Boolean, sfxVol: Float, musicVol: Float) {
        try {
            context.dataStore.edit {
                it[KEY_DEBUG_MODE] = debugMode
                it[KEY_SFX_VOLUME] = sfxVol
                it[KEY_MUSIC_VOLUME] = musicVol
            }
        } catch (e: IOException) {
            Log.e(TAG, "Error saving settings: ${e.message}", e)
        }
    }

    /** Get all saved data as a snapshot. */
    val savedData: Flow<SavedData> = context.dataStore.data
        .catch { e ->
            Log.e(TAG, "Error reading saved data: ${e.message}")
            emit(emptyPreferences())
        }
        .map { prefs ->
            SavedData(
                playerLevel = prefs[KEY_PLAYER_LEVEL] ?: 1,
                playerXp = prefs[KEY_PLAYER_XP] ?: 0,
                totalRoubles = prefs[KEY_TOTAL_ROUBLES] ?: GameConfig.STARTING_ROUBLES,
                totalRaids = prefs[KEY_TOTAL_RAIDS] ?: 0,
                totalSurvived = prefs[KEY_TOTAL_SURVIVED] ?: 0,
                totalKia = prefs[KEY_TOTAL_KIA] ?: 0,
                debugMode = prefs[KEY_DEBUG_MODE] ?: false,
                sfxVolume = prefs[KEY_SFX_VOLUME] ?: 0.8f,
                musicVolume = prefs[KEY_MUSIC_VOLUME] ?: 0.4f
            )
        }
}

/** Snapshot of saved player data. */
data class SavedData(
    val playerLevel: Int = 1,
    val playerXp: Int = 0,
    val totalRoubles: Long = GameConfig.STARTING_ROUBLES,
    val totalRaids: Int = 0,
    val totalSurvived: Int = 0,
    val totalKia: Int = 0,
    val debugMode: Boolean = false,
    val sfxVolume: Float = 0.8f,
    val musicVolume: Float = 0.4f
)
