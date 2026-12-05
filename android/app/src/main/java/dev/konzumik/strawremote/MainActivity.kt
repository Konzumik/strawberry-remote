package dev.konzumik.strawremote

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.konzumik.strawremote.ui.App
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyBars(true)
        setContent { App(vm) }
        // Live connection only while the app is on screen.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.onForeground(true)
                try {
                    kotlinx.coroutines.awaitCancellation()
                } finally {
                    vm.onForeground(false)
                }
            }
        }
        // Light theme (talia) needs dark status bar icons.
        lifecycleScope.launch {
            vm.state.collect { applyBars(it.theme.dark) }
        }
    }

    private var barsDark: Boolean? = null

    private fun applyBars(dark: Boolean) {
        if (barsDark == dark) return
        barsDark = dark
        val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(style, style)
    }

    private fun volumeDelta(keyCode: Int): Double? {
        if (vm.screen.value != Screen.Remote || !vm.state.value.running) return null
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> 0.04
            KeyEvent.KEYCODE_VOLUME_DOWN -> -0.04
            else -> null
        }
    }

    /** Phone volume keys change the PC volume while the remote is open (held key repeats). */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val d = volumeDelta(keyCode) ?: return super.onKeyDown(keyCode, event)
        vm.volumeKey(d)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        if (volumeDelta(keyCode) != null) true else super.onKeyUp(keyCode, event)
}
