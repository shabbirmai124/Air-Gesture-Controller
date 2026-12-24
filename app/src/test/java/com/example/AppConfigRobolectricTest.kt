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

    @Test
    fun `volume actions move audio level and respect bounds safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val executor = SystemActionExecutor(context)

        val mid = executor.setVolumePercent(50)
        val upMsg = executor.executeAction(SystemAction.VOLUME_UP, hapticsEnabled = false) {}
        val afterUp = executor.currentSnapshot().volumePercent
        assertTrue("Expected volume up message, got $upMsg", upMsg.contains("Volume ->"))
        assertTrue("Expected volume >= $mid after VOLUME_UP, got $afterUp", afterUp >= mid)

        val muteMsg = executor.executeAction(SystemAction.TOGGLE_MUTE, hapticsEnabled = false) {}
        assertTrue(muteMsg.contains("Muted") || muteMsg.contains("Unmuted"))
    }

    @Test
    fun `preferences import supports 20 percent confidence lower bound`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GesturePreferencesRepository(context)
        val low = """{"detectionConfidence": 0.12, "trackingConfidence": 0.20}"""
        val parsed = repo.importJson(low).getOrThrow()
        assertEquals(0.20f, parsed.detectionConfidence, 0.001f)
        assertEquals(0.20f, parsed.trackingConfidence, 0.001f)
    }

    @Test
    fun `manifest enforces offline-only permissions and disables backup`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS
        )
        val perms = pkgInfo.requestedPermissions?.toSet() ?: emptySet()
        assertTrue("Expected CAMERA permission", perms.contains(android.Manifest.permission.CAMERA))
        assertTrue("INTERNET must NOT be requested", !perms.contains(android.Manifest.permission.INTERNET))
        assertTrue("ACCESS_NETWORK_STATE must NOT be requested", !perms.contains(android.Manifest.permission.ACCESS_NETWORK_STATE))
        assertTrue("CALL_PHONE must NOT be requested", !perms.contains(android.Manifest.permission.CALL_PHONE))
        assertTrue("READ_EXTERNAL_STORAGE must NOT be requested", !perms.contains(android.Manifest.permission.READ_EXTERNAL_STORAGE))

        val allowBackup = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
        assertTrue("allowBackup must be false to prevent data extraction", !allowBackup)
    }

    @Test
    fun `quick dial sanitization and json size limit protect against injection`() {
        assertEquals("+15550199*#1", SystemActionExecutor.sanitizeDialNumber("tel:+1-555-0199;abc*#1"))
        assertEquals(20, SystemActionExecutor.sanitizeDialNumber("1".repeat(45)).length)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GesturePreferencesRepository(context)

        val injected = """{"quickDialNumber": "+1555;alert(1)", "screenPrivacySecure": true}"""
        val parsed = repo.importJson(injected).getOrThrow()
        assertEquals("+15551", parsed.quickDialNumber)
        assertTrue(parsed.screenPrivacySecure)

        val oversized = "{\"pad\":\"" + "a".repeat(17_000) + "\"}"
        assertTrue("Oversized JSON must be rejected", repo.importJson(oversized).isFailure)
    }

    @Test
    fun `new hands-free phone actions execute safely and delegate torch handler`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val executor = SystemActionExecutor(context)

        var torchCalls = 0
        var torchState = false
        val torchMsgOn = executor.executeAction(
            action = SystemAction.TOGGLE_FLASHLIGHT,
            hapticsEnabled = false,
            onToggleTorchRequest = { enable ->
                torchCalls += 1
                torchState = enable
                true
            }
        ) {}
        assertEquals(1, torchCalls)
        assertTrue(torchState)
        assertTrue(torchMsgOn.contains("ON"))

        val dialMsg = executor.executeAction(
            action = SystemAction.OPEN_DIALER,
            hapticsEnabled = false,
            quickDialNumber = "+15550199"
        ) {}
        assertTrue(dialMsg.isNotBlank())

        val musicMsg = executor.executeAction(SystemAction.OPEN_MUSIC_APP, hapticsEnabled = false) {}
        assertTrue(musicMsg.isNotBlank())

        val camMsg = executor.executeAction(SystemAction.OPEN_CAMERA_APP, hapticsEnabled = false) {}
        assertTrue(camMsg.isNotBlank())

        val assistMsg = executor.executeAction(SystemAction.OPEN_ASSISTANT, hapticsEnabled = false) {}
        assertTrue(assistMsg.isNotBlank())

        val homeMsg = executor.executeAction(SystemAction.GO_HOME, hapticsEnabled = false) {}
        assertTrue(homeMsg.isNotBlank())
    }

    @Test
    fun `expanded 34 actions all execute safely offline`() {
        assertEquals(34, SystemAction.entries.size)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val executor = SystemActionExecutor(context)

        val newActions = listOf(
            SystemAction.MEDIA_FAST_FORWARD,
            SystemAction.MEDIA_REWIND,
            SystemAction.MEDIA_STOP,
            SystemAction.VOLUME_MAX_SAFE,
            SystemAction.BRIGHTNESS_MAX,
            SystemAction.BRIGHTNESS_DIM,
            SystemAction.OPEN_VIDEO_CAMERA,
            SystemAction.OPEN_CALCULATOR,
            SystemAction.OPEN_CALENDAR,
            SystemAction.OPEN_CLOCK_ALARMS,
            SystemAction.OPEN_CONTACTS,
            SystemAction.OPEN_MESSAGES,
            SystemAction.OPEN_SETTINGS,
            SystemAction.OPEN_SOUND_SETTINGS,
            SystemAction.OPEN_DISPLAY_SETTINGS
        )
        for (action in newActions) {
            val result = executor.executeAction(action, hapticsEnabled = false) {}
            assertTrue("Action $action returned blank message", result.isNotBlank())
        }

        // Verify exact brightness presets applied
        assertEquals(1.0f, executor.setBrightnessPercent(100), 0.001f)
        executor.executeAction(SystemAction.BRIGHTNESS_DIM, hapticsEnabled = false) {}
        assertEquals(15, executor.currentSnapshot().brightnessPercent)
        executor.executeAction(SystemAction.BRIGHTNESS_MAX, hapticsEnabled = false) {}
        assertEquals(100, executor.currentSnapshot().brightnessPercent)
    }

    @Test
    fun `air pointer targets are non-overlapping and inside active zone`() {
        val targets = com.example.ui.GestureViewModel.AIR_POINTER_TARGETS
        assertEquals(6, targets.size)
        val cfg = GestureConfig()
        for (i in targets.indices) {
            val t = targets[i]
            assertTrue("Target ${t.label} must sit inside active zone horizontally", t.left >= 0f && t.right <= 1f && t.left < t.right)
            assertTrue("Target ${t.label} must sit inside active zone vertically", t.top >= cfg.activeZoneTop && t.bottom <= cfg.activeZoneBottom && t.top < t.bottom)
            if (i > 0) {
                assertTrue("Targets must not overlap horizontally", t.left > targets[i - 1].right)
            }
        }
    }

    @Test
    fun `commandsEnabled defaults to true and round trips via json`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GesturePreferencesRepository(context)

        // Legacy profile without commandsEnabled field should keep commands enabled by default
        val legacy = repo.importJson("""{"isArmed": true}""").getOrThrow()
        assertTrue(legacy.commandsEnabled)

        val previewOnly = GestureConfig(commandsEnabled = false)
        val exported = repo.exportJson(previewOnly)
        val imported = repo.importJson(exported).getOrThrow()
        assertTrue(!imported.commandsEnabled)
    }
}
