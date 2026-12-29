package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BrandConfig
import com.example.data.FaqItem
import com.example.data.MockRepository
import com.example.ui.components.CategoryChipRow
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SubScreenHeader
import com.example.ui.theme.AmberlyThemeDefaults

@Composable
fun HelpSupportScreen(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    isCloudAuthenticated: Boolean = false,
    onSubmitSupportTicket: (suspend (subject: String, message: String) -> Result<String>)? = null,
) {
    val ext = AmberlyThemeDefaults.colors
    val scope = rememberCoroutineScope()
    val topics = listOf("All", "Payments", "Tasks & Surveys", "Account")
    var selectedTopic by remember { mutableStateOf("All") }
    var expandedFaqId by remember { mutableStateOf<String?>(MockRepository.faqItems.first().id) }
    var issueSubject by remember { mutableStateOf("") }
    var issueMessage by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var submittedMessage by remember { mutableStateOf<String?>(null) }
    var submitError by remember { mutableStateOf<String?>(null) }

    val filteredFaqs = MockRepository.faqItems.filter {
        selectedTopic == "All" || it.topic == selectedTopic
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("help_support_screen"),
    ) {
        SubScreenHeader(
            title = "Help & Support",
            subtitle = "Answers & assistance",
            onBack = onBack,
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Quick assistance tiles
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SupportTopicTile(
                        label = "Payments",
                        icon = Icons.Outlined.Payments,
                        onClick = { selectedTopic = "Payments" },
                        modifier = Modifier.weight(1f),
                    )
                    SupportTopicTile(
                        label = "Tasks",
                        icon = Icons.Outlined.Assignment,
                        onClick = { selectedTopic = "Tasks & Surveys" },
                        modifier = Modifier.weight(1f),
                    )
                    SupportTopicTile(
                        label = "Account",
                        icon = Icons.Outlined.AccountCircle,
                        onClick = { selectedTopic = "Account" },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // FAQ Filters
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Frequently asked questions",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    CategoryChipRow(
                        items = topics,
                        selectedItem = selectedTopic,
                        labelProvider = { it },
                        onSelect = { selectedTopic = it },
                    )
                }
            }

            // FAQ Accordion list
            items(filteredFaqs, key = { it.id }) { faq ->
                FaqAccordionCard(
                    faq = faq,
                    expanded = expandedFaqId == faq.id,
                    onToggle = {
                        expandedFaqId = if (expandedFaqId == faq.id) null else faq.id
                    },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }

            // Report an issue / Contact Support form
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.border),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(ext.accentSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MailOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = "Contact support or report an issue",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = BrandConfig.SUPPORT_EMAIL,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (submitError != null) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("support_error_banner"),
                                shape = RoundedCornerShape(12.dp),
                                color = ext.errorSoft,
                                border = BorderStroke(1.dp, ext.error.copy(alpha = 0.35f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ErrorOutline,
                                        contentDescription = "Submission error",
                                        tint = ext.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = submitError.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.onErrorSoft,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        if (submittedMessage != null) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("support_success_banner"),
                                shape = RoundedCornerShape(12.dp),
                                color = ext.successSoft,
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = ext.success,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = submittedMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.onSuccessSoft,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = issueSubject,
                            onValueChange = {
                                issueSubject = it
                                submittedMessage = null
                                submitError = null
                            },
                            enabled = !isSubmitting,
                            label = { Text("Subject") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = ext.border,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("support_subject_input"),
                        )

                        OutlinedTextField(
                            value = issueMessage,
                            onValueChange = {
                                issueMessage = it
                                submittedMessage = null
                                submitError = null
                            },
                            enabled = !isSubmitting,
                            label = { Text("How can we help?") },
                            minLines = 3,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = ext.border,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("support_message_input"),
                        )

                        PrimaryButton(
                            text = when {
                                isSubmitting -> "Submitting..."
                                isCloudAuthenticated -> "Submit Support Ticket"
                                else -> "Send Message (Preview)"
                            },
                            enabled = !isSubmitting,
                            onClick = {
                                val cleanSubject = issueSubject.trim()
                                val cleanMessage = issueMessage.trim()
                                if (cleanSubject.isBlank() || cleanMessage.isBlank()) {
                                    submitError = "Please enter both a subject and message."
                                    onShowMessage("Please enter both a subject and message")
                                } else if (isCloudAuthenticated && onSubmitSupportTicket != null) {
                                    isSubmitting = true
                                    submitError = null
                                    submittedMessage = null
                                    scope.launch {
                                        try {
                                            onSubmitSupportTicket(cleanSubject, cleanMessage)
                                                .onSuccess { msg ->
                                                    submittedMessage = msg
                                                    issueSubject = ""
                                                    issueMessage = ""
                                                    onShowMessage(msg)
                                                }
                                                .onFailure { err ->
                                                    val failure = err.message ?: "Unable to submit support ticket. Please try again."
                                                    submitError = failure
                                                    onShowMessage(failure)
                                                }
                                        } finally {
                                            isSubmitting = false
                                        }
                                    }
                                } else {
                                    val previewMsg = "Preview message logged locally. Sign in to send a live support ticket."
                                    submittedMessage = previewMsg
                                    issueSubject = ""
                                    issueMessage = ""
                                    onShowMessage("Support request preview submitted")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "support_send_button",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportTopicTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun FaqAccordionCard(
    faq: FaqItem,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = AmberlyThemeDefaults.colors
    Surface(
        onClick = onToggle,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (expanded) ext.accentMuted else ext.border),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = faq.topic,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = faq.question,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse answer" else "Expand answer",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = ext.border, thickness = 1.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = faq.answer,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
