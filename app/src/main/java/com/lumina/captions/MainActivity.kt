package com.lumina.captions

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lumina.captions.di.AppContainer
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.domain.model.PerformanceMode
import com.lumina.captions.ui.navigation.LuminaRoot
import com.lumina.captions.ui.theme.LiquidBackground
import com.lumina.captions.ui.theme.LuminaTheme
import com.lumina.captions.util.ImportBus
import com.lumina.captions.util.NavigationBus
import com.lumina.captions.util.VideoMetadata
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private lateinit var container: AppContainer
    private var latestSettings = AppSettings()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container = (application as LuminaApp).container
        handleIncomingIntent(intent)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.settingsRepository.settings.collect { settings ->
                    latestSettings = settings
                    applyRefreshPolicy(settings)
                }
            }
        }

        setContent {
            val settings by container.settingsRepository.settings.collectAsStateWithLifecycle()
            LuminaTheme(
                themeMode = settings.themeMode,
                reduceMotion = settings.reduceMotion,
                performanceMode = settings.performanceMode,
                hapticsEnabled = settings.hapticsEnabled,
            ) {
                Box(Modifier.fillMaxSize()) {
                    LiquidBackground()
                    LuminaRoot(container)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::container.isInitialized) applyRefreshPolicy(latestSettings)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND) {
            val uri: Uri? = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                ?: intent.data
            if (uri != null) {
                VideoMetadata.takePersistablePermission(this, uri)
                ImportBus.offer(uri)
                NavigationBus.request("video")
            }
            return
        }
        intent.getStringExtra(EXTRA_NAVIGATE)?.let { destination ->
            if (destination.isNotBlank()) NavigationBus.request(destination)
        }
    }

    /**
     * Requests the display mode with the highest refresh rate when enabled and not in power-save,
     * otherwise falls back to the mode closest to 60 Hz. Controlled by Settings → 高刷新率.
     */
    private fun applyRefreshPolicy(settings: AppSettings) {
        runCatching {
            val powerManager = getSystemService(PowerManager::class.java)
            val systemPowerSave = powerManager?.isPowerSaveMode == true
            val allowHigh = settings.highRefreshRate &&
                settings.performanceMode != PerformanceMode.POWER_SAVER &&
                !systemPowerSave
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            val modes = display?.supportedModes.orEmpty()
            if (modes.isEmpty()) return
            val target = if (allowHigh) {
                modes.maxByOrNull { it.refreshRate }?.modeId
            } else {
                modes.minByOrNull { abs(it.refreshRate - 60f) }?.modeId
            } ?: return
            if (window.attributes.preferredDisplayModeId != target) {
                val attrs = window.attributes
                attrs.preferredDisplayModeId = target
                window.attributes = attrs
            }
        }
    }

    companion object {
        const val EXTRA_NAVIGATE = "navigate_to"
    }
}
