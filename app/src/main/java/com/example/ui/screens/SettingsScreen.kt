package com.example.ui.screens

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.AppSettings
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.SubScreenHeader
import com.example.ui.state.RewardsUiState
import com.example.ui.theme.AmberlyThemeDefaults

@Composable
fun SettingsScreen(
    state: RewardsUiState,
    onBack: () -> Unit,
    onUpdateCurrency: (AppCurrency) -> Unit,
    onUpdateLanguage: (String) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors
    val settings = state.settings
    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }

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
                        onClick = { onShowMessage("Profile editing is disabled in this prototype") },
                    )
                    HorizontalDivider(color = ext.border, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsNavRow(
                        title = "Email address",
                        value = state.user.email,
                        onClick = { onShowMessage("Email verification is disabled in this prototype") },
                    )
                }
            }

            // Preferences
            item {
                SettingsGroup(title = "Preferences") {
                    SettingsNavRow(
                        title = "Currency",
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
                        title = "Dark appearance preview",
                        subtitle = "Default is Warm Light theme",
                        checked = settings.darkMode,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(darkMode = checked) } },
                    )
                }
            }

            // Notification Preferences
            item {
                SettingsGroup(title = "Notification preferences") {
                    SettingsToggleRow(
                        title = "New matched surveys",
                        subtitle = "Alerts when quick surveys open",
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
                        subtitle = "UI preference preview",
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
                }
            }

            // Logout
            item {
                Surface(
                    onClick = { showLogoutDialog = true },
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
                            tint = ext.error,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Log out",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ext.error,
                        )
                    }
                }
            }
        }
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
                    text = "This application is a visual prototype created with local mock data. No personal account data is transmitted to external servers, and no real financial transactions occur.",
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
            title = "Log out of preview?",
            body = "Because this is a visual prototype with no active authentication, your mock session remains available.",
            confirmLabel = "Simulate logout",
            onConfirm = {
                showLogoutDialog = false
                onShowMessage("Logged out (prototype preview)")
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
