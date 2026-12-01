package com.saimum.callmanager.recording

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent

/**
 * Helper for the call-screening role ("Caller ID & spam app" in system
 * settings). Low-power mode only works while this app holds it: that is what
 * makes Android bind [CallWakeScreeningService] for every call. minSdk is 29,
 * where [RoleManager] and the role exist.
 */
object CallScreeningRole {

    private fun manager(context: Context): RoleManager? =
        context.getSystemService(RoleManager::class.java)

    fun isSupported(context: Context): Boolean =
        manager(context)?.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) == true

    fun isHeld(context: Context): Boolean =
        manager(context)?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true

    /** The system dialog asking the user to make this app the call-screening app, or null if the role isn't available. */
    fun createRequestIntent(context: Context): Intent? {
        val roleManager = manager(context) ?: return null
        if (!roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) return null
        return roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
    }
}
