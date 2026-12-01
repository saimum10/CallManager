package com.saimum.callmanager.recording

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Low-power mode wake-up. While this app holds the call-screening role,
 * Android binds this service for every incoming call and (Android 10+) every
 * outgoing one — nothing has to stay running between calls.
 *
 * It never blocks, silences or rejects a call: it always answers with an
 * empty [CallResponse] (call log and notifications untouched). Its only job
 * is to use this moment — while the system itself has us bound — to start a
 * recording session ([CallRecordingService.startSession]) that follows the
 * call through ring → answered → ended and then stops itself.
 *
 * The session is started BEFORE answering Telecom, because right after the
 * response the system unbinds us and the app drops to the background, where
 * Android is much stricter about starting a foreground service.
 *
 * It stays out of the way when low-power mode is off or the always-on
 * service is already watching calls.
 */
class CallWakeScreeningService : CallScreeningService() {

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Unhandled error while screening a call", throwable)
        }
    )

    override fun onScreenCall(callDetails: Call.Details) {
        scope.launch {
            try {
                maybeStartSession(callDetails)
            } finally {
                // Always let the call through, exactly as it would have been.
                respondToCall(callDetails, CallResponse.Builder().build())
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun maybeStartSession(callDetails: Call.Details) {
        // The always-on service already follows calls itself.
        if (CallRecordingService.isTrackingCalls) return

        val settings = RecordingServiceLocator.settingsStore?.settings?.first() ?: return
        if (!settings.lowPowerMode) return
        val prefs = RecordingServiceLocator.preferencesStore?.preferences?.first() ?: return
        if (!prefs.masterEnabled) return

        val direction = when (callDetails.callDirection) {
            Call.Details.DIRECTION_INCOMING -> CallDirection.INCOMING
            Call.Details.DIRECTION_OUTGOING -> CallDirection.OUTGOING
            else -> null // unknown: the session works the direction out from the call-state sequence
        }
        val directionEnabled = when (direction) {
            CallDirection.INCOMING -> prefs.incomingEnabled
            CallDirection.OUTGOING -> prefs.outgoingEnabled
            null -> prefs.incomingEnabled || prefs.outgoingEnabled
        }
        if (!directionEnabled || !hasRequiredPermissions(this)) return

        if (!CallRecordingService.startSession(this, direction)) {
            Log.w(TAG, "Android refused to start the recording service for this call")
        }
    }

    private fun hasRequiredPermissions(context: Context): Boolean =
        listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE).all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    private companion object {
        const val TAG = "CallWakeScreening"
    }
}
