package com.example.ui.screens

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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.AppCurrency
import com.example.data.CurrencyFormatter
import com.example.data.QuestionType
import com.example.data.RewardTask
import com.example.ui.components.AmberlyProgressBar
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SubScreenHeader
import com.example.ui.theme.AmberlyThemeDefaults
import com.example.ui.theme.tabular

@Composable
fun SurveyScreen(
    task: RewardTask?,
    currency: AppCurrency,
    onBack: () -> Unit,
    onCompleteSurvey: (String) -> Unit,
    onGoToWallet: () -> Unit,
) {
    val ext = AmberlyThemeDefaults.colors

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
    var currentIndex by remember { mutableIntStateOf(0) }
    var isComplete by remember { mutableStateOf(false) }

    val singleAnswers = remember { mutableStateMapOf<String, String>() }
    val multiAnswers = remember { mutableStateMapOf<String, Set<String>>() }
    val ratingAnswers = remember { mutableStateMapOf<String, Int>() }
    val textAnswers = remember { mutableStateMapOf<String, String>() }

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
            Text(
                text = "Thanks for sharing your feedback. In this visual prototype, we added +${task.rewardPoints} pts (${CurrencyFormatter.formatMoney(task.rewardCashUsd, currency)}) to your sample wallet.",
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
    val canAdvance = when (question.type) {
        QuestionType.SINGLE_CHOICE -> singleAnswers[question.id] != null
        QuestionType.MULTI_CHOICE -> !multiAnswers[question.id].isNullOrEmpty()
        QuestionType.RATING_SCALE -> ratingAnswers[question.id] != null
        QuestionType.SHORT_TEXT -> true // optional free response
    }
    val isLastStep = currentIndex == questions.lastIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("survey_screen"),
    ) {
        SubScreenHeader(
            title = task.title,
            subtitle = "Question ${currentIndex + 1} of ${questions.size}",
            onBack = onBack,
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
        ) {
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
                            },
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
                                    val selected = singleAnswers[q.id] == option
                                    Surface(
                                        onClick = { singleAnswers[q.id] = option },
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
                                                contentDescription = null,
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
                            val selectedSet = multiAnswers[q.id].orEmpty()
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                q.options.forEach { option ->
                                    val selected = option in selectedSet
                                    Surface(
                                        onClick = {
                                            multiAnswers[q.id] = if (selected) {
                                                selectedSet - option
                                            } else {
                                                selectedSet + option
                                            }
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
                                                contentDescription = null,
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
                            val selectedRating = ratingAnswers[q.id]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                (1..5).forEach { value ->
                                    val selected = selectedRating == value
                                    Surface(
                                        onClick = { ratingAnswers[q.id] = value },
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
                            OutlinedTextField(
                                value = textAnswers[q.id].orEmpty(),
                                onValueChange = { textAnswers[q.id] = it },
                                placeholder = { Text("Share a quick thought...") },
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
                        onClick = { if (currentIndex > 0) currentIndex-- },
                        enabled = currentIndex > 0,
                        modifier = Modifier.weight(1f),
                        testTag = "survey_previous_button",
                    )
                    PrimaryButton(
                        text = if (isLastStep) "Submit" else "Next",
                        onClick = {
                            if (isLastStep) {
                                onCompleteSurvey(task.id)
                                isComplete = true
                            } else {
                                currentIndex++
                            }
                        },
                        enabled = canAdvance,
                        modifier = Modifier.weight(1f),
                        testTag = "survey_next_button",
                    )
                }
            }
        }
    }
}
