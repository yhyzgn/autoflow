package dev.neo.autoflow

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.neo.autoflow.runtime.AutoFlowApplication
import dev.neo.autoflow.ui.AutoFlowApp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val graph get() = (application as AutoFlowApplication).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyKeepScreenOn(graph.workspace.value?.keepScreenOn != false)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                graph.workspace.collect { workspace ->
                    applyKeepScreenOn(workspace?.keepScreenOn != false)
                }
            }
        }
        setContent { AutoFlowApp() }
    }

    override fun onStart() {
        super.onStart()
        applyKeepScreenOn(graph.workspace.value?.keepScreenOn != false)
    }

    override fun onResume() {
        super.onResume()
        applyKeepScreenOn(graph.workspace.value?.keepScreenOn != false)
    }

    override fun onStop() {
        applyKeepScreenOn(false)
        super.onStop()
    }

    private fun applyKeepScreenOn(enabled: Boolean) {
        if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.keepScreenOn = enabled
    }
}
