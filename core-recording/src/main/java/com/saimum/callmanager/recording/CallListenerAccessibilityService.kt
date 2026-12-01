package com.saimum.callmanager.recording

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Low-power mode's one small always-present piece.
 *
 * It is an accessibility service in name only: it subscribes to no
 * accessibility events and cannot read window content (see
 * res/xml/call_listener_accessibility_config.xml). It exists because Android
 * keeps an enabled accessibility service alive on its own — no foreground
 * service, no notification — and treats it as a legitimate background
 * component, so a recording started from here can still open the microphone.
 *
 * While [RecordingSettings.lowPowerMode] is on it keeps a [CallStateTracker]
 * registered (one phone-state callback, nothing polled). When a call rings or
 * is dialed it starts a short [CallRecordingService] session; that session
 * records the call and stops itself when the call is over. With low-power
 * mode off it holds no listener and does nothing at all.
 *
 * Preferences are cached from flows so the call-state callback can start the
 * session immediately, without waiting on a disk read.
 */
class CallListenerAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Unhandled error in the call listener", throwable)
        }
    )
    private var watchJobs = emptyList<Job>()

    private var tracker: CallStateTracker? = null

    @Volatile
    private var cachedPrefs: RecordingPreferences = RecordingPreferences()

    override fun onServiceConnected() {
        super.onServiceConnected()
        val settingsStore = RecordingServiceLocator.settingsStore
        val prefsStore = RecordingServiceLocator.preferencesStore
        if (settingsStore == null || prefsStore == null) {
            Log.w(TAG, "Recording stores aren't wired yet — the call listener stays idle")
            return
        }
        watchJobs = listOf(
            scope.launch { prefsStore.preferences.collect { cachedPrefs = it } },
            scope.launch {
                settingsStore.settings
                    .map { it.lowPowerMode }
                    .distinctUntilChanged()
                    .collect { enabled -> if (enabled) startListening() else stopListening() }
            }
        )
    }

    // No events are subscribed to; nothing to react to.
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        stopListening()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopListening()
        watchJobs.forEach { it.cancel() }
        scope.cancel()
        super.onDestroy()
    }

    @Synchronized
    private fun startListening() {
        if (tracker != null) return
        val newTracker = CallStateTracker(this)
        // Callbacks arrive on the main thread; the handler below is tiny.
        val started = newTracker.start(mainExecutor) { event -> onCallEvent(event) }
        if (started) {
            tracker = newTracker
        } else {
            Log.w(TAG, "Couldn't listen for calls — is the phone-state permission granted?")
        }
    }

    @Synchronized
    private fun stopListening() {
        tracker?.stop()
        tracker = null
    }

    private fun onCallEvent(event: CallEvent) {
        when (event) {
            // Start at ringing, not at answer: the session is then already
            // foreground (and Shizuku already connected) when the call connects.
            is CallEvent.Ringing -> startSessionIfWanted(CallDirection.INCOMING)
            // Outgoing calls go straight to Active; for incoming ones this
            // reaches an already-running session, which ignores it.
            is CallEvent.Active -> startSessionIfWanted(event.direction)
            // The session watches for the end of the call itself.
            is CallEvent.Idle -> Unit
        }
    }

    private fun startSessionIfWanted(direction: CallDirection) {
        // The always-on service already follows calls itself.
        if (CallRecordingService.isTrackingCalls) return

        val prefs = cachedPrefs
        if (!prefs.masterEnabled) return
        val directionEnabled = when (direction) {
            CallDirection.INCOMING -> prefs.incomingEnabled
            CallDirection.OUTGOING -> prefs.outgoingEnabled
        }
        if (!directionEnabled || !hasRequiredPermissions()) return

        if (!CallRecordingService.startSession(this, direction)) {
            Log.w(TAG, "Android refused to start the recording service for this call")
        }
    }

    private fun hasRequiredPermissions(): Boolean =
        listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE).all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }

    companion object {
        private const val TAG = "CallListenerA11y"

        /** True when the user has switched this accessibility service on in system settings. */
        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val ours = ComponentName(context, CallListenerAccessibilityService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == ours }
        }
    }
}
