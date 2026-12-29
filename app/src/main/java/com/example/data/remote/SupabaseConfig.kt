package com.example.data.remote

import com.example.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import io.ktor.client.engine.okhttp.OkHttp

/**
 * Auth deep-link targets registered in AndroidManifest.xml and Supabase Auth URL Configuration.
 */
object SupabaseDeepLinks {
    const val SCHEME = "amberly"
    const val HOST = "auth"
    const val RESET_PASSWORD_PATH = "/reset-password"
    const val VERIFY_EMAIL_PATH = "/verify"

    const val RESET_PASSWORD_URL = "$SCHEME://$HOST$RESET_PASSWORD_PATH"
    const val VERIFY_EMAIL_URL = "$SCHEME://$HOST$VERIFY_EMAIL_PATH"

    enum class LinkKind {
        PASSWORD_RECOVERY,
        EMAIL_VERIFICATION,
        UNRECOGNIZED,
    }

    /**
     * Strictly validates scheme, host, and path prefix before handling any incoming URI.
     */
    fun classify(scheme: String?, host: String?, path: String?): LinkKind {
        if (!scheme.equals(SCHEME, ignoreCase = true) || !host.equals(HOST, ignoreCase = true)) {
            return LinkKind.UNRECOGNIZED
        }
        val normalizedPath = path.orEmpty()
        return when {
            normalizedPath.startsWith(RESET_PASSWORD_PATH) -> LinkKind.PASSWORD_RECOVERY
            normalizedPath.startsWith(VERIFY_EMAIL_PATH) -> LinkKind.EMAIL_VERIFICATION
            else -> LinkKind.UNRECOGNIZED
        }
    }
}

/**
 * Reads modern Supabase configuration strictly from BuildConfig (populated via .env / AI Studio Secrets).
 * Uses ONLY the modern `sb_publishable_...` key — NEVER embed `sb_secret_...` or legacy service-role keys.
 */
object SupabaseConfig {
    val url: String
        get() = BuildConfig.SUPABASE_URL.trim()

    val publishableKey: String
        get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim()

    val isConfigured: Boolean
        get() = isValidSupabaseUrl(url) && isValidPublishableKey(publishableKey)

    internal fun isValidSupabaseUrl(candidate: String): Boolean =
        candidate.startsWith("https://") &&
            candidate.length > "https://a.b".length &&
            !candidate.startsWith("MY_") &&
            !candidate.contains("placeholder", ignoreCase = true)

    /**
     * Accepts only modern `sb_publishable_...` client keys.
     * Explicitly rejects blank values, placeholders, `sb_secret_...`, and legacy JWT service_role keys.
     */
    internal fun isValidPublishableKey(candidate: String): Boolean {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("MY_")) return false
        if (trimmed.startsWith("sb_secret_", ignoreCase = true)) return false
        if (trimmed.contains("service_role", ignoreCase = true)) return false
        return trimmed.startsWith("sb_publishable_") && trimmed.length >= 24
    }
}

/**
 * Lazy singleton wrapper for the Supabase Kotlin SDK (3.9.0).
 * Configures PKCE flow, deep-link routing, persistent session storage, and automatic token refresh.
 * Returns null cleanly when SUPABASE_URL / SUPABASE_PUBLISHABLE_KEY have not been supplied yet.
 */
object SupabaseClientProvider {
    @Volatile
    private var cachedClient: SupabaseClient? = null

    fun getOrNull(): SupabaseClient? {
        if (!SupabaseConfig.isConfigured) return null
        return cachedClient ?: synchronized(this) {
            cachedClient ?: createSupabaseClient(
                supabaseUrl = SupabaseConfig.url,
                supabaseKey = SupabaseConfig.publishableKey,
            ) {
                httpEngine = OkHttp.create()
                install(Auth) {
                    flowType = FlowType.PKCE
                    scheme = SupabaseDeepLinks.SCHEME
                    host = SupabaseDeepLinks.HOST
                    autoLoadFromStorage = true
                    alwaysAutoRefresh = true
                }
                install(Postgrest)
                install(Realtime)
                install(Storage)
            }.also { cachedClient = it }
        }
    }
}
