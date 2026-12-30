package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.BrandConfig
import com.example.ui.components.PrimaryButton
import com.example.ui.theme.AmberlyThemeDefaults

@Composable
internal fun AmberlyBrandMark(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(68.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.primary,
        shadowElevation = 6.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = BrandConfig.APP_NAME.take(1).uppercase(),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                ),
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

/**
 * Production launch splash shown strictly while validating/restoring the active backend session.
 * Contains no artificial delay timer and never falls back to demo content.
 */
@Composable
fun AmberlySplashScreen(
    statusMessage: String = "Checking your session...",
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    val backdrop = Brush.verticalGradient(
        colors = listOf(
            ext.accentSoft.copy(alpha = 0.65f),
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.background,
        ),
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backdrop)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
            .testTag("splash_screen"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AmberlyBrandMark()
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = BrandConfig.APP_NAME,
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.brand_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(12.dp))
            CircularProgressIndicator(
                strokeWidth = 3.dp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(28.dp)
                    .testTag("splash_loading_indicator"),
            )
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/**
 * Shown whenever Supabase configuration is missing or the backend cannot be reached during startup
 * or session refresh. Never substitutes demo or offline sample data.
 */
@Composable
fun BackendUnavailableScreen(
    isConfigurationMissing: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onContinueToSignIn: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    val backdrop = Brush.verticalGradient(
        colors = listOf(
            ext.warningSoft.copy(alpha = 0.45f),
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.background,
        ),
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backdrop)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
            .testTag(if (isConfigurationMissing) "backend_unconfigured_screen" else "backend_error_screen"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.border),
            tonalElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ext.warningSoft,
                    modifier = Modifier.size(60.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isConfigurationMissing) {
                                Icons.Outlined.SettingsEthernet
                            } else {
                                Icons.Outlined.CloudOff
                            },
                            contentDescription = "Backend unavailable",
                            tint = ext.warning,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }

                Text(
                    text = if (isConfigurationMissing) {
                        "Backend connection required"
                    } else {
                        "Can't reach Amberly"
                    },
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )

                Text(
                    text = if (isConfigurationMissing) {
                        "This build does not have live Supabase credentials configured yet. Add SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY (sb_publishable_...) in AI Studio Secrets, then rebuild and retry."
                    } else {
                        errorMessage ?: "We couldn't verify your session with the server. Check your internet connection and try again."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.secondaryBackground,
                    border = BorderStroke(1.dp, ext.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (isConfigurationMissing) {
                            "No demo accounts, sample balances, or placeholder rewards are displayed in production mode."
                        } else {
                            "Your account balances and ledger remain safe on the server. No sample data is shown offline."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                Spacer(Modifier.height(4.dp))

                PrimaryButton(
                    text = "Retry connection",
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "backend_retry_button",
                )

                if (!isConfigurationMissing && onContinueToSignIn != null) {
                    TextButton(
                        onClick = onContinueToSignIn,
                        modifier = Modifier.testTag("backend_to_login_button"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text("Go to sign in")
                        }
                    }
                }
            }
        }
    }
}
