package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.CurrencyFormatter
import com.example.data.QuestionType
import com.example.data.RewardTask
import com.example.data.local.PersistedSurveyDraft
import com.example.domain.LedgerOperationResult
import com.example.domain.SurveyDraftAnswers
import com.example.domain.SurveyValidationResult
import com.example.domain.SurveyValidator
import com.example.domain.WalletLedgerSnapshot
import com.example.ui.components.AmberlyProgressBar
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SubScreenHeader
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@Composable
fun SurveyScreen(
    task: RewardTask?,
    currency: AppCurrency,
    savedDraft: PersistedSurveyDraft?,
    isCloudMode: Boolean = false,
    onSaveDraft: (taskId: String, stepIndex: Int, answers: SurveyDraftAnswers) -> Unit,
    onClearDraft: (taskId: String) -> Unit,
    onBack: () -> Unit,
    onCompleteSurvey: suspend (String) -> LedgerOperationResult<WalletLedgerSnapshot>,
    onGoToWallet: () -> Unit,
    onSubmitSurveyAnswers: (suspend (String, SurveyDraftAnswers) -> LedgerOperationResult<WalletLedgerSnapshot>)? = null,
) {
    val ext = AmberlyThemeDefaults.colors
    val scope = rememberCoroutineScope()

    if (task == null || task.surveyQuestions.isEmpty()) {
        Column(modifier = Modifier.fillMaxSize()) {
            SubScreenHeader(title = "Survey", onBack = onBack)
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Survey questions are unavailable.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }

    val questions = task.surveyQuestions
    var currentIndex by remember(task.id, savedDraft?.taskId) {
        mutableIntStateOf((savedDraft?.currentStepIndex ?: 0).coerceIn(0, questions.lastIndex))
    }
    var answers by remember(task.id, savedDraft?.taskId) {
        mutableStateOf(savedDraft?.answers ?: SurveyDraftAnswers())
    }
    var validationError by remember { mutableStateOf<String?>(null) }
    var isComplete by remember { mutableStateOf(task.rewardCredited) }
    var isSubmitting by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }

    val handleBackRequest = {
        if (!isComplete && answers.hasAnyAnswer) {
            showExitDialog = true
        } else {
            onBack()
        }
    }

    BackHandler(enabled = !isComplete && answers.hasAnyAnswer) {
        showExitDialog = true
    }

    if (isComplete) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 24.dp)
                .testTag("survey_complete_screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(ext.successSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Survey completed",
                    tint = ext.success,
                    modifier = Modifier.size(44.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = "Survey complete!",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            val rewardSummary = if (task.rewardCashCents > 0L && task.rewardPoints > 0) {
                "+${task.rewardPoints} pts and ${CurrencyFormatter.formatCents(task.rewardCashCents, currency)}"
            } else if (task.rewardCashCents > 0L) {
                CurrencyFormatter.formatCents(task.rewardCashCents, currency)
            } else {
                "+${task.rewardPoints} pts"
            }
            Text(
                text = if (isCloudMode) {
                    "Thanks for sharing your feedback. Your answers were submitted to Amberly for verification ($rewardSummary upon approval)."
                } else {
                    "Thanks for sharing your feedback. We recorded $rewardSummary in your local wallet cache."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            PrimaryButton(
                text = "View Wallet",
                onClick = onGoToWallet,
                modifier = Modifier.fillMaxWidth(),
                testTag = "survey_view_wallet_button",
            )
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "Back to Tasks",
                onClick = onBack,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        return
    }

    val question = questions[currentIndex]
    val progress = (currentIndex + 1).toFloat() / questions.size.toFloat()
    val isLastStep = currentIndex == questions.lastIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("survey_screen"),
    ) {
        SubScreenHeader(
            title = task.title,
            subtitle = "Question ${currentIndex + 1} of ${questions.size} · Saved locally",
            onBack = handleBackRequest,
        )

        AmberlyProgressBar(
            progress = progress,
            height = 6.dp,
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (validationError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.errorSoft,
                    border = BorderStroke(1.dp, ext.error.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = "Validation error",
                            tint = ext.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = validationError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.onErrorSoft,
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = question,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "survey_question_transition",
            ) { q ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = when (q.type) {
                                QuestionType.SINGLE_CHOICE -> "Single choice"
                                QuestionType.MULTI_CHOICE -> "Multiple choice"
                                QuestionType.RATING_SCALE -> "Rating scale"
                                QuestionType.SHORT_TEXT -> "Open feedback"
                            } + if (q.required) " · Required" else " · Optional",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = q.prompt,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        if (q.helperText != null) {
                            Text(
                                text = q.helperText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    when (q.type) {
                        QuestionType.SINGLE_CHOICE -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                q.options.forEach { option ->
                                    val selected = answers.singleAnswers[q.id] == option
                                    Surface(
                                        onClick = {
                                            val updated = answers.copy(
                                                singleAnswers = answers.singleAnswers + (q.id to option),
                                            )
                                            answers = updated
                                            validationError = null
                                            onSaveDraft(task.id, currentIndex, updated)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (selected) ext.accentSoft else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            if (selected) 1.5.dp else 1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else ext.border,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (selected) Icons.Outlined.RadioButtonChecked else Icons.Outlined.RadioButtonUnchecked,
                                                contentDescription = if (selected) "Selected" else "Not selected",
                                                tint = if (selected) MaterialTheme.colorScheme.primary else ext.mutedText,
                                            )
                                            Text(
                                                text = option,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        QuestionType.MULTI_CHOICE -> {
                            val selectedSet = answers.multiAnswers[q.id].orEmpty()
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                q.options.forEach { option ->
                                    val selected = option in selectedSet
                                    Surface(
                                        onClick = {
                                            val newSet = if (selected) selectedSet - option else selectedSet + option
                                            val updated = answers.copy(
                                                multiAnswers = answers.multiAnswers + (q.id to newSet),
                                            )
                                            answers = updated
                                            validationError = null
                                            onSaveDraft(task.id, currentIndex, updated)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (selected) ext.accentSoft else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            if (selected) 1.5.dp else 1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else ext.border,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (selected) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                                                contentDescription = if (selected) "Checked" else "Unchecked",
                                                tint = if (selected) MaterialTheme.colorScheme.primary else ext.mutedText,
                                            )
                                            Text(
                                                text = option,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        QuestionType.RATING_SCALE -> {
                            val selectedRating = answers.ratingAnswers[q.id]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                (1..5).forEach { value ->
                                    val selected = selectedRating == value
                                    Surface(
                                        onClick = {
                                            val updated = answers.copy(
                                                ratingAnswers = answers.ratingAnswers + (q.id to value),
                                            )
                                            answers = updated
                                            validationError = null
                                            onSaveDraft(task.id, currentIndex, updated)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else ext.border,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(58.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = value.toString(),
                                                style = MaterialTheme.typography.titleLarge.tabular(),
                                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        QuestionType.SHORT_TEXT -> {
                            val textVal = answers.textAnswers[q.id].orEmpty()
                            OutlinedTextField(
                                value = textVal,
                                onValueChange = { next ->
                                    if (next.length <= SurveyValidator.MAX_SHORT_TEXT_LENGTH) {
                                        val updated = answers.copy(
                                            textAnswers = answers.textAnswers + (q.id to next),
                                        )
                                        answers = updated
                                        validationError = null
                                        onSaveDraft(task.id, currentIndex, updated)
                                    }
                                },
                                placeholder = { Text("Share a quick thought...") },
                                supportingText = {
                                    Text("${textVal.length}/${SurveyValidator.MAX_SHORT_TEXT_LENGTH}")
                                },
                                minLines = 4,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = ext.border,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                HorizontalDivider(color = ext.border, thickness = 1.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SecondaryButton(
                        text = "Previous",
                        onClick = {
                            if (currentIndex > 0) {
                                val nextStep = currentIndex - 1
                                currentIndex = nextStep
                                validationError = null
                                onSaveDraft(task.id, nextStep, answers)
                            }
                        },
                        enabled = currentIndex > 0 && !isSubmitting,
                        modifier = Modifier.weight(1f),
                        testTag = "survey_previous_button",
                    )
                    PrimaryButton(
                        text = when {
                            isSubmitting -> "Submitting..."
                            isLastStep -> "Submit"
                            else -> "Next"
                        },
                        enabled = !isSubmitting,
                        onClick = {
                            val stepCheck = SurveyValidator.validateQuestion(question, answers)
                            if (stepCheck is SurveyValidationResult.MissingAnswer) {
                                validationError = stepCheck.message
                                return@PrimaryButton
                            }
                            if (isLastStep) {
                                val allCheck = SurveyValidator.validateAll(questions, answers)
                                if (allCheck is SurveyValidationResult.MissingAnswer) {
                                    validationError = allCheck.message
                                    val missingIdx = questions.indexOfFirst { it.id == allCheck.questionId }
                                    if (missingIdx >= 0) currentIndex = missingIdx
                                    return@PrimaryButton
                                }
                                isSubmitting = true
                                validationError = null
                                scope.launch {
                                    try {
                                        val result = if (onSubmitSurveyAnswers != null) {
                                            onSubmitSurveyAnswers(task.id, answers)
                                        } else {
                                            onCompleteSurvey(task.id)
                                        }
                                        when (result) {
                                            is LedgerOperationResult.Success -> isComplete = true
                                            is LedgerOperationResult.DuplicateIgnored -> {
                                                validationError = result.reason
                                            }
                                            is LedgerOperationResult.ValidationFailed -> {
                                                validationError = result.reason
                                            }
                                            is LedgerOperationResult.InsufficientBalance -> {
                                                validationError = result.message
                                            }
                                            is LedgerOperationResult.PendingReconciliation -> {
                                                validationError = result.message
                                            }
                                        }
                                    } finally {
                                        isSubmitting = false
                                    }
                                }
                            } else {
                                val nextStep = currentIndex + 1
                                currentIndex = nextStep
                                validationError = null
                                onSaveDraft(task.id, nextStep, answers)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "survey_next_button",
                    )
                }
            }
        }
    }

    if (showExitDialog) {
        ConfirmActionDialog(
            title = "Leave survey for now?",
            body = "Your answers are saved automatically on this device so you can resume anytime, or discard them to start fresh.",
            confirmLabel = "Save & exit",
            dismissLabel = "Discard draft",
            onConfirm = {
                onSaveDraft(task.id, currentIndex, answers)
                showExitDialog = false
                onBack()
            },
            onDismiss = {
                onClearDraft(task.id)
                showExitDialog = false
                onBack()
            },
        )
    }
}
