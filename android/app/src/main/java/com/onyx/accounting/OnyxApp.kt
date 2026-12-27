package com.onyx.accounting

import android.app.Application
import com.onyx.accounting.core.security.SecurePrefs
import com.onyx.accounting.data.local.OnyxDatabase
import com.onyx.accounting.data.remote.OnyxApiClient

class OnyxApp : Application() {
    lateinit var prefs: SecurePrefs
        private set
    lateinit var database: OnyxDatabase
        private set
    lateinit var apiClient: OnyxApiClient
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = SecurePrefs(this)
        database = OnyxDatabase.getInstance(this)
        apiClient = OnyxApiClient(prefs)
    }
}
