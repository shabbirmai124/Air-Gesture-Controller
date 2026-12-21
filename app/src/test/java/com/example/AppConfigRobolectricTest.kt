package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.control.SystemActionExecutor
import com.example.data.GesturePreferencesRepository
import com.example.engine.GestureConfig
import com.example.engine.GestureType
import com.example.engine.SystemAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppConfigRobolectricTest {

    @Test
    fun `app name matches platform metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Air Gesture", context.getString(R.string.app_name))
    }

    @Test
    fun `preferences json export and import round trip preserves config`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GesturePreferencesRepository(context)
        val original = GestureConfig(
            oneEuroMinCutoff = 1.65f,
            oneEuroBeta = 0.06f,
            pinchEngageThreshold = 0.27f,
            pinchReleaseThreshold = 0.43f,
            debounceFrames = 5,
            cooldownMs = 520L,
            mappings = GestureConfig.defaultMappings() + (GestureType.PEACE to SystemAction.TOGGLE_MUTE)
        )
        val exported = repo.exportJson(original)
        val imported = repo.importJson(exported).getOrThrow()

        assertEquals(1.65f, imported.oneEuroMinCutoff, 0.001f)
        assertEquals(0.27f, imported.pinchEngageThreshold, 0.001f)
        assertEquals(0.43f, imported.pinchReleaseThreshold, 0.001f)
        assertEquals(5, imported.debounceFrames)
        assertEquals(520L, imported.cooldownMs)
        assertEquals(SystemAction.TOGGLE_MUTE, imported.mappings[GestureType.PEACE])
    }

    @Test
    fun `preferences import clamps invalid thresholds and rejects corrupt json`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GesturePreferencesRepository(context)

        val extreme = """
            {
                "oneEuroMinCutoff": 99.0,
                "pinchEngageThreshold": 0.99,
                "pinchReleaseThreshold": 0.05,
                "debounceFrames": 50,
                "cooldownMs": 99999
            }
        """.trimIndent()
        val parsed = repo.importJson(extreme).getOrThrow()
        assertTrue(parsed.oneEuroMinCutoff <= 4.0f)
        assertTrue(parsed.pinchEngageThreshold <= 0.48f)
        assertTrue(parsed.pinchReleaseThreshold >= parsed.pinchEngageThreshold + 0.08f)
        assertEquals(10, parsed.debounceFrames)
        assertEquals(1500L, parsed.cooldownMs)

        assertTrue(repo.importJson("{not-valid-json").isFailure)
    }

    @Test
    fun `system action executor clamps brightness cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val executor = SystemActionExecutor(context)

        assertEquals(0.05f, executor.setBrightnessPercent(-50), 0.001f)
        assertEquals(1.0f, executor.setBrightnessPercent(180), 0.001f)
        val msg = executor.executeAction(SystemAction.CURSOR_CLICK, hapticsEnabled = false) {}
        assertTrue(msg.contains("Air Click #1"))
    }
}
