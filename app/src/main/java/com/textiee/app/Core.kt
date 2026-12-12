package com.textiee.app

import android.content.Context
import com.textiee.app.crypto.CryptoManager
import com.textiee.app.data.LocalStore
import com.textiee.app.data.SupabaseApi

object Core {
    lateinit var appContext: Context
        private set
    lateinit var api: SupabaseApi
        private set
    lateinit var crypto: CryptoManager
        private set
    lateinit var prefs: com.textiee.app.data.LocalPrefs
        private set

    fun init(context: Context) {
        if (::api.isInitialized) return
        appContext = context.applicationContext
        api = SupabaseApi(
            baseUrl = context.getString(R.string.supabase_url),
            publishableKey = context.getString(R.string.supabase_publishable_key),
        )
        crypto = CryptoManager(appContext)
        prefs = com.textiee.app.data.LocalPrefs(appContext)
    }

    fun storeFor(userId: String): LocalStore = LocalStore(appContext, userId, crypto)
}
