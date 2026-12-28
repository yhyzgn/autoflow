package dev.neo.autoflow

import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Vibrator
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.RingerMode
import dev.neo.autoflow.core.RunRecord
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.runtime.AutoFlowApplication
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceActionsRuntimeTest {
    private val app = ApplicationProvider.getApplicationContext<AutoFlowApplication>()

    @Test fun ringerModeChangesAudioManagerAndRecordsActualSuccess() = runBlocking {
        assertTrue("Grant DND access in system settings before running", app.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted)
        val audio = app.getSystemService(AudioManager::class.java)
        val before = audio.ringerMode
        val hasVibrator = app.getSystemService(Vibrator::class.java).hasVibrator()
        val previousVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val mode = if (hasVibrator) {
            if (before == AudioManager.RINGER_MODE_VIBRATE) RingerMode.SILENT else RingerMode.VIBRATE
        } else if (before == AudioManager.RINGER_MODE_SILENT) RingerMode.RINGING else RingerMode.SILENT
        val target = when (mode) {
            RingerMode.RINGING -> AudioManager.RINGER_MODE_NORMAL
            RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
        }
        val expectedMessage = when (mode) {
            RingerMode.RINGING -> "已切换为响铃"
            RingerMode.VIBRATE -> "已切换为振动"
            RingerMode.SILENT -> "已切换为静音"
        }
        try {
            val run = execute(Action.RingerMode(mode))
            assertEquals(RunStatus.SUCCEEDED, run.status)
            assertEquals(target, audio.ringerMode)
            assertTrue(run.steps.single().success)
            assertEquals(expectedMessage, run.steps.single().message)
            if (!hasVibrator) {
                audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
                assertEquals(AudioManager.RINGER_MODE_NORMAL, audio.ringerMode)
                val unsupported = execute(Action.RingerMode(RingerMode.VIBRATE), Action.MediaVolume(if (previousVolume == 0) 100 else 0))
                assertEquals(RunStatus.FAILED, unsupported.status)
                assertEquals("此设备没有振动器", unsupported.steps.single().message)
                assertEquals("铃声模式", unsupported.steps.single().label)
                assertFalse(unsupported.steps.single().success)
                assertFalse(unsupported.steps.single().skipped)
                assertEquals(AudioManager.RINGER_MODE_NORMAL, audio.ringerMode)
                assertEquals(previousVolume, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            }
        } finally {
            audio.ringerMode = before
            if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != previousVolume) audio.setStreamVolume(AudioManager.STREAM_MUSIC, previousVolume, 0)
        }
    }

    @Test fun mediaVolumeChangesRealMusicStreamAndRecordsPercent() = runBlocking {
        val audio = app.getSystemService(AudioManager::class.java)
        assertFalse("Runtime acceptance needs adjustable media volume", audio.isVolumeFixed)
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val minimum = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val quarter = minimum + ((maximum - minimum) * 0.25).roundToInt()
        val percent = if (before == quarter) 50 else 25
        val expected = minimum + ((maximum - minimum) * percent / 100.0).roundToInt()
        try {
            val run = execute(Action.MediaVolume(percent))
            assertEquals(RunStatus.SUCCEEDED, run.status)
            assertEquals(expected, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            assertTrue(run.steps.single().success)
            assertEquals("媒体音量已设为 $percent%", run.steps.single().message)
        } finally {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0)
        }
    }

    @Test fun screenBrightnessChangesSystemSettingAndRecordsPercent() = runBlocking {
        assertTrue("Grant WRITE_SETTINGS app-op before running", Settings.System.canWrite(app))
        val resolver = app.contentResolver
        val before = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
        val beforeMode = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
        val percent = if (before == (255 * 0.35).roundToInt()) 65 else 35
        try {
            val run = execute(Action.ScreenBrightness(percent))
            assertEquals(RunStatus.SUCCEEDED, run.status)
            assertEquals((255 * percent / 100.0).roundToInt(), Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS))
            assertEquals(Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL, Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE))
            assertTrue(run.steps.single().success)
            assertEquals("屏幕亮度已设为 $percent%", run.steps.single().message)
        } finally {
            assertTrue(Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, before))
            assertTrue(Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, beforeMode))
        }
    }

    @Test(timeout = 25_000) fun deniedDoNotDisturbFailsRingerStepAndStopsLaterAction() = runBlocking {
        val notifications = app.getSystemService(NotificationManager::class.java)
        val previouslyAllowed = notifications.isNotificationPolicyAccessGranted
        val audio = app.getSystemService(AudioManager::class.java)
        val previousVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        try {
            setDndAccess(false)
            val run = withTimeout(10_000) { execute(Action.RingerMode(RingerMode.SILENT), Action.MediaVolume(if (previousVolume == 0) 100 else 0)) }
            assertEquals(RunStatus.FAILED, run.status)
            assertEquals("需要勿扰权限", run.steps.single().message)
            assertEquals("铃声模式", run.steps.single().label)
            assertFalse(run.steps.single().success)
            assertFalse(run.steps.single().skipped)
            assertEquals(previousVolume, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        } finally {
            withContext(NonCancellable) {
                setDndAccess(previouslyAllowed)
                if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != previousVolume) audio.setStreamVolume(AudioManager.STREAM_MUSIC, previousVolume, 0)
            }
        }
    }

    @Test(timeout = 15_000) fun deniedWriteSettingsFailsBrightnessStepAndStopsLaterAction() = runBlocking {
        val previouslyAllowed = Settings.System.canWrite(app)
        val operation = shellCommand("appops get ${app.packageName} WRITE_SETTINGS").trim()
        val previousMode = Regex("WRITE_SETTINGS:\\s*(allow|ignore|deny|default|foreground)\\b").find(operation)?.groupValues?.get(1)
            ?: if (operation.startsWith("No operations")) "default" else error("无法读取原有 WRITE_SETTINGS 状态")
        val audio = app.getSystemService(AudioManager::class.java)
        val previousVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val previousBrightness = Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        try {
            shellCommand("appops set ${app.packageName} WRITE_SETTINGS deny")
            withTimeout(2_000) { while (Settings.System.canWrite(app)) delay(25) }
            val run = withTimeout(10_000) { execute(Action.ScreenBrightness(50), Action.MediaVolume(if (previousVolume == 0) 100 else 0)) }
            assertEquals(RunStatus.FAILED, run.status)
            assertEquals("需要修改系统设置的权限", run.steps.single().message)
            assertEquals("屏幕亮度", run.steps.single().label)
            assertFalse(run.steps.single().success)
            assertFalse(run.steps.single().skipped)
            assertEquals(previousBrightness, Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS))
            assertEquals(previousVolume, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        } finally {
            shellCommand("appops set ${app.packageName} WRITE_SETTINGS $previousMode")
            if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != previousVolume) audio.setStreamVolume(AudioManager.STREAM_MUSIC, previousVolume, 0)
            withTimeout(2_000) { while (Settings.System.canWrite(app) != previouslyAllowed) delay(25) }
        }
    }

    private suspend fun setDndAccess(allowed: Boolean) = withTimeout(10_000) {
        val notifications = app.getSystemService(NotificationManager::class.java)
        if (notifications.isNotificationPolicyAccessGranted == allowed) return@withTimeout
        val cmd = if (allowed) "allow_dnd" else "disallow_dnd"
        shellCommand("cmd notification $cmd ${app.packageName}")
        val deadline = System.currentTimeMillis() + 1_500L
        while (notifications.isNotificationPolicyAccessGranted != allowed && System.currentTimeMillis() < deadline) {
            delay(50)
        }
        if (notifications.isNotificationPolicyAccessGranted == allowed) return@withTimeout
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val label = app.applicationInfo.loadLabel(app.packageManager).toString()
        var rowClicked = false
        fun clickFreshControl() {
            val root = automation.rootInActiveWindow ?: return
            val confirmation = root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull { it.isEnabled && it.isClickable }
            if (confirmation != null) {
                confirmation.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
            if (rowClicked) return
            var row = root.findAccessibilityNodeInfosByViewId("android:id/title").firstOrNull { it.text?.toString() == label }
            while (row != null && !row.isClickable) row = row.parent
            if (row?.isEnabled == true) rowClicked = row.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        app.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        while (notifications.isNotificationPolicyAccessGranted != allowed) {
            clickFreshControl()
            delay(25)
        }
    }

    private fun shellCommand(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }

    private suspend fun execute(vararg actions: Action): RunRecord {
        val graph = app.graph
        val before = withTimeout(15_000) { graph.workspace.filterNotNull().first() }
        val automation = Automation(name = "设备动作运行验收", trigger = Trigger.Manual, actions = actions.toList())
        try {
            if (before.paused) graph.setPaused(false)
            graph.save(automation, null)
            graph.enqueue(automation.id)
            return withTimeout(30_000) {
                graph.workspace.filterNotNull().first { state -> state.runs.any { it.automationId == automation.id && it.status != RunStatus.RUNNING } }
                    .runs.first { it.automationId == automation.id }
            }
        } finally {
            withContext(NonCancellable) {
                withTimeout(2_000) {
                    if (graph.workspace.value?.automations?.any { it.id == automation.id } == true) graph.delete(automation.id)
                    if (graph.workspace.value?.paused != before.paused) graph.setPaused(before.paused)
                }
            }
        }
    }
}
