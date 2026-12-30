package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.CurrencyFormatter
import com.example.data.RewardTask
import com.example.data.TaskCategory
import com.example.domain.RewardGrantType
import com.example.domain.TaskAvailability
import com.example.ui.components.AmberlyProgressBar
import com.example.ui.components.BadgeTone
import com.example.ui.components.PrimaryButton
import com.example.ui.components.PrototypeBanner
import com.example.ui.components.StatusBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.TaskThumbnail
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@Composable
fun TaskDetailScreen(
    task: RewardTask?,
    currency: AppCurrency,
    isCloudMode: Boolean = false,
    onBack: () -> Unit,
    onStartSurvey: (String) -> Unit,
    onStartTask: (String) -> Unit,
    onCompleteTask: (String) -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors

    if (task == null) {
        Column(modifier = Modifier.fillMaxSize()) {
            SubScreenHeader(title = "Task Details", onBack = onBack)
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "This opportunity could not be found.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    val isSurvey = task.category == TaskCategory.SURVEYS && task.surveyQuestions.isNotEmpty()
    val isCompleted = task.availability.isTerminalSuccess || task.rewardCredited
    val isUnderReview = task.availability == TaskAvailability.UNDER_REVIEW || task.availability == TaskAvailability.SUBMITTED
    val isRejected = task.availability == TaskAvailability.REJECTED
    val isInProgress = task.availability == TaskAvailability.IN_PROGRESS || task.availability == TaskAvailability.STARTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("task_detail_screen"),
    ) {
        SubScreenHeader(
            title = task.category.label,
            subtitle = task.partnerName,
            onBack = onBack,
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                Box {
                    TaskThumbnail(
                        imageRes = task.imageRes,
                        contentDescription = task.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(18.dp)),
                    )
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp),
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    ) {
                        Text(
                            text = task.availability.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusBadge(label = task.grantType.label, tone = BadgeTone.NEUTRAL)
                        if (task.grantType == RewardGrantType.POINTS_ONLY || task.grantType == RewardGrantType.POINTS_AND_CASH) {
                            StatusBadge(
                                label = "+${task.rewardPoints} pts",
                                tone = BadgeTone.ACCENT,
                            )
                        }
                        if (task.grantType == RewardGrantType.CASH_ONLY || task.grantType == RewardGrantType.POINTS_AND_CASH) {
                            StatusBadge(
                                label = CurrencyFormatter.formatCents(task.rewardCashCents, currency, showSign = true),
                                tone = BadgeTone.SUCCESS,
                            )
                        }
                    }
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = task.description,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Key Metrics Strip
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.border),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        DetailMetric(
                            icon = Icons.Outlined.Schedule,
                            label = "Est. time",
                            value = "${task.estimatedMinutes} min",
                            modifier = Modifier.weight(1f),
                        )
                        DetailMetric(
                            icon = Icons.Outlined.SignalCellularAlt,
                            label = "Difficulty",
                            value = task.difficulty.label,
                            modifier = Modifier.weight(1f),
                        )
                        DetailMetric(
                            icon = Icons.Outlined.VerifiedUser,
                            label = "Partner",
                            value = task.partnerName.substringBefore(" "),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (isInProgress || isCompleted || isUnderReview) {
                item {
                    val container = when {
                        isCompleted -> ext.successSoft
                        isUnderReview -> ext.warningSoft
                        else -> ext.accentSoft
                    }
                    val contentColor = when {
                        isCompleted -> ext.onSuccessSoft
                        isUnderReview -> ext.onWarningSoft
                        else -> ext.onAccentSoft
                    }
                    val fillColor = when {
                        isCompleted -> ext.success
                        isUnderReview -> ext.warning
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = container,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = when {
                                        isCompleted -> "Completed · Reward credited once"
                                        isUnderReview -> if (isCloudMode) "Submitted · Under review" else "Submitted · Under local review"
                                        else -> "Task in progress"
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = contentColor,
                                )
                                Text(
                                    text = "${((if (isCompleted) 1f else task.progressPercent) * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                    color = contentColor,
                                )
                            }
                            AmberlyProgressBar(
                                progress = if (isCompleted) 1f else task.progressPercent,
                                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                                fillColor = fillColor,
                            )
                        }
                    }
                }
            }

            item {
                InfoSectionCard(
                    title = "Requirements",
                    items = task.requirements,
                    bulletCheck = true,
                )
            }

            item {
                InfoSectionCard(
                    title = "How to complete",
                    items = task.instructions,
                    bulletCheck = false,
                )
            }

            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = ext.secondaryBackground,
                    border = BorderStroke(1.dp, ext.border),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Eligibility",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = task.eligibility,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                PrototypeBanner(
                    text = if (isCloudMode) {
                        "Synced ledger · Verified completions are credited once with idempotency protection"
                    } else {
                        "Offline cache mode · Completion credits are saved locally with duplicate protection"
                    },
                )
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
        ) {
            Column {
                HorizontalDivider(color = ext.border, thickness = 1.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    when {
                        isCompleted -> PrimaryButton(
                            text = "Reward Already Credited",
                            onClick = onBack,
                            enabled = false,
                            icon = Icons.Outlined.CheckCircle,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "task_completed_button",
                        )
                        isUnderReview -> PrimaryButton(
                            text = "Under Review",
                            onClick = onBack,
                            enabled = false,
                            icon = Icons.Outlined.HourglassTop,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        isRejected -> PrimaryButton(
                            text = "Not Eligible",
                            onClick = onBack,
                            enabled = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        isSurvey -> PrimaryButton(
                            text = if (isInProgress) "Resume Survey" else "Start Survey",
                            onClick = { onStartSurvey(task.id) },
                            icon = Icons.Outlined.PlayArrow,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "start_survey_button",
                        )
                        isInProgress -> PrimaryButton(
                            text = if (isCloudMode) "Submit Completion" else "Submit Demo Completion",
                            onClick = { onCompleteTask(task.id) },
                            icon = Icons.Outlined.CheckCircle,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "complete_task_button",
                        )
                        else -> PrimaryButton(
                            text = "Start Task",
                            onClick = { onStartTask(task.id) },
                            icon = Icons.Outlined.PlayArrow,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "start_task_button",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetric(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InfoSectionCard(
    title: String,
    items: List<String>,
    bulletCheck: Boolean,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            items.forEachIndexed { index, item ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (bulletCheck) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = ext.success,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(18.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(ext.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelSmall.tabular().copy(fontWeight = FontWeight.Bold),
                                color = ext.onAccentSoft,
                            )
                        }
                    }
                    Text(
                        text = item,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
