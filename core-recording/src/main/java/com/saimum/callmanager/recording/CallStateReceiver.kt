package com.saimum.callmanager.recording

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Low-power mode entry point. Android delivers PHONE_STATE to this manifest
 * receiver and starts the app process for it if needed, so nothing has to
 * stay running between calls.
 *
 * - OFFHOOK (call answered / dialed): start [CallRecordingService] for this
 *   one call.
 * - IDLE (call over): tell that service to finish and stop itself.
 *
 * It stays out of the way whenever the always-on service is alive
 * ([CallRecordingService.isTrackingCalls]) or low-power mode is off, so the
 * two modes can never double-record a call.
 *
 * Direction comes from the state sequence (RINGING -> OFFHOOK = incoming,
 * IDLE -> OFFHOOK = outgoing), exactly as in [CallStateTracker]. The last
 * state is persisted because this process can be killed and recreated
 * between two broadcasts of the same call.
 */
class CallStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val state = when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_RINGING -> STATE_RINGING
            TelephonyManager.EXTRA_STATE_OFFHOOK -> STATE_OFFHOOK
            TelephonyManager.EXTRA_STATE_IDLE -> STATE_IDLE
            else -> return
        }

        val appContext = context.applicationContext
        val memory = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousState = memory.getInt(KEY_STATE, STATE_IDLE)
        val previousAt = memory.getLong(KEY_STATE_AT, 0L)
        val now = System.currentTimeMillis()

        // Many devices send every state change twice — ignore the repeat.
        if (state == previousState) return
        memory.edit().putInt(KEY_STATE, state).putLong(KEY_STATE_AT, now).apply()

        // A RINGING state older than this is stale (its IDLE was never seen),
        // so a new OFFHOOK after it is an outgoing call, not an answered one.
        val wasRinging = previousState == STATE_RINGING && now - previousAt < RINGING_STALE_MILLIS

        val pending = goAsync()
        CoroutineScope(Dispatchers.Default + exceptionHandler).launch {
            try {
                handle(appContext, state, wasRinging)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(context: Context, state: Int, wasRinging: Boolean) {
        // The always-on service tracks calls itself.
        if (CallRecordingService.isTrackingCalls) return

        val settings = RecordingServiceLocator.settingsStore?.settings?.first() ?: return
        if (!settings.lowPowerMode) return
        val prefs = RecordingServiceLocator.preferencesStore?.preferences?.first() ?: return
        if (!prefs.masterEnabled) return

        when (state) {
            STATE_OFFHOOK -> {
                val direction = if (wasRinging) CallDirection.INCOMING else CallDirection.OUTGOING
                val directionEnabled = when (direction) {
                    CallDirection.INCOMING -> prefs.incomingEnabled
                    CallDirection.OUTGOING -> prefs.outgoingEnabled
                }
                if (!directionEnabled || !hasRequiredPermissions(context)) return
                if (!CallRecordingService.beginCallRecording(context, direction)) {
                    Log.w(TAG, "Android refused to start the recording service from the background")
                }
            }
            STATE_IDLE -> CallRecordingService.endCallRecording(context)
            else -> Unit // RINGING: nothing to do yet — the app process is simply warming up
        }
    }

    private fun hasRequiredPermissions(context: Context): Boolean =
        listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE).all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled error while handling a call-state broadcast", throwable)
    }

    private companion object {
        const val TAG = "CallStateReceiver"
        const val PREFS_NAME = "call_state_receiver"
        const val KEY_STATE = "last_state"
        const val KEY_STATE_AT = "last_state_at"
        const val RINGING_STALE_MILLIS = 2 * 60 * 1000L

        const val STATE_IDLE = 0
        const val STATE_RINGING = 1
        const val STATE_OFFHOOK = 2
    }
}
