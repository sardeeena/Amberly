package com.example.data.remote

import com.example.domain.AccessContext
import com.example.domain.AdminPermission
import com.example.domain.AuthSessionState
import com.example.domain.StaffRole
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.RefreshFailureCause
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

interface AuthRepository {
    val authState: StateFlow<AuthSessionState>
    suspend fun signIn(email: String, password: String): Result<AccessContext>
    suspend fun signUp(fullName: String, email: String, password: String): Result<String>
    suspend fun sendPasswordResetEmail(email: String): Result<String>
    suspend fun updatePassword(newPassword: String): Result<AccessContext>
    suspend fun resendVerificationEmail(email: String): Result<String>
    suspend fun signOut()
    suspend fun refreshSession(): Result<AccessContext>
    suspend fun refreshAccessContext(): Result<AccessContext>
    suspend fun retryInitialization()
    fun onDeepLinkReceived(kind: SupabaseDeepLinks.LinkKind)
    fun clearError()
}

class SupabaseAuthRepository(
    private val client: SupabaseClient?,
) : AuthRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _authState = MutableStateFlow<AuthSessionState>(
        if (client == null) AuthSessionState.UnconfiguredOffline else AuthSessionState.Loading,
    )
    override val authState: StateFlow<AuthSessionState> = _authState.asStateFlow()

    @Volatile
    private var pendingPasswordRecovery: Boolean = false

    init {
        if (client != null) {
            scope.launch {
                client.auth.sessionStatus.collect { status ->
                    when (status) {
                        is SessionStatus.Authenticated -> {
                            if (pendingPasswordRecovery) {
                                val email = status.session.user?.email.orEmpty()
                                _authState.value = AuthSessionState.PasswordRecovery(email)
                            } else {
                                runCatching { loadServerAccessContext(client) }
                                    .onSuccess { _authState.value = AuthSessionState.Authenticated(it) }
                                    .onFailure { err ->
                                        val mapped = AuthErrorMapper.map(err)
                                        _authState.value = AuthSessionState.Error(
                                            message = mapped.message,
                                            isNetworkError = mapped.isNetworkError,
                                        )
                                    }
                            }
                        }
                        is SessionStatus.NotAuthenticated -> {
                            pendingPasswordRecovery = false
                            _authState.value = AuthSessionState.SignedOut
                        }
                        is SessionStatus.Initializing -> {
                            _authState.value = AuthSessionState.Loading
                        }
                        is SessionStatus.RefreshFailure -> {
                            val message = when (status.cause) {
                                is RefreshFailureCause.NetworkError ->
                                    "Could not refresh your session while offline. Retry when connected."
                                is RefreshFailureCause.InternalServerError ->
                                    "Session refresh failed due to a temporary server issue."
                            }
                            _authState.value = AuthSessionState.Error(
                                message = message,
                                isNetworkError = status.cause is RefreshFailureCause.NetworkError,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDeepLinkReceived(kind: SupabaseDeepLinks.LinkKind) {
        when (kind) {
            SupabaseDeepLinks.LinkKind.PASSWORD_RECOVERY -> {
                pendingPasswordRecovery = true
                val currentEmail = client?.auth?.currentUserOrNull()?.email.orEmpty()
                _authState.value = AuthSessionState.PasswordRecovery(currentEmail)
            }
            SupabaseDeepLinks.LinkKind.EMAIL_VERIFICATION -> {
                scope.launch { refreshAccessContext() }
            }
            SupabaseDeepLinks.LinkKind.UNRECOGNIZED -> Unit
        }
    }

    fun onDeepLinkFailed(error: Throwable?) {
        pendingPasswordRecovery = false
        val mapped = AuthErrorMapper.map(error)
        _authState.value = AuthSessionState.Error(
            message = mapped.message,
            isNetworkError = mapped.isNetworkError,
        )
    }

    override fun clearError() {
        if (_authState.value is AuthSessionState.Error) {
            _authState.value = if (client == null) AuthSessionState.UnconfiguredOffline else AuthSessionState.SignedOut
        }
    }

    override suspend fun retryInitialization() {
        val sb = client ?: run {
            _authState.value = AuthSessionState.UnconfiguredOffline
            return
        }
        _authState.value = AuthSessionState.Loading
        val session = sb.auth.currentSessionOrNull()
        if (session == null) {
            _authState.value = AuthSessionState.SignedOut
            return
        }
        runCatching {
            sb.auth.refreshCurrentSession()
            loadServerAccessContext(sb)
        }.onSuccess { access ->
            _authState.value = AuthSessionState.Authenticated(access)
        }.onFailure { err ->
            val mapped = AuthErrorMapper.map(err)
            if (mapped.isNetworkError) {
                _authState.value = AuthSessionState.Error(
                    message = mapped.message,
                    isNetworkError = true,
                )
            } else {
                // Expired or revoked session — clear locally and return to Sign In.
                runCatching { sb.auth.signOut() }
                pendingPasswordRecovery = false
                _authState.value = AuthSessionState.SignedOut
            }
        }
    }

    override suspend fun signIn(email: String, password: String): Result<AccessContext> {
        val sb = client ?: return Result.failure(unconfiguredError())
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
        }
        _authState.value = AuthSessionState.Loading
        return runCatching {
            pendingPasswordRecovery = false
            sb.auth.signInWith(Email) {
                this.email = trimmedEmail
                this.password = password
            }
            val access = loadServerAccessContext(sb)
            _authState.value = AuthSessionState.Authenticated(access)
            access
        }.recoverCatching { err ->
            val mapped = AuthErrorMapper.map(err)
            _authState.value = AuthSessionState.Error(mapped.message, mapped.isNetworkError)
            throw IllegalStateException(mapped.message, err)
        }
    }

    override suspend fun signUp(fullName: String, email: String, password: String): Result<String> {
        val sb = client ?: return Result.failure(unconfiguredError())
        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim()
        if (trimmedName.length < 2) {
            return Result.failure(IllegalArgumentException("Enter your full name."))
        }
        if (!isValidEmail(trimmedEmail)) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        if (password.length < 8) {
            return Result.failure(IllegalArgumentException("Use a password with at least 8 characters."))
        }
        return runCatching {
            val result = sb.auth.signUpWith(
                provider = Email,
                redirectUrl = SupabaseDeepLinks.VERIFY_EMAIL_URL,
            ) {
                this.email = trimmedEmail
                this.password = password
                data = buildJsonObject {
                    put("full_name", trimmedName)
                }
            }
            // Supabase returns an obfuscated empty identities list for duplicate emails when confirmations are enabled.
            if (result != null && result.identities.isNullOrEmpty()) {
                throw IllegalStateException("An account with this email already exists. Try signing in or resetting your password.")
            }
            if (sb.auth.currentSessionOrNull() != null) {
                val access = loadServerAccessContext(sb)
                _authState.value = AuthSessionState.Authenticated(access)
                "Account created and signed in as ${access.fullName}."
            } else {
                "Account created. Open the verification link sent to $trimmedEmail to activate your account."
            }
        }.recoverCatching { err ->
            throw IllegalStateException(AuthErrorMapper.map(err).message, err)
        }
    }

    override suspend fun sendPasswordResetEmail(email: String): Result<String> {
        val sb = client ?: return Result.failure(unconfiguredError())
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        return runCatching {
            sb.auth.resetPasswordForEmail(
                email = trimmedEmail,
                redirectUrl = SupabaseDeepLinks.RESET_PASSWORD_URL,
            )
            "If an account exists for $trimmedEmail, a password reset link has been sent."
        }.recoverCatching { err ->
            throw IllegalStateException(AuthErrorMapper.map(err).message, err)
        }
    }

    override suspend fun updatePassword(newPassword: String): Result<AccessContext> {
        val sb = client ?: return Result.failure(unconfiguredError())
        if (newPassword.length < 8) {
            return Result.failure(IllegalArgumentException("Use a new password with at least 8 characters."))
        }
        return runCatching {
            sb.auth.updateUser {
                password = newPassword
            }
            pendingPasswordRecovery = false
            val access = loadServerAccessContext(sb)
            _authState.value = AuthSessionState.Authenticated(access)
            access
        }.recoverCatching { err ->
            throw IllegalStateException(AuthErrorMapper.map(err).message, err)
        }
    }

    override suspend fun resendVerificationEmail(email: String): Result<String> {
        val sb = client ?: return Result.failure(unconfiguredError())
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        return runCatching {
            sb.auth.resendEmail(
                type = OtpType.Email.SIGNUP,
                email = trimmedEmail,
            )
            "Verification email resent to $trimmedEmail. Check your inbox and spam folder."
        }.recoverCatching { err ->
            throw IllegalStateException(AuthErrorMapper.map(err).message, err)
        }
    }

    override suspend fun signOut() {
        val sb = client ?: run {
            _authState.value = AuthSessionState.UnconfiguredOffline
            return
        }
        pendingPasswordRecovery = false
        runCatching { sb.auth.signOut() }
        _authState.value = AuthSessionState.SignedOut
    }

    override suspend fun refreshSession(): Result<AccessContext> {
        val sb = client ?: return Result.failure(unconfiguredError())
        return runCatching {
            sb.auth.refreshCurrentSession()
            val access = loadServerAccessContext(sb)
            _authState.value = AuthSessionState.Authenticated(access)
            access
        }.recoverCatching { err ->
            val mapped = AuthErrorMapper.map(err)
            _authState.value = AuthSessionState.Error(mapped.message, mapped.isNetworkError)
            throw IllegalStateException(mapped.message, err)
        }
    }

    override suspend fun refreshAccessContext(): Result<AccessContext> {
        val sb = client ?: return Result.failure(unconfiguredError())
        return runCatching {
            val access = loadServerAccessContext(sb)
            _authState.value = AuthSessionState.Authenticated(access)
            access
        }
    }

    private suspend fun loadServerAccessContext(sb: SupabaseClient): AccessContext {
        val sessionUser = sb.auth.currentUserOrNull()
            ?: error("No active Supabase session.")
        val dto = sb.postgrest.rpc("get_my_access_context").decodeAs<AccessContextDto>()
        val profile = runCatching {
            sb.postgrest.from("profiles")
                .select { filter { eq("id", sessionUser.id) } }
                .decodeSingleOrNull<ProfileDto>()
        }.getOrNull()

        return AccessContext(
            userId = dto.userId,
            email = profile?.email ?: sessionUser.email.orEmpty(),
            fullName = profile?.fullName ?: sessionUser.email?.substringBefore("@").orEmpty(),
            isStaff = dto.isStaff,
            roles = dto.roles.mapNotNull { StaffRole.fromCode(it) }.toSet(),
            permissions = dto.permissions.mapNotNull { AdminPermission.fromCode(it) }.toSet(),
        )
    }

    private fun isValidEmail(email: String): Boolean =
        email.length >= 5 && email.contains("@") && email.substringAfter("@").contains(".")

    private fun unconfiguredError() = IllegalStateException(
        "Supabase is not configured. Set SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets.",
    )
}
