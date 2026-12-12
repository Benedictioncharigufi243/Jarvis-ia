package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.files.AttachmentProcessor
import com.example.data.model.AttachmentDraft
import com.example.data.model.JarvisMode
import com.example.data.model.UiChatMessage
import com.example.ui.components.JarvisOrb
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.components.SourceLinksRow
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.CyanBorder
import com.example.ui.theme.CyanSoft
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ErrorText
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceInput
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningText
import kotlinx.coroutines.delay

private val WELCOME_SUGGESTIONS = listOf(
    "Aide-moi à organiser ma journée.",
    "Explique-moi un concept difficile simplement.",
    "Aide-moi à planifier un projet en plusieurs étapes.",
)

private val DOCUMENT_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/msword",
    "application/zip",
    "application/x-zip-compressed",
    "text/*",
    "application/json",
    "application/xml",
)

@Composable
fun ChatScreen(
    userDisplayName: String,
    userPhotoUrl: String?,
    messages: List<UiChatMessage>,
    attachments: List<AttachmentDraft>,
    inputText: String,
    selectedMode: JarvisMode,
    isBusy: Boolean,
    isLoadingMessages: Boolean,
    isOffline: Boolean,
    isListening: Boolean,
    speakingMessageId: String?,
    errorMessage: String?,
    isGuestMode: Boolean = false,
    onInputChange: (String) -> Unit,
    onSendOrStop: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onAddAttachmentUris: (List<Uri>) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onToggleListening: () -> Unit,
    onSpeakMessage: (String, String) -> Unit,
    onRegenerateMessage: (Int) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var showAttachMenu by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(AttachmentProcessor.MAX_ATTACHMENTS)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddAttachmentUris(uris)
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddAttachmentUris(uris)
        }
    }

    val lastMsgContent = messages.lastOrNull()?.content.orEmpty()
    LaunchedEffect(messages.size, lastMsgContent.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (isOffline) {
            Surface(
                color = WarningAmber.copy(alpha = 0.9f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("offline_banner"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WifiOff,
                        contentDescription = null,
                        tint = WarningText,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.offline_banner),
                        style = MaterialTheme.typography.labelMedium,
                        color = WarningText,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLoadingMessages && messages.isEmpty() -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = CyanAccent)
                        Text(
                            text = "Chargement de la conversation…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
                messages.isEmpty() -> {
                    WelcomeHero(
                        onSuggestionClick = onSuggestionClick,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 820.dp),
                    ) {
                        itemsIndexed(
                            items = messages,
                            key = { _, item -> item.id },
                        ) { index, msg ->
                            ChatMessageRow(
                                message = msg,
                                userDisplayName = userDisplayName,
                                userPhotoUrl = userPhotoUrl,
                                isSpeaking = speakingMessageId == msg.id,
                                canRegenerate = !isBusy &&
                                    msg.role == "assistant" &&
                                    !msg.isStreaming &&
                                    index == messages.lastIndex,
                                onToggleSpeak = { onSpeakMessage(msg.id, msg.content) },
                                onRegenerate = { onRegenerateMessage(index) },
                            )
                        }
                    }
                }
            }
        }

        // Composer dock
        Column(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 10.dp),
        ) {
            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ErrorCoral.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ErrorCoral.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = ErrorText,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = onDismissError,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Fermer l'alerte",
                                tint = ErrorText,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            if (attachments.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 8.dp),
                ) {
                    attachments.forEach { item ->
                        AttachmentDraftChip(
                            item = item,
                            onRemove = { onRemoveAttachment(item.id) },
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, CyanBorder.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Box {
                        IconButton(
                            onClick = { showAttachMenu = true },
                            enabled = !isBusy,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("attach_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AttachFile,
                                contentDescription = "Joindre un fichier ou une image",
                                tint = if (isBusy) TextMuted else CyanAccent,
                            )
                        }

                        DropdownMenu(
                            expanded = showAttachMenu,
                            onDismissRequest = { showAttachMenu = false },
                            containerColor = SurfaceElevated,
                        ) {
                            DropdownMenuItem(
                                text = { Text("Photos / Images", color = TextPrimary) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Image,
                                        contentDescription = null,
                                        tint = CyanAccent,
                                    )
                                },
                                onClick = {
                                    showAttachMenu = false
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("attach_photos_option"),
                            )
                            DropdownMenuItem(
                                text = { Text("Documents (PDF, Word, ZIP, Texte)", color = TextPrimary) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Description,
                                        contentDescription = null,
                                        tint = CyanAccent,
                                    )
                                },
                                onClick = {
                                    showAttachMenu = false
                                    documentPickerLauncher.launch(DOCUMENT_MIME_TYPES)
                                },
                                modifier = Modifier.testTag("attach_docs_option"),
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleListening,
                        enabled = !isBusy,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("voice_input_button"),
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                            contentDescription = if (isListening) "Arrêter la dictée vocale" else "Dicter un message",
                            tint = when {
                                isBusy -> TextMuted
                                isListening -> ErrorCoral
                                else -> TextSecondary
                            },
                        )
                    }

                    val placeholderText = when {
                        isListening -> stringResource(R.string.composer_placeholder_listening)
                        selectedMode == JarvisMode.ADVANCED -> stringResource(R.string.composer_placeholder_advanced)
                        else -> stringResource(R.string.composer_placeholder_fast)
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = onInputChange,
                        placeholder = {
                            Text(
                                text = placeholderText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = CyanAccent,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp, max = 140.dp)
                            .testTag("message_input"),
                    )

                    val canSend = isBusy || inputText.isNotBlank() || attachments.isNotEmpty()
                    Surface(
                        onClick = onSendOrStop,
                        enabled = canSend,
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                brush = if (isBusy) {
                                    Brush.linearGradient(listOf(ErrorCoral, Color(0xFFD93B51)))
                                } else if (canSend) {
                                    Brush.linearGradient(listOf(CyanAccent, ElectricBlue))
                                } else {
                                    Brush.linearGradient(
                                        listOf(
                                            CyanAccent.copy(alpha = 0.25f),
                                            ElectricBlue.copy(alpha = 0.25f),
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                            )
                            .testTag("send_or_stop_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isBusy) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                                contentDescription = if (isBusy) "Arrêter la génération" else "Envoyer le message",
                                tint = if (isBusy) Color.White else Color(0xFF041321),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = if (isGuestMode) {
                            stringResource(R.string.guest_history_warning)
                        } else {
                            stringResource(R.string.composer_disclaimer)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = context.getString(
                        if (selectedMode == JarvisMode.ADVANCED) R.string.mode_advanced_title
                        else R.string.mode_fast_title
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = CyanAccent.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeHero(
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = 660.dp),
        ) {
            JarvisOrb()

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = stringResource(R.string.welcome_eyebrow),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = buildAnnotatedString {
                    append(stringResource(R.string.welcome_title_prefix))
                    withStyle(SpanStyle(color = CyanAccent)) {
                        append("JARVIS.")
                    }
                },
                style = MaterialTheme.typography.headlineLarge,
                color = TextPrimary,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.welcome_copy),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(26.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                WELCOME_SUGGESTIONS.forEachIndexed { index, prompt ->
                    Surface(
                        onClick = { onSuggestionClick(prompt) },
                        shape = RoundedCornerShape(12.dp),
                        color = SurfaceElevated.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, BorderLine),
                        modifier = Modifier
                            .widthIn(min = 180.dp, max = 210.dp)
                            .heightIn(min = 82.dp)
                            .testTag("suggestion_card_$index"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFC2D4E6),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier
                                    .size(16.dp)
                                    .align(Alignment.End),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentDraftChip(
    item: AttachmentDraft,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, CyanBorder),
        modifier = Modifier.widthIn(max = 240.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        ) {
            if (item.previewBitmap != null) {
                Image(
                    bitmap = item.previewBitmap.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    tint = CyanAccent,
                    modifier = Modifier.size(18.dp),
                )
            }

            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = AttachmentProcessor.formatBytes(item.sizeBytes),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TextMuted,
                )
            }

            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Retirer ${item.name}",
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatMessageRow(
    message: UiChatMessage,
    userDisplayName: String,
    userPhotoUrl: String?,
    isSpeaking: Boolean,
    canRegenerate: Boolean,
    onToggleSpeak: () -> Unit,
    onRegenerate: () -> Unit,
) {
    val isAssistant = message.role == "assistant"
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val bubbleShape = if (isAssistant) {
        RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
    } else {
        RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
    ) {
        val maxBubbleWidth = (maxWidth * 0.80f).coerceAtMost(580.dp)

        Row(
            horizontalArrangement = if (isAssistant) Arrangement.Start else Arrangement.End,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (isAssistant) {
                Image(
                    painter = painterResource(id = R.drawable.img_jarvis_orb_1797089206539),
                    contentDescription = "Avatar JARVIS",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .border(1.dp, CyanBorder, CircleShape),
                )
                Spacer(modifier = Modifier.size(8.dp))
            }

            Column(
                horizontalAlignment = if (isAssistant) Alignment.Start else Alignment.End,
                modifier = Modifier.widthIn(max = maxBubbleWidth),
            ) {
                Text(
                    text = if (isAssistant) "JARVIS" else userDisplayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isAssistant) CyanAccent.copy(alpha = 0.85f) else CyanSoft.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Spacer(modifier = Modifier.height(4.dp))

                Surface(
                    shape = bubbleShape,
                    color = if (isAssistant) SurfaceDark.copy(alpha = 0.88f) else MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isAssistant) BorderLine else CyanBorder.copy(alpha = 0.55f),
                    ),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                        if (message.isStreaming && message.content.isBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = CyanAccent,
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = "Analyse en cours…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            }
                        } else {
                            MarkdownMessageContent(
                                content = message.content,
                                attachmentItems = message.attachmentItems,
                            )
                        }

                        if (isAssistant && message.sources.isNotEmpty()) {
                            SourceLinksRow(sources = message.sources)
                        }
                    }
                }

                if (isAssistant && !message.isStreaming && message.content.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val modeLabel = message.mode?.label ?: JarvisMode.FAST.label
                        Surface(
                            shape = CircleShape,
                            color = SurfaceInput,
                            border = BorderStroke(1.dp, BorderLine),
                            modifier = Modifier.align(Alignment.CenterVertically),
                        ) {
                            Text(
                                text = modeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = CyanAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }

                        TextButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(message.content))
                                copied = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                                contentDescription = "Copier la réponse",
                                tint = TextSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.size(4.dp))
                            Text(
                                text = if (copied) "Copié" else "Copier",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                        }

                        TextButton(
                            onClick = onToggleSpeak,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = if (isSpeaking) "Arrêter la lecture" else "Écouter la réponse",
                                tint = if (isSpeaking) CyanAccent else TextSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.size(4.dp))
                            Text(
                                text = if (isSpeaking) "Stop" else "Écouter",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSpeaking) CyanAccent else TextSecondary,
                            )
                        }

                        if (canRegenerate) {
                            TextButton(
                                onClick = onRegenerate,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("regenerate_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Régénérer la réponse",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(modifier = Modifier.size(4.dp))
                                Text(
                                    text = "Régénérer",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                )
                            }
                        }
                    }
                }
            }

            if (!isAssistant) {
                Spacer(modifier = Modifier.size(8.dp))
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF18304A),
                    border = BorderStroke(1.dp, Color(0xFF284561)),
                    modifier = Modifier.size(32.dp),
                ) {
                    if (!userPhotoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = userPhotoUrl,
                            contentDescription = userDisplayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = userDisplayName.firstOrNull()?.uppercaseChar()?.toString() ?: "U",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color(0xFFC4D9EF),
                            )
                        }
                    }
                }
            }
        }
    }
}
