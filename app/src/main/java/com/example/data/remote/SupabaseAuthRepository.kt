package com.example.data.remote

import com.example.domain.AccessContext
import com.example.domain.AdminPermission
import com.example.domain.AuthSessionState
import com.example.domain.StaffRole
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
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
    suspend fun signOut()
    suspend fun refreshAccessContext(): Result<AccessContext>
}

class SupabaseAuthRepository(
    private val client: SupabaseClient?,
) : AuthRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _authState = MutableStateFlow<AuthSessionState>(
        if (client == null) AuthSessionState.UnconfiguredOffline else AuthSessionState.SignedOut,
    )
    override val authState: StateFlow<AuthSessionState> = _authState.asStateFlow()

    init {
        if (client != null) {
            scope.launch {
                client.auth.sessionStatus.collect { status ->
                    when (status) {
                        is SessionStatus.Authenticated -> {
                            runCatching { loadServerAccessContext(client) }
                                .onSuccess { _authState.value = AuthSessionState.Authenticated(it) }
                                .onFailure { err ->
                                    _authState.value = AuthSessionState.Error(
                                        err.message ?: "Unable to verify account permissions.",
                                    )
                                }
                        }
                        is SessionStatus.NotAuthenticated -> _authState.value = AuthSessionState.SignedOut
                        is SessionStatus.Initializing -> _authState.value = AuthSessionState.Loading
                        is SessionStatus.RefreshFailure -> _authState.value = AuthSessionState.SignedOut
                    }
                }
            }
        }
    }

    override suspend fun signIn(email: String, password: String): Result<AccessContext> {
        val sb = client ?: return Result.failure(
            IllegalStateException("Supabase is not configured. Set SUPABASE_URL and SUPABASE_ANON_KEY in Secrets."),
        )
        val trimmedEmail = email.trim()
        if (trimmedEmail.isBlank() || !trimmedEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
        }
        _authState.value = AuthSessionState.Loading
        return runCatching {
            sb.auth.signInWith(Email) {
                this.email = trimmedEmail
                this.password = password
            }
            val access = loadServerAccessContext(sb)
            _authState.value = AuthSessionState.Authenticated(access)
            access
        }.onFailure { err ->
            _authState.value = AuthSessionState.Error(err.message ?: "Sign-in failed.")
        }
    }

    override suspend fun signUp(fullName: String, email: String, password: String): Result<String> {
        val sb = client ?: return Result.failure(
            IllegalStateException("Supabase is not configured. Set SUPABASE_URL and SUPABASE_ANON_KEY in Secrets."),
        )
        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim()
        if (trimmedName.length < 2) {
            return Result.failure(IllegalArgumentException("Enter your full name."))
        }
        if (!trimmedEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        if (password.length < 8) {
            return Result.failure(IllegalArgumentException("Use a password with at least 8 characters."))
        }
        return runCatching {
            sb.auth.signUpWith(Email) {
                this.email = trimmedEmail
                this.password = password
                data = buildJsonObject {
                    put("full_name", trimmedName)
                }
            }
            "Account created. If email confirmation is enabled, check your inbox before signing in."
        }
    }

    override suspend fun signOut() {
        val sb = client ?: run {
            _authState.value = AuthSessionState.UnconfiguredOffline
            return
        }
        runCatching { sb.auth.signOut() }
        _authState.value = AuthSessionState.SignedOut
    }

    override suspend fun refreshAccessContext(): Result<AccessContext> {
        val sb = client ?: return Result.failure(IllegalStateException("Supabase is not configured."))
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
}
