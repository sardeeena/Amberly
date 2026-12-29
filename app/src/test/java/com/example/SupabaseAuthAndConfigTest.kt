package com.example

import com.example.data.remote.AuthErrorMapper
import com.example.data.remote.SupabaseAuthRepository
import com.example.data.remote.SupabaseConfig
import com.example.data.remote.SupabaseDeepLinks
import com.example.domain.AuthSessionState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class SupabaseAuthAndConfigTest {

    @Test
    fun `isValidSupabaseUrl accepts valid https project urls and rejects placeholders`() {
        assertTrue(SupabaseConfig.isValidSupabaseUrl("https://abc123def.supabase.co"))
        assertFalse(SupabaseConfig.isValidSupabaseUrl(""))
        assertFalse(SupabaseConfig.isValidSupabaseUrl("http://abc123def.supabase.co"))
        assertFalse(SupabaseConfig.isValidSupabaseUrl("MY_SUPABASE_URL"))
        assertFalse(SupabaseConfig.isValidSupabaseUrl("https://placeholder.supabase.co"))
        assertFalse(SupabaseConfig.isValidSupabaseUrl("https://a.b"))
    }

    @Test
    fun `isValidPublishableKey accepts sb_publishable keys and rejects secret or legacy keys`() {
        assertTrue(SupabaseConfig.isValidPublishableKey("sb_publishable_1234567890abcdef"))
        assertTrue(SupabaseConfig.isValidPublishableKey("  sb_publishable_1234567890abcdef  "))
        assertFalse(SupabaseConfig.isValidPublishableKey(""))
        assertFalse(SupabaseConfig.isValidPublishableKey("MY_SUPABASE_PUBLISHABLE_KEY"))
        assertFalse(SupabaseConfig.isValidPublishableKey("sb_publishable_short"))
        assertFalse(SupabaseConfig.isValidPublishableKey("sb_secret_1234567890abcdef1234"))
        assertFalse(SupabaseConfig.isValidPublishableKey("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.service_role"))
        assertFalse(SupabaseConfig.isValidPublishableKey("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.anon"))
    }

    @Test
    fun `deep link classifier accepts only amberly auth reset and verify paths`() {
        assertEquals(
            SupabaseDeepLinks.LinkKind.PASSWORD_RECOVERY,
            SupabaseDeepLinks.classify("amberly", "auth", "/reset-password"),
        )
        assertEquals(
            SupabaseDeepLinks.LinkKind.PASSWORD_RECOVERY,
            SupabaseDeepLinks.classify("AMBERLY", "AUTH", "/reset-password/callback"),
        )
        assertEquals(
            SupabaseDeepLinks.LinkKind.EMAIL_VERIFICATION,
            SupabaseDeepLinks.classify("amberly", "auth", "/verify"),
        )
        assertEquals(
            SupabaseDeepLinks.LinkKind.UNRECOGNIZED,
            SupabaseDeepLinks.classify("https", "auth", "/reset-password"),
        )
        assertEquals(
            SupabaseDeepLinks.LinkKind.UNRECOGNIZED,
            SupabaseDeepLinks.classify("amberly", "other", "/reset-password"),
        )
        assertEquals(
            SupabaseDeepLinks.LinkKind.UNRECOGNIZED,
            SupabaseDeepLinks.classify("amberly", "auth", "/unknown"),
        )
        assertEquals(
            SupabaseDeepLinks.LinkKind.UNRECOGNIZED,
            SupabaseDeepLinks.classify(null, null, null),
        )
    }

    @Test
    fun `auth error mapper maps credentials, verification, duplicate, rate limit, weak password, expiry, and network errors`() {
        val invalid = AuthErrorMapper.map(IllegalStateException("Invalid login credentials"))
        assertTrue(invalid.message.contains("Incorrect email or password"))
        assertFalse(invalid.isNetworkError)

        val unconfirmed = AuthErrorMapper.map(IllegalStateException("email_not_confirmed"))
        assertTrue(unconfirmed.suggestsEmailVerification)
        assertTrue(unconfirmed.message.contains("verify your email"))

        val duplicate = AuthErrorMapper.map(IllegalStateException("User already registered"))
        assertTrue(duplicate.message.contains("already exists"))

        val rateLimited = AuthErrorMapper.map(IllegalStateException("over_email_send_rate_limit"))
        assertTrue(rateLimited.message.contains("Too many requests"))

        val weak = AuthErrorMapper.map(IllegalStateException("Password should be at least 6 characters"))
        assertTrue(weak.message.contains("stronger password"))

        val expired = AuthErrorMapper.map(IllegalStateException("otp_expired"))
        assertTrue(expired.message.contains("expired"))

        val dnsFailure = AuthErrorMapper.map(UnknownHostException("offline"))
        assertTrue(dnsFailure.isNetworkError)

        val timeout = AuthErrorMapper.map(SocketTimeoutException("timeout"))
        assertTrue(timeout.isNetworkError)

        val fallback = AuthErrorMapper.map(null)
        assertTrue(fallback.message.contains("Authentication request failed"))
    }

    @Test
    fun `unconfigured auth repository reports offline state and never simulates success`() = runTest {
        val repo = SupabaseAuthRepository(client = null)
        assertEquals(AuthSessionState.UnconfiguredOffline, repo.authState.value)

        assertTrue(repo.signIn("user@example.com", "password123").isFailure)
        assertTrue(repo.signUp("Test User", "user@example.com", "password123").isFailure)
        assertTrue(repo.sendPasswordResetEmail("user@example.com").isFailure)
        assertTrue(repo.updatePassword("newpassword123").isFailure)
        assertTrue(repo.resendVerificationEmail("user@example.com").isFailure)
        assertTrue(repo.refreshSession().isFailure)
        assertTrue(repo.refreshAccessContext().isFailure)

        repo.signOut()
        assertEquals(AuthSessionState.UnconfiguredOffline, repo.authState.value)
    }

    @Test
    fun `password recovery deep link transitions auth state to PasswordRecovery`() {
        val repo = SupabaseAuthRepository(client = null)
        repo.onDeepLinkReceived(SupabaseDeepLinks.LinkKind.PASSWORD_RECOVERY)
        assertTrue(repo.authState.value is AuthSessionState.PasswordRecovery)
    }
}
