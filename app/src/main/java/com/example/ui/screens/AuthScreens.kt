package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.BrandConfig
import com.example.data.remote.AuthRepository
import com.example.domain.AccessContext
import com.example.ui.components.PrimaryButton
import com.example.ui.theme.AmberlyThemeDefaults
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun AuthScreenContainer(
    testTag: String,
    topBar: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val backdrop = Brush.verticalGradient(
        colors = listOf(
            ext.accentSoft.copy(alpha = 0.5f),
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.background,
        ),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backdrop)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .testTag(testTag),
    ) {
        topBar?.invoke()
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun AuthStatusBanner(
    message: String,
    isError: Boolean,
    testTag: String,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(14.dp),
        color = if (isError) ext.errorSoft else ext.successSoft,
        border = BorderStroke(
            width = 1.dp,
            color = if (isError) ext.error.copy(alpha = 0.35f) else ext.success.copy(alpha = 0.35f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                contentDescription = if (isError) "Error" else "Success",
                tint = if (isError) ext.error else ext.success,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = if (isError) ext.onErrorSoft else ext.onSuccessSoft,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AuthTopBackBar(
    title: String,
    onBack: () -> Unit,
    backTestTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag(backTestTag)) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back",
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

private fun isValidEmailFormat(email: String): Boolean {
    val trimmed = email.trim()
    val at = trimmed.indexOf('@')
    return trimmed.length >= 5 && at > 0 && trimmed.indexOf('.', at) > at + 1 && !trimmed.contains(' ')
}

@Composable
fun LoginScreen(
    authRepository: AuthRepository,
    initialError: String? = null,
    onNavigateToRegister: () -> Unit,
    onNavigateToForgotPassword: () -> Unit,
    onAuthenticated: (AccessContext) -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var isResending by remember { mutableStateOf(false) }
    var errorMessage by remember(initialError) { mutableStateOf(initialError) }
    var infoMessage by remember { mutableStateOf<String?>(null) }

    val showResendVerification = errorMessage?.contains("verify", ignoreCase = true) == true ||
        errorMessage?.contains("confirm", ignoreCase = true) == true

    val submit: () -> Unit = {
        val trimmedEmail = email.trim()
        when {
            !isValidEmailFormat(trimmedEmail) ->
                errorMessage = "Enter a valid email address."
            password.length < 6 ->
                errorMessage = "Password must be at least 6 characters."
            else -> {
                isSubmitting = true
                errorMessage = null
                infoMessage = null
                scope.launch {
                    authRepository.signIn(trimmedEmail, password)
                        .onSuccess { access -> onAuthenticated(access) }
                        .onFailure { err ->
                            errorMessage = err.message ?: "Unable to sign in. Check your credentials and try again."
                        }
                    isSubmitting = false
                }
            }
        }
    }

    AuthScreenContainer(testTag = "login_screen") {
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AmberlyBrandMark()
            Text(
                text = "Welcome to ${BrandConfig.APP_NAME}",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Sign in to access your tasks, rewards, and verified wallet balance.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.border),
            tonalElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMessage = null; infoMessage = null },
                    label = { Text("Email address") },
                    leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login_email_input"),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMessage = null },
                    label = { Text("Password") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = { showPassword = !showPassword },
                            modifier = Modifier.testTag("login_password_toggle"),
                        ) {
                            Icon(
                                imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password",
                            )
                        }
                    },
                    singleLine = true,
                    enabled = !isSubmitting,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (!isSubmitting) submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login_password_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onNavigateToForgotPassword,
                        enabled = !isSubmitting,
                        modifier = Modifier.testTag("login_forgot_button"),
                    ) {
                        Text("Forgot password?")
                    }
                }

                AnimatedVisibility(visible = errorMessage != null) {
                    errorMessage?.let {
                        AuthStatusBanner(message = it, isError = true, testTag = "login_error_banner")
                    }
                }

                AnimatedVisibility(visible = infoMessage != null) {
                    infoMessage?.let {
                        AuthStatusBanner(message = it, isError = false, testTag = "login_info_banner")
                    }
                }

                if (showResendVerification && isValidEmailFormat(email)) {
                    TextButton(
                        enabled = !isResending && !isSubmitting,
                        onClick = {
                            isResending = true
                            scope.launch {
                                authRepository.resendVerificationEmail(email.trim())
                                    .onSuccess { msg -> infoMessage = msg; errorMessage = null }
                                    .onFailure { err -> errorMessage = err.message }
                                isResending = false
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("login_resend_verification_button"),
                    ) {
                        Text(if (isResending) "Sending verification..." else "Resend verification email")
                    }
                }

                if (isSubmitting) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    }
                }

                PrimaryButton(
                    text = if (isSubmitting) "Signing in..." else "Sign in",
                    enabled = !isSubmitting,
                    onClick = submit,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "login_submit_button",
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.border),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "New to ${BrandConfig.APP_NAME}?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = onNavigateToRegister,
                    enabled = !isSubmitting,
                    modifier = Modifier.testTag("login_register_button"),
                ) {
                    Text(
                        text = "Create account",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
fun RegisterScreen(
    authRepository: AuthRepository,
    onBackToLogin: () -> Unit,
    onAuthenticated: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val scope = rememberCoroutineScope()
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var termsAccepted by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var isResending by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var confirmationMessage by remember { mutableStateOf<String?>(null) }

    val submit: () -> Unit = {
        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim()
        when {
            trimmedName.length < 2 -> errorMessage = "Enter your full name."
            !isValidEmailFormat(trimmedEmail) -> errorMessage = "Enter a valid email address."
            password.length < 8 -> errorMessage = "Password must be at least 8 characters."
            password != confirmPassword -> errorMessage = "Passwords do not match."
            !termsAccepted -> errorMessage = "Accept the Terms & Privacy Policy to continue."
            else -> {
                isSubmitting = true
                errorMessage = null
                scope.launch {
                    authRepository.signUp(trimmedName, trimmedEmail, password)
                        .onSuccess { msg ->
                            if (msg.contains("signed in", ignoreCase = true)) {
                                onAuthenticated()
                            } else {
                                confirmationMessage = msg
                            }
                        }
                        .onFailure { err ->
                            errorMessage = err.message ?: "Unable to create account. Please try again."
                        }
                    isSubmitting = false
                }
            }
        }
    }

    AuthScreenContainer(
        testTag = "register_screen",
        topBar = {
            AuthTopBackBar(
                title = "Create account",
                onBack = onBackToLogin,
                backTestTag = "register_back_button",
            )
        },
    ) {
        if (confirmationMessage != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("register_confirmation_card"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.border),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = ext.successSoft,
                        modifier = Modifier.size(60.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.MarkEmailRead,
                                contentDescription = "Verification sent",
                                tint = ext.success,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                    Text(
                        text = "Verify your email",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = confirmationMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    PrimaryButton(
                        text = "Back to sign in",
                        onClick = onBackToLogin,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "register_done_login_button",
                    )
                    OutlinedButton(
                        enabled = !isResending,
                        onClick = {
                            isResending = true
                            errorMessage = null
                            scope.launch {
                                authRepository.resendVerificationEmail(email.trim())
                                    .onSuccess { msg -> confirmationMessage = msg }
                                    .onFailure { err -> errorMessage = err.message }
                                isResending = false
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("register_resend_button"),
                    ) {
                        Text(if (isResending) "Sending..." else "Resend verification email")
                    }
                    errorMessage?.let {
                        AuthStatusBanner(message = it, isError = true, testTag = "register_error_banner")
                    }
                }
            }
            return@AuthScreenContainer
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Join ${BrandConfig.APP_NAME}",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Create your account to start completing tasks and tracking real rewards.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.border),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it; errorMessage = null },
                    label = { Text("Full name") },
                    leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("register_name_input"),
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMessage = null },
                    label = { Text("Email address") },
                    leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("register_email_input"),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMessage = null },
                    label = { Text("Password (8+ characters)") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = { showPassword = !showPassword },
                            modifier = Modifier.testTag("register_password_toggle"),
                        ) {
                            Icon(
                                imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password",
                            )
                        }
                    },
                    singleLine = true,
                    enabled = !isSubmitting,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("register_password_input"),
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; errorMessage = null },
                    label = { Text("Confirm password") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = { showConfirmPassword = !showConfirmPassword },
                            modifier = Modifier.testTag("register_confirm_toggle"),
                        ) {
                            Icon(
                                imageVector = if (showConfirmPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showConfirmPassword) "Hide confirm password" else "Show confirm password",
                            )
                        }
                    },
                    singleLine = true,
                    enabled = !isSubmitting,
                    visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (!isSubmitting) submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("register_confirm_input"),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isSubmitting) {
                            termsAccepted = !termsAccepted
                            errorMessage = null
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = termsAccepted,
                        onCheckedChange = { termsAccepted = it; errorMessage = null },
                        enabled = !isSubmitting,
                        modifier = Modifier.testTag("register_terms_checkbox"),
                    )
                    Text(
                        text = "I agree to the ${BrandConfig.APP_NAME} Terms of Service and Privacy Policy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }

                AnimatedVisibility(visible = errorMessage != null) {
                    errorMessage?.let {
                        AuthStatusBanner(message = it, isError = true, testTag = "register_error_banner")
                    }
                }

                PrimaryButton(
                    text = if (isSubmitting) "Creating account..." else "Create account",
                    enabled = !isSubmitting,
                    onClick = submit,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "register_submit_button",
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Already have an account?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = onBackToLogin,
                enabled = !isSubmitting,
                modifier = Modifier.testTag("register_login_link"),
            ) {
                Text("Sign in", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun ForgotPasswordScreen(
    authRepository: AuthRepository,
    onBackToLogin: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var cooldownSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(cooldownSeconds) {
        if (cooldownSeconds > 0) {
            delay(1_000L)
            cooldownSeconds -= 1
        }
    }

    val submit: () -> Unit = {
        val trimmedEmail = email.trim()
        when {
            !isValidEmailFormat(trimmedEmail) ->
                errorMessage = "Enter a valid email address."
            cooldownSeconds > 0 -> Unit
            else -> {
                isSubmitting = true
                errorMessage = null
                scope.launch {
                    authRepository.sendPasswordResetEmail(trimmedEmail)
                        .onSuccess { msg ->
                            successMessage = msg
                            cooldownSeconds = 60
                        }
                        .onFailure { err ->
                            errorMessage = err.message ?: "Unable to send reset email right now."
                        }
                    isSubmitting = false
                }
            }
        }
    }

    AuthScreenContainer(
        testTag = "forgot_password_screen",
        topBar = {
            AuthTopBackBar(
                title = "Reset password",
                onBack = onBackToLogin,
                backTestTag = "forgot_back_button",
            )
        },
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.border),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ext.accentSoft,
                    modifier = Modifier.size(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.LockReset,
                            contentDescription = "Password recovery",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Text(
                    text = "Forgot your password?",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "Enter the email linked to your account. We'll send a secure link to choose a new password.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMessage = null },
                    label = { Text("Email address") },
                    leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (!isSubmitting) submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("forgot_email_input"),
                )

                AnimatedVisibility(visible = errorMessage != null) {
                    errorMessage?.let {
                        AuthStatusBanner(message = it, isError = true, testTag = "forgot_error_banner")
                    }
                }
                AnimatedVisibility(visible = successMessage != null) {
                    successMessage?.let {
                        AuthStatusBanner(message = it, isError = false, testTag = "forgot_success_banner")
                    }
                }

                PrimaryButton(
                    text = when {
                        isSubmitting -> "Sending link..."
                        cooldownSeconds > 0 -> "Resend in ${cooldownSeconds}s"
                        successMessage != null -> "Resend reset link"
                        else -> "Send reset link"
                    },
                    enabled = !isSubmitting && cooldownSeconds == 0,
                    onClick = submit,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "forgot_submit_button",
                )

                TextButton(
                    onClick = onBackToLogin,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .testTag("forgot_to_login_button"),
                ) {
                    Text("Back to sign in")
                }
            }
        }
    }
}

@Composable
fun ResetPasswordScreen(
    email: String,
    hasValidSession: Boolean,
    authRepository: AuthRepository,
    onCompleted: (AccessContext) -> Unit,
    onRequestNewLink: () -> Unit,
    onCancelToLogin: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val scope = rememberCoroutineScope()
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showNewPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val submit: () -> Unit = {
        when {
            !hasValidSession -> errorMessage = "This recovery link is invalid or expired. Request a new link."
            newPassword.length < 8 -> errorMessage = "Use a new password with at least 8 characters."
            newPassword != confirmPassword -> errorMessage = "Passwords do not match."
            else -> {
                isSaving = true
                errorMessage = null
                scope.launch {
                    authRepository.updatePassword(newPassword)
                        .onSuccess { access -> onCompleted(access) }
                        .onFailure { err ->
                            errorMessage = err.message ?: "Could not update password. Your link may have expired."
                        }
                    isSaving = false
                }
            }
        }
    }

    AuthScreenContainer(testTag = "reset_password_screen") {
        Spacer(Modifier.height(16.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.border),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (hasValidSession) ext.accentSoft else ext.errorSoft,
                    modifier = Modifier.size(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (hasValidSession) Icons.Outlined.LockReset else Icons.Outlined.ErrorOutline,
                            contentDescription = "Reset password",
                            tint = if (hasValidSession) MaterialTheme.colorScheme.secondary else ext.error,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                if (!hasValidSession) {
                    Text(
                        text = "Recovery link expired",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = "This password reset link is invalid or has expired. Request a new link to continue.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PrimaryButton(
                        text = "Request new link",
                        onClick = onRequestNewLink,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "reset_request_new_link_button",
                    )
                    TextButton(
                        onClick = onCancelToLogin,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text("Back to sign in")
                    }
                } else {
                    Text(
                        text = "Set a new password",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = if (email.isNotBlank()) {
                            "Choose a new password for $email."
                        } else {
                            "Choose a new password for your ${BrandConfig.APP_NAME} account."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it; errorMessage = null },
                        label = { Text("New password (8+ characters)") },
                        leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = { showNewPassword = !showNewPassword },
                                modifier = Modifier.testTag("reset_password_toggle"),
                            ) {
                                Icon(
                                    imageVector = if (showNewPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showNewPassword) "Hide password" else "Show password",
                                )
                            }
                        },
                        singleLine = true,
                        enabled = !isSaving,
                        visualTransformation = if (showNewPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_password_input"),
                    )

                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it; errorMessage = null },
                        label = { Text("Confirm new password") },
                        leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = { showConfirmPassword = !showConfirmPassword },
                                modifier = Modifier.testTag("reset_confirm_toggle"),
                            ) {
                                Icon(
                                    imageVector = if (showConfirmPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showConfirmPassword) "Hide confirm password" else "Show confirm password",
                                )
                            }
                        },
                        singleLine = true,
                        enabled = !isSaving,
                        visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { if (!isSaving) submit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_confirm_input"),
                    )

                    AnimatedVisibility(visible = errorMessage != null) {
                        errorMessage?.let {
                            AuthStatusBanner(message = it, isError = true, testTag = "reset_error_banner")
                        }
                    }

                    PrimaryButton(
                        text = if (isSaving) "Updating password..." else "Update password",
                        enabled = !isSaving,
                        onClick = submit,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "reset_submit_button",
                    )

                    TextButton(
                        onClick = onCancelToLogin,
                        enabled = !isSaving,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("reset_cancel_button"),
                    ) {
                        Text("Cancel and sign out")
                    }
                }
            }
        }
    }
}
