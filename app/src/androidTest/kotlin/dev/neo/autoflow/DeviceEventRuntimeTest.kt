package dev.neo.autoflow

import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.EventKind
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.runtime.PowerMonitorStatus
import dev.neo.autoflow.runtime.AutoFlowApplication
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ConcurrentHashMap

@RunWith(AndroidJUnit4::class)
class DeviceEventRuntimeTest {
    private val app = ApplicationProvider.getApplicationContext<AutoFlowApplication>()
    private val graph get() = app.graph
    private val power get() = app.getSystemService(PowerManager::class.java)

    @Test(timeout = 15_000) fun screenOffFrameworkDeliverySucceedsAndPauseBlocks() = runBlocking {
        verifyEvent(EventKind.SCREEN_OFF, "屏幕关闭", prepare = { screen(true) }, emit = { screen(false) })
    }

    @Test(timeout = 15_000) fun screenOnFrameworkDeliverySucceedsAndPauseBlocks() = runBlocking {
        verifyEvent(EventKind.SCREEN_ON, "屏幕点亮", prepare = { screen(true) }, emit = { screen(false); screen(true) })
    }

    @Test(timeout = 15_000) fun batteryLowFrameworkDeliverySucceedsAndPauseBlocks() = runBlocking {
        try {
            verifyEvent(EventKind.BATTERY_LOW, "电量不足", prepare = {
                shellCommand("dumpsys battery set level 100")
                shellCommand("dumpsys battery set ac 0")
                shellCommand("dumpsys battery set usb 0")
                shellCommand("dumpsys battery set wireless 0")
                shellCommand("dumpsys battery set status 3")
                awaitState("Battery framework must report an unplugged high battery", 1_000) {
                    val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) == 100 && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) == 0
                }
            }, emit = {
                shellCommand("dumpsys battery set level 1")
                awaitState("Battery framework must report the low level", 1_000) {
                    app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) == 1
                }
            })
        } finally {
            shellCommand("dumpsys battery reset")
        }
    }

    @Test(timeout = 25_000) fun wifiConnectedFrameworkDeliverySucceedsAndPauseBlocks() = runBlocking {
        verifyWifiEvent(EventKind.WIFI_CONNECTED, "Wi-Fi 已连接", true)
    }

    @Test(timeout = 25_000) fun wifiDisconnectedFrameworkDeliverySucceedsAndPauseBlocks() = runBlocking {
        verifyWifiEvent(EventKind.WIFI_DISCONNECTED, "Wi-Fi 已断开", false)
    }

    private suspend fun verifyWifiEvent(event: EventKind, source: String, connected: Boolean) {
        val wasEnabled = wifiEnabled()
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val networks = ConcurrentHashMap.newKeySet<Network>()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { networks.add(network) }
            override fun onLost(network: Network) { networks.remove(network) }
        }
        connectivity.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), callback)
        try {
            verifyEvent(event, source, prepare = {
                if (connected && networks.isEmpty()) wifi(true, networks)
                wifi(!connected, networks)
            }, emit = { wifi(connected, networks) }, eventTimeoutMillis = 20_000)
        } finally {
            connectivity.unregisterNetworkCallback(callback)
            shellCommand("svc wifi ${if (wasEnabled) "enable" else "disable"}")
        }
    }

    private suspend fun verifyEvent(event: EventKind, source: String, prepare: suspend () -> Unit, emit: suspend () -> Unit, eventTimeoutMillis: Long = 10_000) {
        val wasInteractive = power.isInteractive
        screen(true)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        var wasPaused: Boolean? = null
        val automation = Automation(name = "框架事件验收：${event.name}", enabled = true,
            trigger = Trigger.DeviceEvent(event), actions = listOf(Action.Wait(1)))
        try {
            withTimeout(eventTimeoutMillis) {
                wasPaused = withTimeout(2_000) { graph.workspace.filterNotNull().first() }.paused
                graph.setPaused(true)
                prepare()
                graph.save(automation, null)
                graph.setPaused(false)
                withTimeout(2_000) { graph.powerMonitorStatus.first { it == PowerMonitorStatus.ACTIVE } }
                emit()
                val run = withTimeout(4_000) {
                    graph.workspace.filterNotNull().first { state ->
                        state.runs.any { it.automationId == automation.id && it.status != RunStatus.RUNNING }
                    }.runs.single { it.automationId == automation.id }
                }
                assertEquals(RunStatus.SUCCEEDED, run.status)
                assertEquals(source, run.source)
                assertTrue(run.steps.single().success)
                graph.setPaused(true)
                withTimeout(2_000) { graph.powerMonitorStatus.first { it == PowerMonitorStatus.NOT_REQUIRED } }
                prepare()
                emit()
                // Observe a bounded post-delivery window only after the real framework state changed.
                delay(350)
                assertEquals(1, graph.workspace.value?.runs.orEmpty().count { it.automationId == automation.id })
            }
        } finally {
            try {
                withContext(NonCancellable) {
                    withTimeout(2_000) {
                        if (graph.workspace.value?.automations?.any { it.id == automation.id } == true) graph.delete(automation.id)
                        wasPaused?.let { if (graph.workspace.value?.paused != it) graph.setPaused(it) }
                    }
                }
            } finally {
                scenario.close()
                shellCommand("input keyevent ${if (wasInteractive) 224 else 223}")
            }
        }
    }

    private suspend fun screen(on: Boolean) {
        shellCommand("input keyevent ${if (on) 224 else 223}")
        awaitState("Framework screen interactive state did not change", 1_000) { power.isInteractive == on }
    }

    private suspend fun wifi(connected: Boolean, networks: Set<Network>) {
        shellCommand("svc wifi ${if (connected) "enable" else "disable"}")
        awaitState(if (connected) "A saved, reachable Wi-Fi network is required; enabling the radio must produce a real framework Wi-Fi Network" else "Framework Wi-Fi network did not disconnect", if (connected) 5_000 else 2_000) {
            networks.isNotEmpty() == connected
        }
    }

    private fun wifiEnabled(): Boolean {
        val state = shellCommand("settings get global wifi_on").trim().toIntOrNull()
        check(state != null && state in 0..3) { "Cannot read original Wi-Fi radio state" }
        return state == 1 || state == 2
    }

    private suspend fun awaitState(reason: String, timeoutMillis: Long, matches: () -> Boolean) {
        assertTrue(reason, withTimeoutOrNull(timeoutMillis) {
            while (!matches()) delay(25)
            true
        } == true)
    }

    private fun shellCommand(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }
}
