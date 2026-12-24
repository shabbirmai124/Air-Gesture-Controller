package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.GestureConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.gestureDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "air_gesture_settings"
)

class GesturePreferencesRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val exportJsonFormatter = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    val configFlow: Flow<GestureConfig> = context.gestureDataStore.data.map { prefs ->
        val raw = prefs[KEY_CONFIG_JSON]
        if (raw.isNullOrBlank()) {
            GestureConfig()
        } else {
            runCatching { json.decodeFromString<GestureConfig>(raw) }
                .getOrDefault(GestureConfig())
        }
    }

    suspend fun saveConfig(config: GestureConfig) {
        context.gestureDataStore.edit { prefs ->
            prefs[KEY_CONFIG_JSON] = json.encodeToString(config)
        }
    }

    fun exportJson(config: GestureConfig): String = exportJsonFormatter.encodeToString(config)

    fun importJson(rawJson: String): Result<GestureConfig> = runCatching {
        require(rawJson.length <= MAX_IMPORT_BYTES) { "Profile JSON exceeds maximum safe size." }
        val parsed = json.decodeFromString<GestureConfig>(rawJson)
        // Enforce safe bounds on imported profiles
        val safeEngage = parsed.pinchEngageThreshold.coerceIn(0.16f, 0.48f)
        val safeRelease = parsed.pinchReleaseThreshold.coerceIn(safeEngage + 0.08f, 0.72f)
        parsed.copy(
            oneEuroMinCutoff = parsed.oneEuroMinCutoff.coerceIn(0.3f, 4.0f),
            oneEuroBeta = parsed.oneEuroBeta.coerceIn(0.002f, 0.20f),
            detectionConfidence = parsed.detectionConfidence.coerceIn(0.20f, 0.92f),
            trackingConfidence = parsed.trackingConfidence.coerceIn(0.20f, 0.92f),
            pinchEngageThreshold = safeEngage,
            pinchReleaseThreshold = safeRelease,
            debounceFrames = parsed.debounceFrames.coerceIn(2, 10),
            cooldownMs = parsed.cooldownMs.coerceIn(150L, 1500L),
            swipeVelocityThreshold = parsed.swipeVelocityThreshold.coerceIn(1.0f, 4.5f),
            pointerSensitivity = parsed.pointerSensitivity.coerceIn(1.0f, 2.2f),
            quickDialNumber = com.example.control.SystemActionExecutor.sanitizeDialNumber(parsed.quickDialNumber)
        )
    }

    companion object {
        private val KEY_CONFIG_JSON = stringPreferencesKey("gesture_config_v1")
        private const val MAX_IMPORT_BYTES = 16_384
    }
}
