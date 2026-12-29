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

/**
 * Supabase Email/Password Sign-In & Sign-Up dialog shared by regular users and staff.
 * Staff roles are verified strictly on the Supabase backend after authentication;
 * regular users never see admin controls.
 */
@Composable
fun SupabaseAuthDialog(
    authRepository: AuthRepository,
    onDismiss: () -> Unit,
    onSuccessMessage: (String) -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val scope = rememberCoroutineScope()
    var isSignUp by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = "Secure account sign in",
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = if (isSignUp) "Create Amberly Account" else "Sign in to Amberly",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!SupabaseConfig.isConfigured) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.warningSoft,
                        border = BorderStroke(1.dp, ext.warning.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Offline Local Cache Mode: add SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets to connect live authentication and the Admin Dashboard.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.onWarningSoft,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (isSignUp) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Full name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_fullname_input"),
                    )
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorText = null },
                    label = { Text("Email address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_email_input"),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorText = null },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_password_input"),
                )

                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ext.error,
                    )
                }

                Spacer(Modifier.height(2.dp))
                PrimaryButton(
                    text = if (isSubmitting) "Please wait..." else if (isSignUp) "Create account" else "Sign in",
                    enabled = !isSubmitting && SupabaseConfig.isConfigured,
                    onClick = {
                        isSubmitting = true
                        errorText = null
                        scope.launch {
                            if (isSignUp) {
                                authRepository.signUp(fullName, email, password)
                                    .onSuccess { msg ->
                                        onSuccessMessage(msg)
                                        onDismiss()
                                    }
                                    .onFailure { err -> errorText = err.message }
                            } else {
                                authRepository.signIn(email, password)
                                    .onSuccess { access ->
                                        val note = if (access.canAccessAdmin) {
                                            "Signed in as ${access.primaryRoleLabel}"
                                        } else {
                                            "Signed in as ${access.fullName}"
                                        }
                                        onSuccessMessage(note)
                                        onDismiss()
                                    }
                                    .onFailure { err -> errorText = err.message }
                            }
                            isSubmitting = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "auth_submit_button",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(end = 8.dp))
                    }
                    TextButton(onClick = { isSignUp = !isSignUp; errorText = null }) {
                        Text(if (isSignUp) "Already have an account? Sign in" else "Need an account? Sign up")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (!isSubmitting) onDismiss() }) { Text("Close") }
        },
    )
}
