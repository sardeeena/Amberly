package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.data.remote.AuthRepository
import com.example.data.remote.SupabaseDeepLinks
import com.example.domain.AccessContext
import com.example.domain.AuthSessionState
import com.example.ui.screens.AuthDialogMode
import com.example.ui.screens.PasswordRecoveryFormContent
import com.example.ui.screens.SupabaseAuthFormContent
import com.example.ui.theme.AmberlyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class AuthDialogUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `offline auth form shows publishable key guidance and disables submit`() {
        val repo = FakeAuthRepository()
        composeRule.setContent {
            AmberlyTheme {
                SupabaseAuthFormContent(
                    authRepository = repo,
                    mode = AuthDialogMode.SIGN_IN,
                    onModeChange = {},
                    isSubmitting = false,
                    onSubmittingChange = {},
                    onDismiss = {},
                    onSuccessMessage = {},
                    isConfiguredOverride = false,
                )
            }
        }
        composeRule.onNodeWithTag("auth_offline_banner").assertIsDisplayed()
        composeRule.onNodeWithText("SUPABASE_PUBLISHABLE_KEY", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("auth_submit_button").assertIsNotEnabled()
    }

    @Test
    fun `auth form switches between sign in, forgot password, verify email, and sign up`() {
        val repo = FakeAuthRepository()
        composeRule.setContent {
            AmberlyTheme {
                var mode by remember { mutableStateOf(AuthDialogMode.SIGN_IN) }
                var submitting by remember { mutableStateOf(false) }
                SupabaseAuthFormContent(
                    authRepository = repo,
                    mode = mode,
                    onModeChange = { mode = it },
                    isSubmitting = submitting,
                    onSubmittingChange = { submitting = it },
                    onDismiss = {},
                    onSuccessMessage = {},
                    isConfiguredOverride = true,
                )
            }
        }
        composeRule.onNodeWithText("Sign in").assertIsDisplayed()

        composeRule.onNodeWithTag("auth_forgot_button").performClick()
        composeRule.onNodeWithText("Send reset link").assertIsDisplayed()

        composeRule.onNodeWithTag("auth_switch_signin").performClick()
        composeRule.onNodeWithText("Sign in").assertIsDisplayed()

        composeRule.onNodeWithText("Verify email").performClick()
        composeRule.onNodeWithText("Resend confirmation email").assertIsDisplayed()

        composeRule.onNodeWithTag("auth_switch_signin").performClick()
        composeRule.onNodeWithTag("auth_switch_signup").performClick()
        composeRule.onNodeWithText("Create account").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_fullname_input").assertIsDisplayed()
    }

    @Test
    fun `password recovery form validates length and confirmation mismatch before calling backend`() {
        val repo = FakeAuthRepository()
        var completedMessage: String? = null
        composeRule.setContent {
            AmberlyTheme {
                var saving by remember { mutableStateOf(false) }
                PasswordRecoveryFormContent(
                    email = "user@example.com",
                    authRepository = repo,
                    isSaving = saving,
                    onSavingChange = { saving = it },
                    onCompleted = { completedMessage = it },
                )
            }
        }

        composeRule.onNodeWithTag("recovery_password_input").performTextInput("short")
        composeRule.onNodeWithTag("recovery_confirm_input").performTextInput("short")
        composeRule.onNodeWithTag("recovery_submit_button").performClick()
        composeRule.onNodeWithTag("recovery_error_text").assertIsDisplayed()
        composeRule.onNodeWithText("Password must be at least 8 characters.").assertIsDisplayed()
        assertEquals(0, repo.updatePasswordCalls)

        composeRule.onNodeWithTag("recovery_password_input").performTextInput("12345")
        composeRule.onNodeWithTag("recovery_confirm_input").performTextInput("99999")
        composeRule.onNodeWithTag("recovery_submit_button").performClick()
        composeRule.onNodeWithText("Passwords do not match.").assertIsDisplayed()
        assertEquals(0, repo.updatePasswordCalls)
        assertEquals(null, completedMessage)
    }

    private class FakeAuthRepository : AuthRepository {
        override val authState: StateFlow<AuthSessionState> = MutableStateFlow(AuthSessionState.SignedOut)
        var updatePasswordCalls: Int = 0

        override suspend fun signIn(email: String, password: String): Result<AccessContext> =
            Result.failure(IllegalStateException("Invalid login credentials"))

        override suspend fun signUp(fullName: String, email: String, password: String): Result<String> =
            Result.success("Verification sent")

        override suspend fun sendPasswordResetEmail(email: String): Result<String> =
            Result.success("Reset sent")

        override suspend fun updatePassword(newPassword: String): Result<AccessContext> {
            updatePasswordCalls++
            return Result.success(
                AccessContext(
                    userId = "u1",
                    email = "user@example.com",
                    fullName = "User",
                    isStaff = false,
                    roles = emptySet(),
                    permissions = emptySet(),
                ),
            )
        }

        override suspend fun resendVerificationEmail(email: String): Result<String> =
            Result.success("Resent")

        override suspend fun signOut() {}

        override suspend fun refreshSession(): Result<AccessContext> =
            Result.failure(IllegalStateException("No session"))

        override suspend fun refreshAccessContext(): Result<AccessContext> =
            Result.failure(IllegalStateException("No session"))

        override suspend fun retryInitialization() {}

        override fun onDeepLinkReceived(kind: SupabaseDeepLinks.LinkKind) {}

        override fun clearError() {}
    }
}
