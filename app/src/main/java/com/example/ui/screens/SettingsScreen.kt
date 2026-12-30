package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.AppSettings
import com.example.data.push.PushNotificationManager
import com.example.data.remote.AccountDeletionRequestDto
import com.example.domain.AuthSessionState
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SubScreenHeader
import com.example.ui.state.RewardsUiState
import com.example.ui.theme.AmberlyThemeDefaults
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    state: RewardsUiState,
    onBack: () -> Unit,
    onUpdateCurrency: (AppCurrency) -> Unit,
    onUpdateLanguage: (String) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onShowMessage: (String) -> Unit,
    authState: AuthSessionState = AuthSessionState.UnconfiguredOffline,
    onOpenAuth: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onUpdateProfileName: (suspend (String) -> Result<String>)? = null,
    onRequestAccountDeletion: (suspend (confirmPhrase: String, reason: String) -> Result<AccountDeletionRequestDto>)? = null,
    onSyncPushToken: (() -> Unit)? = null,
    pushStatusDetail: String? = null,
) {
    val context = LocalContext.current
    var hasNotificationPermission by remember {
        mutableStateOf(PushNotificationManager.hasNotificationPermission(context))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotificationPermission = granted
        if (granted) {
            onShowMessage("Notification permission enabled.")
            onSyncPushToken?.invoke()
        } else {
            onShowMessage("Notifications remain disabled in system settings.")
        }
    }
    val ext = AmberlyThemeDefaults.colors
    val scope = rememberCoroutineScope()
    val settings = state.settings
    val isAuthenticated = authState is AuthSessionState.Authenticated
    val isCloudConfigured = authState !is AuthSessionState.UnconfiguredOffline
    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showEditNameDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("settings_screen"),
    ) {
        SubScreenHeader(title = "Settings", onBack = onBack)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Personal Info
            item {
                SettingsGroup(title = "Personal information") {
                    SettingsNavRow(
                        title = "Full name",
                        value = state.user.name,
                        testTag = "settings_edit_name_row",
                        onClick = {
                            if (isAuthenticated && onUpdateProfileName != null) {
                                showEditNameDialog = true
                            } else if (!isAuthenticated && isCloudConfigured) {
                                onOpenAuth()
                            } else {
                                onShowMessage("Sign in to edit your Amberly account name")
                            }
                        },
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsNavRow(
                        title = "Email address",
                        value = state.user.email.ifBlank { if (isCloudConfigured) "Not signed in" else "Offline" },
                        onClick = {
                            if (isAuthenticated) {
                                onShowMessage("Email is tied to your verified Supabase login")
                            } else {
                                onOpenAuth()
                            }
                        },
                    )
                    if (isAuthenticated) {
                        HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsNavRow(
                            title = "Account status",
                            value = state.accountStatus,
                            onClick = {
                                if (state.isAccountRestricted) {
                                    onShowMessage("Your account is ${state.accountStatus}. Open Help & Support for review.")
                                } else {
                                    onShowMessage("Account is active and in good standing.")
                                }
                            },
                        )
                    }
                }
            }

            // Preferences
            item {
                SettingsGroup(title = "Device preferences") {
                    SettingsNavRow(
                        title = "Display currency",
                        value = settings.currency.code,
                        onClick = { showCurrencyDialog = true },
                        testTag = "settings_currency_row",
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsNavRow(
                        title = "Language",
                        value = settings.language,
                        onClick = { showLanguageDialog = true },
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsToggleRow(
                        title = "Dark appearance",
                        subtitle = "Stored locally on this device",
                        checked = settings.darkMode,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(darkMode = checked) } },
                    )
                }
            }

            // Notification Preferences
            item {
                SettingsGroup(title = "Push & notification preferences") {
                    SettingsNavRow(
                        title = "System push permission",
                        value = when {
                            !PushNotificationManager.isFirebaseConfigured(context) -> "Config missing"
                            hasNotificationPermission -> "Allowed"
                            else -> "Tap to enable"
                        },
                        testTag = "settings_push_permission_row",
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else if (!PushNotificationManager.isFirebaseConfigured(context)) {
                                onShowMessage("Add app/google-services.json to enable Firebase Cloud Messaging tokens.")
                            } else {
                                onSyncPushToken?.invoke()
                                onShowMessage(pushStatusDetail ?: "Checking push token registration...")
                            }
                        },
                    )
                    if (!pushStatusDetail.isNullOrBlank()) {
                        HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        Text(
                            text = pushStatusDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsToggleRow(
                        title = "New matched surveys",
                        subtitle = "Alert preference saved on this device",
                        checked = settings.notifyNewSurveys,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(notifyNewSurveys = v) } },
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsToggleRow(
                        title = "Payout updates",
                        subtitle = "Status changes on withdrawals",
                        checked = settings.notifyPayouts,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(notifyPayouts = v) } },
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsToggleRow(
                        title = "Special offers",
                        subtitle = "Limited-spot partner promotions",
                        checked = settings.notifySpecialOffers,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(notifySpecialOffers = v) } },
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsToggleRow(
                        title = "Weekly digest",
                        subtitle = "Summary of earnings and streaks",
                        checked = settings.notifyWeeklyDigest,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(notifyWeeklyDigest = v) } },
                    )
                }
            }

            // Security & Privacy
            item {
                SettingsGroup(title = "Security & privacy") {
                    SettingsToggleRow(
                        title = "Biometric app lock",
                        subtitle = "Device preference (OS biometric prompt pending)",
                        checked = settings.biometricLock,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(biometricLock = v) } },
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsToggleRow(
                        title = "Personalized matches",
                        subtitle = "Rank surveys by relevance",
                        checked = settings.personalizedMatches,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(personalizedMatches = v) } },
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsNavRow(
                        title = "Terms & privacy policy",
                        value = "View",
                        onClick = { showTermsDialog = true },
                    )
                    if (isAuthenticated && state.latestDeletionRequest != null) {
                        HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        val req = state.latestDeletionRequest
                        Text(
                            text = "Deletion request status: ${req.status}" +
                                (req.errorMessage?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (req.status == "FAILED") ext.error else ext.onWarningSoft,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                    if (isAuthenticated && onRequestAccountDeletion != null) {
                        HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        Surface(
                            onClick = { showDeleteAccountDialog = true },
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_delete_account_row"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete account",
                                    tint = ext.error,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Delete account",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = ext.error,
                                )
                            }
                        }
                    }
                }
            }

            // Sign out / Sign in
            item {
                Surface(
                    onClick = {
                        if (isAuthenticated) showLogoutDialog = true else onOpenAuth()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_logout_button"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.border),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = null,
                            tint = if (isAuthenticated) ext.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (isAuthenticated) "Sign out" else "Sign in / Account",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isAuthenticated) ext.error else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }

    if (showEditNameDialog && onUpdateProfileName != null) {
        var nameInput by remember { mutableStateOf(state.user.name) }
        var saving by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!saving) showEditNameDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Update full name", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it; error = null },
                        label = { Text("Full name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_name_input"),
                    )
                    error?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = ext.error)
                    }
                }
            },
            confirmButton = {
                PrimaryButton(
                    text = if (saving) "Saving..." else "Save",
                    enabled = !saving && nameInput.trim().length >= 2,
                    testTag = "edit_name_save_button",
                    onClick = {
                        saving = true
                        scope.launch {
                            onUpdateProfileName(nameInput.trim())
                                .onSuccess { updated ->
                                    onShowMessage("Name updated to $updated")
                                    showEditNameDialog = false
                                }
                                .onFailure { err ->
                                    error = err.message ?: "Unable to update profile name."
                                }
                            saving = false
                        }
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { if (!saving) showEditNameDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showDeleteAccountDialog && onRequestAccountDeletion != null) {
        var confirmPhrase by remember { mutableStateOf("") }
        var reason by remember { mutableStateOf("") }
        var submitting by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        val expectedPhrase = "DELETE MY ACCOUNT"
        AlertDialog(
            onDismissRequest = { if (!submitting) showDeleteAccountDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete Amberly account?", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "This submits your deletion request to the server-side account deletion function. Anonymized financial ledger records are retained for compliance. Type $expectedPhrase to confirm.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = confirmPhrase,
                        onValueChange = { confirmPhrase = it; error = null },
                        label = { Text("Confirmation phrase") },
                        placeholder = { Text(expectedPhrase) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("delete_account_phrase_input"),
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it; error = null },
                        label = { Text("Reason (optional)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("delete_account_reason_input"),
                    )
                    error?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = ext.error)
                    }
                }
            },
            confirmButton = {
                PrimaryButton(
                    text = if (submitting) "Processing..." else "Submit deletion",
                    enabled = !submitting && confirmPhrase.trim() == expectedPhrase,
                    testTag = "delete_account_confirm_button",
                    onClick = {
                        submitting = true
                        scope.launch {
                            onRequestAccountDeletion(confirmPhrase.trim(), reason)
                                .onSuccess { dto ->
                                    when (dto.status.uppercase()) {
                                        "COMPLETED" -> {
                                            onShowMessage("Account deletion completed. Signing out...")
                                            showDeleteAccountDialog = false
                                            onSignOut()
                                        }
                                        "FAILED" -> {
                                            error = dto.errorMessage ?: "Account deletion failed on server."
                                        }
                                        else -> {
                                            onShowMessage("Deletion status: ${dto.status}. Your account is restricted pending completion.")
                                            showDeleteAccountDialog = false
                                        }
                                    }
                                }
                                .onFailure { err ->
                                    error = err.message ?: "Failed to submit account deletion request."
                                }
                            submitting = false
                        }
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { if (!submitting) showDeleteAccountDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showCurrencyDialog) {
        AlertDialog(
            onDismissRequest = { showCurrencyDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Display currency", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppCurrency.entries.forEach { curr ->
                        val selected = curr == settings.currency
                        Surface(
                            onClick = {
                                onUpdateCurrency(curr)
                                showCurrencyDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) ext.accentSoft else MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${curr.code} (${curr.symbol.trim()})",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (selected) ext.onAccentSoft else MaterialTheme.colorScheme.onSurface,
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCurrencyDialog = false }) { Text("Close") }
            },
        )
    }

    if (showLanguageDialog) {
        val languages = listOf("English", "Arabic", "Spanish", "French")
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Select language", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    languages.forEach { lang ->
                        val selected = lang == settings.language
                        Surface(
                            onClick = {
                                onUpdateLanguage(lang)
                                showLanguageDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) ext.accentSoft else MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = lang,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (selected) ext.onAccentSoft else MaterialTheme.colorScheme.onSurface,
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) { Text("Close") }
            },
        )
    }

    if (showTermsDialog) {
        AlertDialog(
            onDismissRequest = { showTermsDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Terms & Privacy", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    text = if (isCloudConfigured) {
                        "When signed in, Amberly syncs your account profile, wallet ledger, task submissions, and support tickets with Supabase. Local Room and DataStore caches are cleared on sign-out. External real-money payouts remain locked off pending provider approval."
                    } else {
                        "Amberly requires an active backend connection to sign in and sync your profile, wallet ledger, tasks, and support tickets. Local cache contains no sample financial records."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = { showTermsDialog = false }) { Text("Got it") }
            },
        )
    }

    if (showLogoutDialog) {
        ConfirmActionDialog(
            title = "Sign out of Amberly?",
            body = "Your Supabase session and locally cached account records will be cleared from this device.",
            confirmLabel = "Sign out",
            onConfirm = {
                showLogoutDialog = false
                onSignOut()
            },
            onDismiss = { showLogoutDialog = false },
        )
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.border),
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    testTag: String? = null,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = ext.mutedText,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.surface,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.surface,
                uncheckedTrackColor = ext.tertiarySurface,
                uncheckedBorderColor = ext.border,
            ),
        )
    }
}
