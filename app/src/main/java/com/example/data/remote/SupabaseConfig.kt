package com.example.data.remote

import com.example.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import io.ktor.client.engine.okhttp.OkHttp

/**
 * Reads Supabase configuration strictly from BuildConfig (populated via .env / AI Studio Secrets).
 * Never hardcode URLs, anon keys, or service-role keys in source code.
 */
object SupabaseConfig {
    val url: String
        get() = BuildConfig.SUPABASE_URL.trim()

    val anonKey: String
        get() = BuildConfig.SUPABASE_ANON_KEY.trim()

    val isConfigured: Boolean
        get() = isValidSupabaseUrl(url) && anonKey.length >= 20 && !anonKey.startsWith("MY_")

    internal fun isValidSupabaseUrl(candidate: String): Boolean =
        candidate.startsWith("https://") &&
            candidate.length > "https://a.b".length &&
            !candidate.startsWith("MY_") &&
            !candidate.contains("placeholder", ignoreCase = true)
}

/**
 * Lazy singleton wrapper for the Supabase Kotlin SDK.
 * Returns null cleanly when SUPABASE_URL / SUPABASE_ANON_KEY have not been supplied yet,
 * allowing Amberly to continue working in Offline Local Cache Mode without crashing.
 */
object SupabaseClientProvider {
    @Volatile
    private var cachedClient: SupabaseClient? = null

    fun getOrNull(): SupabaseClient? {
        if (!SupabaseConfig.isConfigured) return null
        return cachedClient ?: synchronized(this) {
            cachedClient ?: createSupabaseClient(
                supabaseUrl = SupabaseConfig.url,
                supabaseKey = SupabaseConfig.anonKey,
            ) {
                httpEngine = OkHttp.create()
                install(Auth)
                install(Postgrest)
                install(Realtime)
                install(Storage)
            }.also { cachedClient = it }
        }
    }
}
