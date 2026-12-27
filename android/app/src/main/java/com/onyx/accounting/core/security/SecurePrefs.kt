package com.onyx.accounting.core.security

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.onyx.accounting.BuildConfig
import java.util.UUID

class SecurePrefs(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "onyx_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var accessToken: String?
        get() = prefs.getString("access_token", null)
        set(value) { prefs.edit().putString("access_token", value).apply() }

    var refreshToken: String?
        get() = prefs.getString("refresh_token", null)
        set(value) { prefs.edit().putString("refresh_token", value).apply() }

    var userFullName: String
        get() = prefs.getString("user_full_name", "") ?: ""
        set(value) { prefs.edit().putString("user_full_name", value).apply() }

    var userRoleTitle: String
        get() = prefs.getString("user_role_title", "") ?: ""
        set(value) { prefs.edit().putString("user_role_title", value).apply() }

    var serverUrl: String
        get() = prefs.getString("server_url", BuildConfig.DEFAULT_SERVER_URL) ?: BuildConfig.DEFAULT_SERVER_URL
        set(value) { prefs.edit().putString("server_url", value.trimEnd('/')).apply() }

    var lastSyncSeq: Long
        get() = prefs.getLong("last_sync_seq", 0L)
        set(value) { prefs.edit().putLong("last_sync_seq", value).apply() }

    val deviceUuid: String
        get() {
            val existing = prefs.getString("device_uuid", null)
            if (existing != null) return existing
            val generated = "and-${UUID.randomUUID()}"
            prefs.edit().putString("device_uuid", generated).apply()
            return generated
        }

    fun clearSession() {
        prefs.edit()
            .remove("access_token")
            .remove("refresh_token")
            .remove("user_full_name")
            .remove("user_role_title")
            .apply()
    }
}
