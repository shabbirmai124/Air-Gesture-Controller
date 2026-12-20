package com.airgesture.controller.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.airGestureDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "airgesture_preferences"
)

/**
 * Jetpack DataStore repository persisting user calibration, thresholds,
 * smoothing parameters, active zone, clutch settings, and optional remote bridge config.
 */
class ConfigRepository(private val context: Context) {

    private object Keys {
        val PINCH_ENGAGE = floatPreferencesKey("pinch_engage")
        val PINCH_RELEASE = floatPreferencesKey("pinch_release")
        val ACTIVE_ZONE_GATE = booleanPreferencesKey("active_zone_gate")
        val OPEN_PALM_CLUTCH = booleanPreferencesKey("open_palm_clutch")
        val POINTER_MIN_CUTOFF = floatPreferencesKey("pointer_min_cutoff")
        val DEFAULT_MIN_CUTOFF = floatPreferencesKey("default_min_cutoff")
        val ONE_EURO_BETA = floatPreferencesKey("one_euro_beta")
        val ZONE_LEFT = floatPreferencesKey("zone_left")
        val ZONE_TOP = floatPreferencesKey("zone_top")
        val ZONE_RIGHT = floatPreferencesKey("zone_right")
        val ZONE_BOTTOM = floatPreferencesKey("zone_bottom")
        val CALIBRATION_DONE = booleanPreferencesKey("calibration_done")
        val REMOTE_ENABLED = booleanPreferencesKey("remote_enabled")
        val REMOTE_URL = stringPreferencesKey("remote_url")
        val REMOTE_TOKEN = stringPreferencesKey("remote_token")
        val SHOW_SKELETON = booleanPreferencesKey("show_skeleton")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }

    val configFlow: Flow<GestureConfig> = context.airGestureDataStore.data.map { prefs ->
        val default = GestureConfig()
        val engage = (prefs[Keys.PINCH_ENGAGE] ?: default.pinchEngageThreshold)
            .coerceIn(0.12f, 0.50f)
        val release = (prefs[Keys.PINCH_RELEASE] ?: default.pinchReleaseThreshold)
            .coerceIn(engage + 0.06f, 0.70f)
        GestureConfig(
            pinchEngageThreshold = engage,
            pinchReleaseThreshold = release,
            activeZoneGateEnabled = prefs[Keys.ACTIVE_ZONE_GATE] ?: default.activeZoneGateEnabled,
            openPalmClutchEnabled = prefs[Keys.OPEN_PALM_CLUTCH] ?: default.openPalmClutchEnabled,
            pointerMinCutoff = (prefs[Keys.POINTER_MIN_CUTOFF] ?: default.pointerMinCutoff)
                .coerceIn(0.2f, 2.5f),
            defaultMinCutoff = (prefs[Keys.DEFAULT_MIN_CUTOFF] ?: default.defaultMinCutoff)
                .coerceIn(0.5f, 4.0f),
            oneEuroBeta = (prefs[Keys.ONE_EURO_BETA] ?: default.oneEuroBeta)
                .coerceIn(0.005f, 0.5f),
            remoteBridgeEnabled = prefs[Keys.REMOTE_ENABLED] ?: default.remoteBridgeEnabled,
            remoteBridgeUrl = prefs[Keys.REMOTE_URL] ?: default.remoteBridgeUrl,
            remoteBridgeToken = prefs[Keys.REMOTE_TOKEN] ?: default.remoteBridgeToken,
            activeZone = ActiveZoneBox(
                left = (prefs[Keys.ZONE_LEFT] ?: default.activeZone.left).coerceIn(0.05f, 0.4f),
                top = (prefs[Keys.ZONE_TOP] ?: default.activeZone.top).coerceIn(0.15f, 0.6f),
                right = (prefs[Keys.ZONE_RIGHT] ?: default.activeZone.right).coerceIn(0.6f, 0.95f),
                bottom = (prefs[Keys.ZONE_BOTTOM] ?: default.activeZone.bottom).coerceIn(0.7f, 0.98f)
            ),
            calibrationCompleted = prefs[Keys.CALIBRATION_DONE] ?: false,
            showSkeleton = prefs[Keys.SHOW_SKELETON] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false
        )
    }

    suspend fun saveConfig(config: GestureConfig) {
        val safe = config.sanitized()
        context.airGestureDataStore.edit { prefs ->
            prefs[Keys.PINCH_ENGAGE] = safe.pinchEngageThreshold
            prefs[Keys.PINCH_RELEASE] = safe.pinchReleaseThreshold
            prefs[Keys.ACTIVE_ZONE_GATE] = safe.activeZoneGateEnabled
            prefs[Keys.OPEN_PALM_CLUTCH] = safe.openPalmClutchEnabled
            prefs[Keys.POINTER_MIN_CUTOFF] = safe.pointerMinCutoff
            prefs[Keys.DEFAULT_MIN_CUTOFF] = safe.defaultMinCutoff
            prefs[Keys.ONE_EURO_BETA] = safe.oneEuroBeta
            prefs[Keys.ZONE_LEFT] = safe.activeZone.left
            prefs[Keys.ZONE_TOP] = safe.activeZone.top
            prefs[Keys.ZONE_RIGHT] = safe.activeZone.right
            prefs[Keys.ZONE_BOTTOM] = safe.activeZone.bottom
            prefs[Keys.CALIBRATION_DONE] = safe.calibrationCompleted
            prefs[Keys.REMOTE_ENABLED] = safe.remoteBridgeEnabled
            prefs[Keys.REMOTE_URL] = safe.remoteBridgeUrl
            prefs[Keys.REMOTE_TOKEN] = safe.remoteBridgeToken
            prefs[Keys.SHOW_SKELETON] = safe.showSkeleton
            prefs[Keys.HAPTICS_ENABLED] = safe.hapticsEnabled
            prefs[Keys.ONBOARDING_DONE] = safe.onboardingCompleted
        }
    }

    suspend fun resetCalibration() {
        val default = GestureConfig()
        saveConfig(default)
    }
}
