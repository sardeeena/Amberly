package com.example.data.remote

import java.net.UnknownHostException
import java.net.SocketTimeoutException

/**
 * Converts Supabase / network exceptions into clear, actionable user-facing messages
 * without leaking raw server internals or simulating success.
 */
object AuthErrorMapper {
    data class MappedError(
        val message: String,
        val isNetworkError: Boolean = false,
        val suggestsEmailVerification: Boolean = false,
    )

    fun map(throwable: Throwable?): MappedError {
        if (throwable == null) return MappedError("Authentication request failed. Please try again.")
        if (throwable is UnknownHostException || throwable is SocketTimeoutException) {
            return MappedError(
                message = "Unable to reach Supabase right now. Check your connection and try again.",
                isNetworkError = true,
            )
        }
        val raw = throwable.message.orEmpty()
        val lower = raw.lowercase()
        return when {
            lower.contains("invalid login credentials") || lower.contains("invalid_credentials") ->
                MappedError("Incorrect email or password. Please try again or reset your password.")
            lower.contains("email not confirmed") || lower.contains("email_not_confirmed") ->
                MappedError(
                    message = "Please verify your email address before signing in. You can resend the confirmation email below.",
                    suggestsEmailVerification = true,
                )
            lower.contains("already registered") || lower.contains("user already exists") || lower.contains("email_exists") ->
                MappedError("An account with this email already exists. Try signing in or resetting your password.")
            lower.contains("rate limit") || lower.contains("too many requests") || lower.contains("over_email_send_rate_limit") ->
                MappedError("Too many requests right now. Please wait a minute before trying again.")
            lower.contains("weak password") || lower.contains("password should be") ->
                MappedError("Please choose a stronger password (at least 8 characters with letters and numbers).")
            lower.contains("expired") || lower.contains("otp_expired") || lower.contains("invalid recovery") ->
                MappedError("This link has expired or was already used. Request a new email and try again.")
            lower.contains("unable to resolve host") || lower.contains("failed to connect") || lower.contains("timeout") ->
                MappedError(
                    message = "Network error while contacting Supabase. Please check your internet connection.",
                    isNetworkError = true,
                )
            raw.isNotBlank() -> MappedError(raw.lineSequence().first().take(180))
            else -> MappedError("Authentication request failed. Please try again.")
        }
    }
}
