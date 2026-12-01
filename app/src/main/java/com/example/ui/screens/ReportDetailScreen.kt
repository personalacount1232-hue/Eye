package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.CivicDepartmentContact
import com.example.model.CivicReport
import com.example.model.FlagReason
import com.example.model.ReportComment
import com.example.model.ReportStatus
import com.example.model.UiState
import com.example.ui.components.Base64Photo
import com.example.ui.components.SeverityBadge
import com.example.ui.components.StatusPill
import com.example.util.PdfComplaintGenerator
import com.example.viewmodel.ReportDetailViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportDetailScreen(
    viewModel: ReportDetailViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val reportState by viewModel.reportState.collectAsStateWithLifecycle()
    val commentsState by viewModel.commentsState.collectAsStateWithLifecycle()
    val hasUpvoted by viewModel.hasUpvoted.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var commentText by remember { mutableStateOf("") }
    var replyingTo by remember { mutableStateOf<ReportComment?>(null) }
    var showFlagDialog by remember { mutableStateOf(false) }
    var showGovSheet by remember { mutableStateOf(false) }

    LaunchedEffect(actionMessage) {
        actionMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Civic Report") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val currentReport = (reportState as? UiState.Success)?.data
                    if (currentReport != null) {
                        IconButton(
                            onClick = {
                                val shareBody = buildString {
                                    appendLine("CommunityEye Civic Alert: ${currentReport.headline}")
                                    appendLine("Category: ${currentReport.categoryEnum.label} (${currentReport.statusEnum.label})")
                                    appendLine("Location: ${currentReport.locationLabel}")
                                    appendLine(String.format(Locale.US, "GPS: %.5f, %.5f", currentReport.latitude, currentReport.longitude))
                                    if (currentReport.description.isNotBlank()) {
                                        appendLine()
                                        appendLine(currentReport.description)
                                    }
                                }
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, currentReport.headline)
                                    putExtra(Intent.EXTRA_TEXT, shareBody)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share Civic Report"))
                            },
                            modifier = Modifier.testTag("share_report_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.action_share))
                        }
                        IconButton(
                            onClick = { showFlagDialog = true },
                            modifier = Modifier.testTag("flag_report_button")
                        ) {
                            Icon(Icons.Default.Flag, contentDescription = stringResource(R.string.action_flag))
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        when (val state = reportState) {
            is UiState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(state.message, color = MaterialTheme.colorScheme.error)
                }
            }
            is UiState.Success -> {
                val report = state.data
                if (report == null) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(innerPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("This report is no longer available.")
                    }
                } else {
                    val comments = (commentsState as? UiState.Success)?.data ?: emptyList()

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item {
                                if (!report.photoBase64.isNullOrBlank()) {
                                    Base64Photo(
                                        photoBase64 = report.photoBase64,
                                        contentDescription = "Evidence photo for ${report.headline}",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(230.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                    )
                                    Spacer(Modifier.height(10.dp))
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(status = report.statusEnum)
                                    SeverityBadge(severity = report.severityEnum)
                                    if (report.locationFuzzed) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    Icons.Default.Security,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text("Fuzzed Pin", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                Text(report.headline, style = MaterialTheme.typography.headlineSmall)

                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.LocationOn,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%s (%.4f, %.4f)",
                                            report.locationLabel,
                                            report.latitude,
                                            report.longitude
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                val dateStr = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.US)
                                    .format(report.createdAt?.toDate() ?: Date())
                                Text(
                                    text = "Posted by ${report.authorDisplayName} on $dateStr",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (report.description.isNotBlank()) {
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = report.description,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                            }

                            // Primary Civic Actions Row
                            item {
                                val upvoteContainer by animateColorAsState(
                                    targetValue = if (hasUpvoted) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    label = "upvote_bg"
                                )
                                val upvoteContent = if (hasUpvoted) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = viewModel::toggleUpvote,
                                            enabled = !isBusy,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = upvoteContainer,
                                                contentColor = upvoteContent
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(50.dp)
                                                .testTag("upvote_second_button")
                                        ) {
                                            Icon(Icons.Default.ThumbUp, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (hasUpvoted) "Seconded (${report.upvoteCount})" else "Second (${report.upvoteCount})"
                                            )
                                        }

                                        Button(
                                            onClick = { showGovSheet = true },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.secondary,
                                                contentColor = MaterialTheme.colorScheme.onSecondary
                                            ),
                                            modifier = Modifier
                                                .weight(1.3f)
                                                .height(50.dp)
                                                .testTag("report_to_gov_button")
                                        ) {
                                            Icon(Icons.Default.AccountBalance, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(stringResource(R.string.action_report_gov))
                                        }
                                    }

                                    // Community Status Progression
                                    if (report.statusEnum != ReportStatus.RESOLVED) {
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Text(
                                                    text = "Update Community Status",
                                                    style = MaterialTheme.typography.titleSmall
                                                )
                                                Spacer(Modifier.height(8.dp))
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    if (report.statusEnum == ReportStatus.OPEN) {
                                                        OutlinedButton(
                                                            onClick = { viewModel.updateStatus(ReportStatus.IN_PROGRESS) },
                                                            enabled = !isBusy,
                                                            modifier = Modifier.testTag("mark_in_progress_button")
                                                        ) {
                                                            Text("Mark In Progress")
                                                        }
                                                    }
                                                    Button(
                                                        onClick = { viewModel.updateStatus(ReportStatus.RESOLVED) },
                                                        enabled = !isBusy,
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = MaterialTheme.colorScheme.tertiary
                                                        ),
                                                        modifier = Modifier.testTag("mark_resolved_button")
                                                    ) {
                                                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text("Mark Cleaned / Resolved")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                HorizontalDivider()
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Community Discussion (${comments.size})",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }

                            if (comments.isEmpty()) {
                                item {
                                    Text(
                                        text = "No updates yet. Share if you saw this issue or are organizing a cleanup.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                val topLevel = comments.filter { it.parentCommentId.isNullOrBlank() }
                                val repliesByParent = comments.filter { !it.parentCommentId.isNullOrBlank() }
                                    .groupBy { it.parentCommentId!! }

                                items(topLevel, key = { it.id }) { parent ->
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CommentCard(
                                            comment = parent,
                                            isReply = false,
                                            onReplyClick = { replyingTo = parent }
                                        )
                                        repliesByParent[parent.id].orEmpty().forEach { reply ->
                                            CommentCard(
                                                comment = reply,
                                                isReply = true,
                                                onReplyClick = { replyingTo = parent }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Comment Composer Bar
                        Surface(tonalElevation = 3.dp) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                if (replyingTo != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Replying to ${replyingTo?.authorName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        TextButton(onClick = { replyingTo = null }) {
                                            Text("Cancel")
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = commentText,
                                        onValueChange = { commentText = it.take(500) },
                                        placeholder = { Text("Add an update or reply...") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("comment_input")
                                    )
                                    IconButton(
                                        onClick = {
                                            val body = commentText.trim()
                                            if (body.isNotEmpty()) {
                                                viewModel.addComment(body, replyingTo?.id) {
                                                    commentText = ""
                                                    replyingTo = null
                                                }
                                            }
                                        },
                                        enabled = commentText.isNotBlank() && !isBusy,
                                        modifier = Modifier.testTag("send_comment_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send comment")
                                    }
                                }
                            }
                        }
                    }

                    if (showFlagDialog) {
                        FlagReportDialog(
                            onDismiss = { showFlagDialog = false },
                            onSubmit = { reason, details ->
                                showFlagDialog = false
                                viewModel.flagReport(report.flagCount, reason, details)
                            }
                        )
                    }

                    if (showGovSheet) {
                        val departments = remember(report.category) {
                            viewModel.getSuggestedDepartments(report)
                        }
                        val senderName = Firebase.auth.currentUser?.displayName ?: "CommunityEye Resident"
                        GovActionBottomSheet(
                            report = report,
                            departments = departments,
                            buildEmailBody = { dept ->
                                viewModel.buildFormalEmailBody(report, dept, senderName)
                            },
                            onDismiss = { showGovSheet = false },
                            onSendEmailWithPdf = { dept, recipientEmail, emailBody ->
                                val pdfUri = PdfComplaintGenerator.generateComplaintPdf(
                                    context = context,
                                    report = report,
                                    department = dept.copy(email = recipientEmail),
                                    senderName = senderName
                                )
                                val emailIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/pdf"
                                    putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail))
                                    putExtra(
                                        Intent.EXTRA_SUBJECT,
                                        "[CommunityEye Civic Report] ${report.headline} (${report.locationLabel})"
                                    )
                                    putExtra(Intent.EXTRA_TEXT, emailBody)
                                    putExtra(Intent.EXTRA_STREAM, pdfUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(
                                    Intent.createChooser(emailIntent, "Send Formal Government Complaint")
                                )
                                showGovSheet = false
                            },
                            onExportPdfOnly = { dept, recipientEmail ->
                                val pdfUri = PdfComplaintGenerator.generateComplaintPdf(
                                    context = context,
                                    report = report,
                                    department = dept.copy(email = recipientEmail),
                                    senderName = senderName
                                )
                                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(pdfUri, "application/pdf")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(
                                    Intent.createChooser(viewIntent, "Open Complaint PDF")
                                )
                                showGovSheet = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentCard(
    comment: ReportComment,
    isReply: Boolean,
    onReplyClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isReply) 24.dp else 0.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isReply) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = comment.authorName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onReplyClick, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reply", style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(text = comment.body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun FlagReportDialog(
    onDismiss: () -> Unit,
    onSubmit: (FlagReason, String) -> Unit
) {
    var selectedReason by remember { mutableStateOf(FlagReason.SPAM) }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Flag Report for Moderation") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlagReason.entries.forEach { reason ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(
                            selected = selectedReason == reason,
                            onClick = { selectedReason = reason }
                        )
                        Text(reason.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(500) },
                    label = { Text("Additional details (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedReason, details) },
                modifier = Modifier.testTag("confirm_flag_button")
            ) {
                Text("Submit Flag")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GovActionBottomSheet(
    report: CivicReport,
    departments: List<CivicDepartmentContact>,
    buildEmailBody: (CivicDepartmentContact) -> String,
    onDismiss: () -> Unit,
    onSendEmailWithPdf: (CivicDepartmentContact, String, String) -> Unit,
    onExportPdfOnly: (CivicDepartmentContact, String) -> Unit
) {
    var selectedDept by remember { mutableStateOf(departments.first()) }
    var recipientEmail by remember(selectedDept) { mutableStateOf(selectedDept.email) }
    var emailBody by remember(selectedDept) { mutableStateOf(buildEmailBody(selectedDept)) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Report to Government",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Select a local authority contact below. CommunityEye bundles the privacy-redacted photo, GPS coordinates, and timestamp into a formal PDF complaint.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text("Local Contact Directory", style = MaterialTheme.typography.titleSmall)
            departments.take(4).forEach { dept ->
                FilterChip(
                    selected = selectedDept.id == dept.id,
                    onClick = { selectedDept = dept },
                    label = { Text("${dept.departmentName} (${dept.phone})") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(selectedDept.departmentName, style = MaterialTheme.typography.titleSmall)
                    Text(selectedDept.escalationNote, style = MaterialTheme.typography.bodySmall)
                    Text("Phone: ${selectedDept.phone}", style = MaterialTheme.typography.labelSmall)
                }
            }

            OutlinedTextField(
                value = recipientEmail,
                onValueChange = { recipientEmail = it },
                label = { Text("Recipient Authority Email") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gov_recipient_email_input")
            )

            OutlinedTextField(
                value = emailBody,
                onValueChange = { emailBody = it },
                label = { Text("Auto-Generated Formal Letter") },
                minLines = 5,
                maxLines = 8,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gov_letter_body_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onExportPdfOnly(selectedDept, recipientEmail) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("export_pdf_only_button")
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("View PDF")
                }
                Button(
                    onClick = { onSendEmailWithPdf(selectedDept, recipientEmail, emailBody) },
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                        .testTag("send_gov_email_button")
                ) {
                    Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Email + PDF")
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
