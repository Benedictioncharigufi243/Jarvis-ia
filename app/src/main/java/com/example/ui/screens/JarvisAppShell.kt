package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.firebase.onGoogleSignInClicked
import com.example.data.firebase.signOut
import com.example.data.model.BlueprintLimits
import com.example.data.model.ConversationSummary
import com.example.data.model.JarvisMode
import com.example.data.model.UiState
import com.example.data.model.WorkspaceView
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.CyanBorder
import com.example.ui.theme.CyanSoft
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ErrorText
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.MintStatus
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceInput
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.components.PermissionsDialog
import com.example.ui.utils.ExportHelper
import com.example.ui.utils.NotificationHelper
import com.example.ui.viewmodel.JarvisViewModel
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisAppShell(
    user: FirebaseUser?,
    viewModel: JarvisViewModel,
    onExitGuestMode: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val activeView by viewModel.activeView.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val memoryNote by viewModel.memoryNote.collectAsStateWithLifecycle()
    val attachments by viewModel.attachments.collectAsStateWithLifecycle()
    val inputText by viewModel.inputText.collectAsStateWithLifecycle()
    val convSearch by viewModel.convSearch.collectAsStateWithLifecycle()
    val selectedMode by viewModel.selectedMode.collectAsStateWithLifecycle()
    val autoSpeak by viewModel.autoSpeak.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val isLoadingMessages by viewModel.isLoadingMessages.collectAsStateWithLifecycle()
    val isOffline by viewModel.isOffline.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    val isGuestMode = viewModel.isGuestMode || user == null

    // Foreground tracking so notifications only trigger when JARVIS finishes in background
    var isAppInForeground by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isAppInForeground = true
                Lifecycle.Event.ON_PAUSE -> isAppInForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showPermissionsDialog by remember { mutableStateOf(false) }
    var askedNotifOnSend by remember { mutableStateOf(false) }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* handled */ }

    val maybeAskNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !askedNotifOnSend &&
            !NotificationHelper.hasNotificationPermission(context)
        ) {
            askedNotifOnSend = true
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val handleResponseComplete: (String) -> Unit = { reply ->
        if (!isAppInForeground) {
            NotificationHelper.notifyResponseReady(context, reply)
        }
    }

    // Lazy Text-to-Speech (avoids system IPC binding during app cold start)
    var ttsReady by remember { mutableStateOf(false) }
    var speakingMessageId by remember { mutableStateOf<String?>(null) }
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    var pendingSpeech by remember { mutableStateOf<Pair<String, String>?>(null) }

    val speakText: (String, String) -> Unit = { msgId, rawText ->
        val cleaned = ExportHelper.stripMarkdownForSpeech(rawText)
        if (cleaned.isNotBlank()) {
            val existing = ttsEngine
            if (existing == null) {
                pendingSpeech = msgId to cleaned
                lateinit var createdTts: TextToSpeech
                createdTts = TextToSpeech(context.applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        val res = createdTts.setLanguage(Locale.FRANCE)
                        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                            createdTts.setLanguage(Locale.FRENCH)
                        }
                        val mainExecutor = ContextCompat.getMainExecutor(context)
                        createdTts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                mainExecutor.execute { speakingMessageId = utteranceId }
                            }

                            override fun onDone(utteranceId: String?) {
                                mainExecutor.execute {
                                    if (speakingMessageId == utteranceId) {
                                        speakingMessageId = null
                                    }
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                mainExecutor.execute {
                                    if (speakingMessageId == utteranceId) {
                                        speakingMessageId = null
                                    }
                                }
                            }
                        })
                        mainExecutor.execute {
                            ttsReady = true
                            val queued = pendingSpeech
                            pendingSpeech = null
                            if (queued != null) {
                                speakingMessageId = queued.first
                                createdTts.speak(queued.second, TextToSpeech.QUEUE_FLUSH, null, queued.first)
                            }
                        }
                    }
                }
                ttsEngine = createdTts
            } else if (ttsReady) {
                if (speakingMessageId == msgId) {
                    existing.stop()
                    speakingMessageId = null
                } else {
                    existing.stop()
                    speakingMessageId = msgId
                    existing.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, msgId)
                }
            } else {
                pendingSpeech = msgId to cleaned
            }
        }
    }

    // Lazy Speech-to-Text (avoids system IPC binding during app cold start)
    var isListening by remember { mutableStateOf(false) }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            ttsReady = false
            pendingSpeech = null
            ttsEngine?.stop()
            ttsEngine?.shutdown()
            ttsEngine = null
            isListening = false
            speechRecognizer?.destroy()
            speechRecognizer = null
        }
    }

    val startRecognition: () -> Unit = {
        val recognizer = speechRecognizer ?: if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context).also { created ->
                created.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        isListening = false
                    }

                    override fun onError(error: Int) {
                        isListening = false
                        if (error != SpeechRecognizer.ERROR_CLIENT && error != SpeechRecognizer.ERROR_NO_MATCH) {
                            viewModel.setError("Erreur de reconnaissance vocale (code $error).")
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        isListening = false
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val transcript = matches?.firstOrNull()?.trim().orEmpty()
                        if (transcript.isNotEmpty()) {
                            val current = viewModel.inputText.value.trim()
                            val combined = if (current.isEmpty()) transcript else "$current $transcript"
                            viewModel.updateInput(combined)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                speechRecognizer = created
            }
        } else {
            null
        }

        if (recognizer == null) {
            viewModel.setError("La reconnaissance vocale n'est pas disponible sur cet appareil.")
        } else {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.startListening(intent)
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startRecognition()
        } else {
            viewModel.setError("L'autorisation microphone est requise pour la dictée vocale.")
            showPermissionsDialog = true
        }
    }

    val toggleVoiceInput: () -> Unit = {
        if (isListening) {
            speechRecognizer?.stopListening()
            isListening = false
        } else {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                startRecognition()
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    if (showPermissionsDialog) {
        PermissionsDialog(onDismiss = { showPermissionsDialog = false })
    }

    // Rename dialog state
    var renamingTarget by remember { mutableStateOf<ConversationSummary?>(null) }
    var renameText by remember { mutableStateOf("") }

    if (renamingTarget != null) {
        val target = renamingTarget!!
        AlertDialog(
            onDismissRequest = { renamingTarget = null },
            containerColor = SurfaceElevated,
            title = { Text("Renommer la conversation", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { if (it.length <= BlueprintLimits.TITLE_MAX_LENGTH) renameText = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SurfaceInput,
                        unfocusedContainerColor = SurfaceInput,
                        focusedBorderColor = CyanBorder,
                        unfocusedBorderColor = BorderLine,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_conversation_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameConversation(target.id, renameText)
                        renamingTarget = null
                    },
                    modifier = Modifier.testTag("rename_confirm_button"),
                ) {
                    Text("Valider", color = CyanAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingTarget = null }) {
                    Text("Annuler", color = TextSecondary)
                }
            },
        )
    }

    val userDisplayName = if (isGuestMode) {
        stringResource(R.string.guest_mode_label)
    } else {
        user?.displayName?.takeIf { it.isNotBlank() } ?: "Utilisateur"
    }
    val userEmail = if (isGuestMode) {
        stringResource(R.string.guest_history_warning)
    } else {
        user?.email.orEmpty()
    }
    val userPhotoUrl = user?.photoUrl?.toString()

    val currentTitle = remember(conversationsState, activeConversationId) {
        val list = (conversationsState as? UiState.Success)?.data.orEmpty()
        list.firstOrNull { it.id == activeConversationId }?.title ?: "Conversation JARVIS"
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(MidnightBg)) {
        val usePermanentDrawer = maxWidth >= 840.dp

        val drawerContent: @Composable (closeDrawer: () -> Unit) -> Unit = { closeDrawer ->
            SidebarContent(
                isGuestMode = isGuestMode,
                userDisplayName = userDisplayName,
                userEmail = userEmail,
                userPhotoUrl = userPhotoUrl,
                conversationsState = conversationsState,
                activeConversationId = activeConversationId,
                activeView = activeView,
                selectedMode = selectedMode,
                memoryHasContent = memoryNote.isNotBlank(),
                convSearch = convSearch,
                isBusy = isBusy,
                onSearchChange = viewModel::updateConvSearch,
                onNewConversation = {
                    viewModel.newConversation()
                    closeDrawer()
                },
                onSelectMode = viewModel::chooseMode,
                onSelectView = { next ->
                    viewModel.setActiveView(next)
                    closeDrawer()
                },
                onOpenPermissions = {
                    closeDrawer()
                    showPermissionsDialog = true
                },
                onSelectConversation = { id ->
                    viewModel.selectConversation(id)
                    closeDrawer()
                },
                onStartRename = { conv ->
                    renamingTarget = conv
                    renameText = conv.title
                },
                onDeleteConversation = viewModel::deleteConversation,
                onConnectGoogle = {
                    onGoogleSignInClicked(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = {},
                        onAuthError = { msg -> viewModel.setError(msg) },
                        scope = scope,
                    )
                },
                onSignOut = {
                    if (isGuestMode) {
                        onExitGuestMode()
                    } else {
                        signOut(
                            credentialManager = credentialManager,
                            scope = scope,
                            onSignOutComplete = onExitGuestMode,
                        )
                    }
                },
            )
        }

        val mainScaffold: @Composable (showMenuButton: Boolean) -> Unit = { showMenuButton ->
            Scaffold(
                containerColor = MidnightBg,
                contentWindowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = SurfaceDark.copy(alpha = 0.96f),
                            titleContentColor = TextPrimary,
                        ),
                        navigationIcon = {
                            if (showMenuButton) {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("drawer_menu_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Menu,
                                        contentDescription = "Ouvrir le menu",
                                        tint = TextPrimary,
                                    )
                                }
                            }
                        },
                        title = {
                            val sectionName = if (activeView == WorkspaceView.MEMORY) {
                                stringResource(R.string.nav_memory)
                            } else {
                                stringResource(R.string.nav_assistant)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "JARVIS",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "/",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                )
                                Text(
                                    text = sectionName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        actions = {
                            if (activeView == WorkspaceView.CHAT) {
                                IconButton(
                                    onClick = {
                                        if (autoSpeak) ttsEngine?.stop()
                                        viewModel.toggleAutoSpeak()
                                    },
                                    modifier = Modifier.testTag("autospeak_toggle"),
                                ) {
                                    Icon(
                                        imageVector = if (autoSpeak) {
                                            Icons.AutoMirrored.Filled.VolumeUp
                                        } else {
                                            Icons.AutoMirrored.Outlined.VolumeOff
                                        },
                                        contentDescription = if (autoSpeak) {
                                            "Désactiver la lecture automatique"
                                        } else {
                                            "Activer la lecture automatique"
                                        },
                                        tint = if (autoSpeak) CyanAccent else TextSecondary,
                                    )
                                }

                                if (messages.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            ExportHelper.shareMarkdown(
                                                context = context,
                                                title = currentTitle,
                                                userName = userDisplayName,
                                                messages = messages,
                                            )
                                        },
                                        modifier = Modifier.testTag("export_md_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Share,
                                            contentDescription = "Partager en Markdown",
                                            tint = TextSecondary,
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            ExportHelper.printAsPdf(
                                                context = context,
                                                title = currentTitle,
                                                userName = userDisplayName,
                                                messages = messages,
                                            )
                                        },
                                        modifier = Modifier.testTag("export_pdf_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.PictureAsPdf,
                                            contentDescription = "Exporter en PDF",
                                            tint = TextSecondary,
                                        )
                                    }
                                }

                                Surface(
                                    onClick = {
                                        val next = if (selectedMode == JarvisMode.FAST) {
                                            JarvisMode.ADVANCED
                                        } else {
                                            JarvisMode.FAST
                                        }
                                        viewModel.chooseMode(next)
                                    },
                                    shape = CircleShape,
                                    color = if (selectedMode == JarvisMode.ADVANCED) {
                                        CyanAccent.copy(alpha = 0.14f)
                                    } else {
                                        SurfaceElevated
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (selectedMode == JarvisMode.ADVANCED) CyanBorder else BorderLine,
                                    ),
                                    modifier = Modifier
                                        .padding(end = 10.dp)
                                        .testTag("topbar_mode_chip"),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (selectedMode == JarvisMode.ADVANCED) CyanAccent else MintStatus
                                                )
                                        )
                                        Text(
                                            text = if (selectedMode == JarvisMode.ADVANCED) "AVANCÉ" else "RAPIDE",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = CyanSoft,
                                        )
                                    }
                                }
                            }
                        },
                    )
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (activeView == WorkspaceView.MEMORY) {
                        MemoryScreen(
                            memoryNote = memoryNote,
                            isGuestMode = isGuestMode,
                            onSave = viewModel::saveMemoryNote,
                            onBackToChat = { viewModel.setActiveView(WorkspaceView.CHAT) },
                        )
                    } else {
                        ChatScreen(
                            userDisplayName = userDisplayName,
                            userPhotoUrl = userPhotoUrl,
                            messages = messages,
                            attachments = attachments,
                            inputText = inputText,
                            selectedMode = selectedMode,
                            isBusy = isBusy,
                            isLoadingMessages = isLoadingMessages,
                            isOffline = isOffline,
                            isListening = isListening,
                            speakingMessageId = speakingMessageId,
                            errorMessage = errorMessage,
                            isGuestMode = isGuestMode,
                            onInputChange = viewModel::updateInput,
                            onSendOrStop = {
                                if (isBusy) {
                                    viewModel.stopGeneration()
                                } else {
                                    maybeAskNotificationPermission()
                                    viewModel.submitMessage(
                                        onAutoSpeak = speakText,
                                        onResponseComplete = handleResponseComplete,
                                    )
                                }
                            },
                            onSuggestionClick = { prompt ->
                                maybeAskNotificationPermission()
                                viewModel.submitMessage(
                                    promptOverride = prompt,
                                    onAutoSpeak = speakText,
                                    onResponseComplete = handleResponseComplete,
                                )
                            },
                            onAddAttachmentUris = { uris ->
                                viewModel.addAttachmentsFromUris(context, uris)
                            },
                            onRemoveAttachment = viewModel::removeAttachment,
                            onToggleListening = toggleVoiceInput,
                            onSpeakMessage = speakText,
                            onRegenerateMessage = { idx ->
                                viewModel.regenerateResponse(
                                    assistantIndex = idx,
                                    onAutoSpeak = speakText,
                                    onResponseComplete = handleResponseComplete,
                                )
                            },
                            onDismissError = viewModel::clearError,
                        )
                    }
                }
            }
        }

        if (usePermanentDrawer) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet(
                        drawerContainerColor = SurfaceDark,
                        modifier = Modifier.width(284.dp),
                    ) {
                        drawerContent {}
                    }
                },
            ) {
                mainScaffold(false)
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = SurfaceDark,
                        modifier = Modifier.width(292.dp),
                    ) {
                        drawerContent { scope.launch { drawerState.close() } }
                    }
                },
            ) {
                mainScaffold(true)
            }
        }
    }
}

@Composable
private fun SidebarContent(
    isGuestMode: Boolean,
    userDisplayName: String,
    userEmail: String,
    userPhotoUrl: String?,
    conversationsState: UiState<List<ConversationSummary>>,
    activeConversationId: String?,
    activeView: WorkspaceView,
    selectedMode: JarvisMode,
    memoryHasContent: Boolean,
    convSearch: String,
    isBusy: Boolean,
    onSearchChange: (String) -> Unit,
    onNewConversation: () -> Unit,
    onSelectMode: (JarvisMode) -> Unit,
    onSelectView: (WorkspaceView) -> Unit,
    onOpenPermissions: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onStartRename: (ConversationSummary) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onConnectGoogle: () -> Unit,
    onSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .padding(horizontal = 14.dp, vertical = 18.dp),
    ) {
        // Brand
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_jarvis_orb_1797089206539),
                contentDescription = "JARVIS",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .border(1.dp, CyanBorder, RoundedCornerShape(11.dp)),
            )
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 2.5.sp),
                    color = TextPrimary,
                )
                Text(
                    text = stringResource(R.string.brand_subtitle),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = TextMuted,
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // New conversation button
        Surface(
            onClick = onNewConversation,
            enabled = !isBusy,
            shape = RoundedCornerShape(10.dp),
            color = CyanAccent.copy(alpha = 0.1f),
            border = BorderStroke(1.dp, CyanBorder),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("new_conversation_button"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = CyanSoft,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = stringResource(R.string.new_conversation),
                    style = MaterialTheme.typography.labelLarge,
                    color = CyanSoft,
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Mode selector
        Text(
            text = stringResource(R.string.mode_section_label),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )

        ModeOptionCard(
            title = stringResource(R.string.mode_fast_title),
            subtitle = stringResource(R.string.mode_fast_subtitle),
            icon = Icons.Default.Bolt,
            selected = selectedMode == JarvisMode.FAST,
            onClick = { onSelectMode(JarvisMode.FAST) },
            modifier = Modifier.testTag("mode_fast_card"),
        )
        Spacer(modifier = Modifier.height(6.dp))
        ModeOptionCard(
            title = stringResource(R.string.mode_advanced_title),
            subtitle = stringResource(R.string.mode_advanced_subtitle),
            icon = Icons.Default.AutoAwesome,
            selected = selectedMode == JarvisMode.ADVANCED,
            onClick = { onSelectMode(JarvisMode.ADVANCED) },
            modifier = Modifier.testTag("mode_advanced_card"),
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Workspace
        Text(
            text = stringResource(R.string.workspace_section_label),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )

        WorkspaceNavItem(
            label = stringResource(R.string.nav_assistant),
            icon = Icons.AutoMirrored.Filled.Chat,
            selected = activeView == WorkspaceView.CHAT,
            badgeText = null,
            onClick = { onSelectView(WorkspaceView.CHAT) },
            modifier = Modifier.testTag("nav_assistant_item"),
        )
        Spacer(modifier = Modifier.height(4.dp))
        WorkspaceNavItem(
            label = stringResource(R.string.nav_memory),
            icon = Icons.Default.Psychology,
            selected = activeView == WorkspaceView.MEMORY,
            badgeText = if (memoryHasContent) "ACTIF" else "PERSO",
            onClick = { onSelectView(WorkspaceView.MEMORY) },
            modifier = Modifier.testTag("nav_memory_item"),
        )
        Spacer(modifier = Modifier.height(4.dp))
        WorkspaceNavItem(
            label = stringResource(R.string.nav_permissions),
            icon = Icons.Outlined.VerifiedUser,
            selected = false,
            badgeText = null,
            onClick = onOpenPermissions,
            modifier = Modifier.testTag("nav_permissions_item"),
        )

        Spacer(modifier = Modifier.height(16.dp))

        // History
        Text(
            text = stringResource(R.string.history_section_label),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )

        OutlinedTextField(
            value = convSearch,
            onValueChange = onSearchChange,
            singleLine = true,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(16.dp),
                )
            },
            placeholder = {
                Text(
                    text = stringResource(R.string.search_conversations_placeholder),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SurfaceInput,
                unfocusedContainerColor = SurfaceInput,
                focusedBorderColor = CyanBorder,
                unfocusedBorderColor = BorderLine,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("history_search_input"),
        )

        Spacer(modifier = Modifier.height(8.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (conversationsState) {
                is UiState.Loading -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = CyanAccent)
                    }
                }
                is UiState.Error -> {
                    Text(
                        text = conversationsState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorText,
                        modifier = Modifier.padding(8.dp),
                    )
                }
                is UiState.Success -> {
                    val q = convSearch.trim().lowercase()
                    val filtered = remember(conversationsState.data, q) {
                        if (q.isEmpty()) conversationsState.data
                        else conversationsState.data.filter { it.title.lowercase().contains(q) }
                    }
                    if (filtered.isEmpty()) {
                        Text(
                            text = if (q.isNotEmpty()) {
                                stringResource(R.string.no_search_results)
                            } else {
                                stringResource(R.string.no_conversations)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            modifier = Modifier.padding(8.dp),
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(filtered, key = { it.id }) { conv ->
                                val isSelected = conv.id == activeConversationId && activeView == WorkspaceView.CHAT
                                Surface(
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (isSelected) CyanAccent.copy(alpha = 0.1f) else Color.Transparent,
                                    border = if (isSelected) BorderStroke(1.dp, CyanBorder) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isBusy) { onSelectConversation(conv.id) }
                                        .testTag("conversation_row_${conv.id}"),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                    ) {
                                        Text(
                                            text = conv.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isSelected) TextPrimary else TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { onStartRename(conv) },
                                            enabled = !isBusy,
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Edit,
                                                contentDescription = "Renommer ${conv.title}",
                                                tint = TextMuted,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteConversation(conv.id) },
                                            enabled = !isBusy,
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Supprimer ${conv.title}",
                                                tint = ErrorCoral.copy(alpha = 0.85f),
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = BorderLine, modifier = Modifier.padding(vertical = 10.dp))

        // Bottom user card + Sign out
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, BorderLine),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF18304A),
                    modifier = Modifier.size(34.dp),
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
                                color = TextPrimary,
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = userDisplayName,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (userEmail.isNotBlank()) {
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (isGuestMode) {
            TextButton(
                onClick = onConnectGoogle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("guest_connect_google_button"),
            ) {
                Text(
                    text = stringResource(R.string.guest_connect_google),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = CyanAccent,
                )
            }
        }

        TextButton(
            onClick = onSignOut,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("logout_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Logout,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = if (isGuestMode) stringResource(R.string.guest_exit) else stringResource(R.string.logout),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun ModeOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) CyanAccent.copy(alpha = 0.1f) else SurfaceCard.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, if (selected) CyanBorder else BorderLine),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) CyanAccent else TextSecondary,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) TextPrimary else TextSecondary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(CyanAccent)
                )
            }
        }
    }
}

@Composable
private fun WorkspaceNavItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    badgeText: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) CyanAccent.copy(alpha = 0.1f) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, CyanBorder.copy(alpha = 0.5f)) else null,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) CyanAccent else TextSecondary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) TextPrimary else TextSecondary,
                modifier = Modifier.weight(1f),
            )
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = CyanAccent.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = CyanAccent,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}
