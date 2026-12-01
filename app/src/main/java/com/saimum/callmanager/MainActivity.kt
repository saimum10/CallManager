package com.saimum.callmanager

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.saimum.callmanager.data.ThemeMode
import com.saimum.callmanager.recording.CallRecordingService
import com.saimum.callmanager.recording.CallListenerAccessibilityService
import com.saimum.callmanager.recording.RecordingServiceLocator
import com.saimum.callmanager.ui.navigation.CallManagerNavHost
import com.saimum.callmanager.ui.theme.CallManagerTheme
import com.saimum.callmanager.ui.theme.ThemeViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val themeViewModel: ThemeViewModel = viewModel()
            val themeMode by themeViewModel.themeMode.collectAsState()
            val darkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            CallManagerTheme(darkTheme = darkTheme) {
                CallManagerNavHost()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        resumeCallRecordingIfEnabled()
    }

    /**
     * Brings the call-listening service back whenever the app comes on
     * screen with the master toggle on — after a reboot, or after Android
     * stopped the service. This is the moment a foreground service is
     * allowed to be started (the app is visible); it can't be done from
     * the background or from a boot receiver on current Android versions.
     */
    private fun resumeCallRecordingIfEnabled() {
        val store = RecordingServiceLocator.preferencesStore ?: return
        lifecycleScope.launch {
            val masterEnabled = store.preferences.first().masterEnabled
            val permissionsGranted = listOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.READ_PHONE_STATE
            ).all { ContextCompat.checkSelfPermission(this@MainActivity, it) == PackageManager.PERMISSION_GRANTED }

            val settingsStore = RecordingServiceLocator.settingsStore
            var lowPowerMode = settingsStore?.settings?.first()?.lowPowerMode == true
            // Low-power mode only works while its accessibility service is
            // switched on. If the user turned it off (or Android did), fall
            // back to always-on listening instead of silently recording nothing.
            if (lowPowerMode && !CallListenerAccessibilityService.isEnabled(this@MainActivity)) {
                settingsStore?.update { it.copy(lowPowerMode = false) }
                lowPowerMode = false
            }

            when {
                // Low-power mode: the accessibility service watches for calls —
                // nothing else to keep running. Drop a leftover always-on
                // service if one is still alive.
                masterEnabled && permissionsGranted && lowPowerMode ->
                    if (CallRecordingService.isTrackingCalls) CallRecordingService.stopListening(this@MainActivity)
                masterEnabled && permissionsGranted ->
                    CallRecordingService.startListening(this@MainActivity)
                // Toggle says "on" but the permissions are gone (revoked in
                // system settings, or the preference came back from a backup
                // restore on a new device) — show the honest state instead of
                // an "on" switch that can't record anything.
                masterEnabled -> store.setMasterEnabled(false)
            }
        }
    }
}
