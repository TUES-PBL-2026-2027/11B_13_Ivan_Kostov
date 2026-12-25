package com.wakalrm.android.data

import android.content.Context

class SessionStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER_URL, DEFAULT_EMULATOR_URL) ?: DEFAULT_EMULATOR_URL
        set(value) {
            prefs.edit().putString(KEY_SERVER_URL, normalizeServerUrl(value)).apply()
        }

    var accessToken: String?
        get() = prefs.getString(KEY_ACCESS_TOKEN, null)
        set(value) {
            prefs.edit().putString(KEY_ACCESS_TOKEN, value).apply()
        }

    var userId: String?
        get() = prefs.getString(KEY_USER_ID, null)
        set(value) {
            prefs.edit().putString(KEY_USER_ID, value).apply()
        }

    var username: String?
        get() = prefs.getString(KEY_USERNAME, null)
        set(value) {
            prefs.edit().putString(KEY_USERNAME, value).apply()
        }

    var email: String?
        get() = prefs.getString(KEY_EMAIL, null)
        set(value) {
            prefs.edit().putString(KEY_EMAIL, value).apply()
        }

    var selectedGroupId: String?
        get() = prefs.getString(KEY_SELECTED_GROUP_ID, null)
        set(value) {
            prefs.edit().putString(KEY_SELECTED_GROUP_ID, value).apply()
        }

    var phoneNumber: String?
        get() = prefs.getString(KEY_PHONE_NUMBER, null)
        set(value) {
            prefs.edit().putString(KEY_PHONE_NUMBER, value).apply()
        }

    var allowEmergencyCalls: Boolean
        get() = prefs.getBoolean(KEY_ALLOW_EMERGENCY_CALLS, false)
        set(value) {
            prefs.edit().putBoolean(KEY_ALLOW_EMERGENCY_CALLS, value).apply()
        }

    fun saveAuth(auth: AuthResponse) {
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, auth.accessToken)
            .putString(KEY_USER_ID, auth.user.id)
            .putString(KEY_USERNAME, auth.user.username)
            .putString(KEY_EMAIL, auth.user.email)
            .putString(KEY_PHONE_NUMBER, auth.user.phoneNumber)
            .putBoolean(KEY_ALLOW_EMERGENCY_CALLS, auth.user.allowEmergencyCalls)
            .apply()
    }

    fun saveProfile(profile: UserProfile) {
        prefs.edit()
            .putString(KEY_USERNAME, profile.username)
            .putString(KEY_EMAIL, profile.email)
            .putString(KEY_PHONE_NUMBER, profile.phoneNumber)
            .putBoolean(KEY_ALLOW_EMERGENCY_CALLS, profile.allowEmergencyCalls)
            .apply()
    }

    fun clearAuth() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USERNAME)
            .remove(KEY_EMAIL)
            .remove(KEY_SELECTED_GROUP_ID)
            .remove(KEY_PHONE_NUMBER)
            .remove(KEY_ALLOW_EMERGENCY_CALLS)
            .apply()
    }

    fun hasSession(): Boolean = !accessToken.isNullOrBlank() && !userId.isNullOrBlank()

    companion object {
        const val DEFAULT_EMULATOR_URL = "http://10.0.2.2:8080"
        const val DEFAULT_USB_URL = "http://localhost:8080"

        private const val PREFS_NAME = "wakalrm_session"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USERNAME = "username"
        private const val KEY_EMAIL = "email"
        private const val KEY_SELECTED_GROUP_ID = "selected_group_id"
        private const val KEY_PHONE_NUMBER = "phone_number"
        private const val KEY_ALLOW_EMERGENCY_CALLS = "allow_emergency_calls"

        fun normalizeServerUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return DEFAULT_EMULATOR_URL
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
        }
    }
}
