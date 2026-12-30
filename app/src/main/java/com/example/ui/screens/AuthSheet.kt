package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.remote.AuthRepository
import com.example.data.remote.SupabaseConfig
import com.example.ui.components.PrimaryButton
import com.example.ui.theme.AmberlyThemeDefaults
import kotlinx.coroutines.launch

enum class AuthDialogMode {
    SIGN_IN,
    SIGN_UP,
    RESET_PASSWORD,
    RESEND_VERIFICATION,
}

/**
 * Supabase Email/Password Authentication dialog shared by regular users and staff.
 * Supports sign-in, registration, password reset request, and email verification resend.
 * Staff roles are verified strictly on the Supabase backend after authentication.
 */
@Composable
fun SupabaseAuthDialog(
    authRepository: AuthRepository,
    onDismiss: () -> Unit,
    onSuccessMessage: (String) -> Unit,
    isConfiguredOverride: Boolean? = null,
    initialMode: AuthDialogMode = AuthDialogMode.SIGN_IN,
) {
    var mode by remember { mutableStateOf(initialMode) }
    var isSubmitting by remember { mutableStateOf(false) }

    val title = when (mode) {
        AuthDialogMode.SIGN_IN -> "Sign in to Amberly"
        AuthDialogMode.SIGN_UP -> "Create Amberly Account"
        AuthDialogMode.RESET_PASSWORD -> "Reset your password"
        AuthDialogMode.RESEND_VERIFICATION -> "Resend verification email"
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = if (mode == AuthDialogMode.RESET_PASSWORD) Icons.Outlined.LockReset else Icons.Outlined.Lock,
                contentDescription = "Account authentication",
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(text = title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            SupabaseAuthFormContent(
                authRepository = authRepository,
                mode = mode,
                onModeChange = { mode = it },
                isSubmitting = isSubmitting,
                onSubmittingChange = { isSubmitting = it },
                onDismiss = onDismiss,
                onSuccessMessage = onSuccessMessage,
                isConfiguredOverride = isConfiguredOverride,
            )
        },
        confirmButton = {
            TextButton(onClick = { if (!isSubmitting) onDismiss() }) { Text("Close") }
        },
    )
}

@Composable
internal fun SupabaseAuthFormContent(
    authRepository: AuthRepository,
    mode: AuthDialogMode,
    onModeChange: (AuthDialogMode) -> Unit,
    isSubmitting: Boolean,
    onSubmittingChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSuccessMessage: (String) -> Unit,
    isConfiguredOverride: Boolean? = null,
) {
    val ext = AmberlyThemeDefaults.colors
    val scope = rememberCoroutineScope()
    val isConfigured = isConfiguredOverride ?: SupabaseConfig.isConfigured
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var infoText by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!isConfigured) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ext.warningSoft,
                border = BorderStroke(1.dp, ext.warning.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_offline_banner"),
            ) {
                Text(
                    text = "Backend configuration required: add SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY (sb_publishable_...) in AI Studio Secrets to connect live authentication and the Admin Console.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.onWarningSoft,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (mode == AuthDialogMode.SIGN_UP) {
            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it; errorText = null },
                label = { Text("Full name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_fullname_input"),
            )
        }

        OutlinedTextField(
            value = email,
            onValueChange = { email = it; errorText = null; infoText = null },
            label = { Text("Email address") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("auth_email_input"),
        )

        if (mode == AuthDialogMode.SIGN_IN || mode == AuthDialogMode.SIGN_UP) {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; errorText = null },
                label = { Text(if (mode == AuthDialogMode.SIGN_UP) "Password (8+ chars)" else "Password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_password_input"),
            )
        }

        errorText?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = ext.error,
                modifier = Modifier.testTag("auth_error_text"),
            )
        }
        infoText?.let { msg ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ext.successSoft,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.onSuccessSoft,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        Spacer(Modifier.height(2.dp))
        PrimaryButton(
            text = when {
                isSubmitting -> "Please wait..."
                mode == AuthDialogMode.SIGN_IN -> "Sign in"
                mode == AuthDialogMode.SIGN_UP -> "Create account"
                mode == AuthDialogMode.RESET_PASSWORD -> "Send reset link"
                else -> "Resend confirmation email"
            },
            enabled = !isSubmitting && isConfigured,
            onClick = {
                onSubmittingChange(true)
                errorText = null
                infoText = null
                scope.launch {
                    when (mode) {
                        AuthDialogMode.SIGN_IN -> authRepository.signIn(email, password)
                            .onSuccess { access ->
                                val label = if (access.canAccessAdmin) access.primaryRoleLabel else access.fullName
                                onSuccessMessage("Signed in as $label")
                                onDismiss()
                            }
                            .onFailure { err -> errorText = err.message }

                        AuthDialogMode.SIGN_UP -> authRepository.signUp(fullName, email, password)
                            .onSuccess { msg -> infoText = msg }
                            .onFailure { err -> errorText = err.message }

                        AuthDialogMode.RESET_PASSWORD -> authRepository.sendPasswordResetEmail(email)
                            .onSuccess { msg -> infoText = msg }
                            .onFailure { err -> errorText = err.message }

                        AuthDialogMode.RESEND_VERIFICATION -> authRepository.resendVerificationEmail(email)
                            .onSuccess { msg -> infoText = msg }
                            .onFailure { err -> errorText = err.message }
                    }
                    onSubmittingChange(false)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            testTag = "auth_submit_button",
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(vertical = 4.dp))
            }
            when (mode) {
                AuthDialogMode.SIGN_IN -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = { onModeChange(AuthDialogMode.RESET_PASSWORD); errorText = null; infoText = null },
                            modifier = Modifier.testTag("auth_forgot_button"),
                        ) { Text("Forgot password?") }
                        TextButton(
                            onClick = { onModeChange(AuthDialogMode.RESEND_VERIFICATION); errorText = null; infoText = null },
                        ) { Text("Verify email") }
                    }
                    TextButton(
                        onClick = { onModeChange(AuthDialogMode.SIGN_UP); errorText = null; infoText = null },
                        modifier = Modifier.testTag("auth_switch_signup"),
                    ) { Text("Need an account? Sign up") }
                }
                else -> TextButton(
                    onClick = { onModeChange(AuthDialogMode.SIGN_IN); errorText = null; infoText = null },
                    modifier = Modifier.testTag("auth_switch_signin"),
                ) { Text("Back to sign in") }
            }
        }
    }
}

/**
 * Shown automatically when the user opens Amberly via a Supabase password recovery deep link.
 */
@Composable
fun PasswordRecoveryDialog(
    email: String,
    authRepository: AuthRepository,
    onCompleted: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var isSaving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onCancel() },
        containerColor = MaterialTheme.colorScheme.surface,
        icon = { Icon(Icons.Outlined.LockReset, contentDescription = "Set new password", tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Set a new password", style = MaterialTheme.typography.headlineSmall) },
        text = {
            PasswordRecoveryFormContent(
                email = email,
                authRepository = authRepository,
                isSaving = isSaving,
                onSavingChange = { isSaving = it },
                onCompleted = onCompleted,
            )
        },
        confirmButton = {
            TextButton(onClick = { if (!isSaving) onCancel() }) { Text("Cancel") }
        },
    )
}

@Composable
internal fun PasswordRecoveryFormContent(
    email: String,
    authRepository: AuthRepository,
    isSaving: Boolean,
    onSavingChange: (Boolean) -> Unit,
    onCompleted: (String) -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val scope = rememberCoroutineScope()
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = if (email.isNotBlank()) "Choose a new password for $email." else "Choose a new password for your Amberly account.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = newPassword,
            onValueChange = { newPassword = it; errorText = null },
            label = { Text("New password (8+ characters)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recovery_password_input"),
        )
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = { confirmPassword = it; errorText = null },
            label = { Text("Confirm new password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recovery_confirm_input"),
        )
        errorText?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = ext.error,
                modifier = Modifier.testTag("recovery_error_text"),
            )
        }
        PrimaryButton(
            text = if (isSaving) "Updating..." else "Update password",
            enabled = !isSaving,
            onClick = {
                when {
                    newPassword.length < 8 -> errorText = "Password must be at least 8 characters."
                    newPassword != confirmPassword -> errorText = "Passwords do not match."
                    else -> {
                        onSavingChange(true)
                        errorText = null
                        scope.launch {
                            authRepository.updatePassword(newPassword)
                                .onSuccess { onCompleted("Password updated successfully.") }
                                .onFailure { err -> errorText = err.message }
                            onSavingChange(false)
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            testTag = "recovery_submit_button",
        )
    }
}

