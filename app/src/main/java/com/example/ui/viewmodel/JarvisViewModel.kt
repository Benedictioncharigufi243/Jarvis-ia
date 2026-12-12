package com.example.ui.viewmodel

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamEvent
import com.example.data.ai.JarvisAiRepository
import com.example.data.files.AttachmentProcessor
import com.example.data.firebase.JarvisFirestoreRepository
import com.example.data.model.AttachmentDraft
import com.example.data.model.AttachmentPreviewItem
import com.example.data.model.ConversationSummary
import com.example.data.model.JarvisMode
import com.example.data.model.ProcessedPart
import com.example.data.model.SourceLink
import com.example.data.model.UiChatMessage
import com.example.data.model.UiState
import com.example.data.model.WorkspaceView
import com.example.data.prefs.JarvisPreferences
import com.example.data.model.BlueprintLimits
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "JarvisViewModel"

class JarvisViewModel(
    private val currentUserId: String?,
    private val firebaseUser: FirebaseUser?,
    private val firestoreRepository: JarvisFirestoreRepository?,
    private val aiRepository: JarvisAiRepository,
    private val preferences: JarvisPreferences,
    appContext: Context,
) : ViewModel() {

    val isGuestMode: Boolean =
        currentUserId.isNullOrBlank() || firebaseUser == null || firestoreRepository == null

    private val _guestConversations = MutableStateFlow<List<ConversationSummary>>(emptyList())
    private val _guestMessages = mutableMapOf<String, List<UiChatMessage>>()

    val conversationsState: StateFlow<UiState<List<ConversationSummary>>> =
        if (isGuestMode) {
            _guestConversations
                .map<List<ConversationSummary>, UiState<List<ConversationSummary>>> { UiState.Success(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000L),
                    initialValue = UiState.Success(emptyList()),
                )
        } else {
            firestoreRepository!!.observeConversations(currentUserId!!)
                .map<List<ConversationSummary>, UiState<List<ConversationSummary>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing conversations", rootError)
                    emit(UiState.Error(rootError.localizedMessage ?: "Impossible de charger l'historique."))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000L),
                    initialValue = UiState.Loading,
                )
        }

    val selectedMode: StateFlow<JarvisMode> = preferences.selectedMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), JarvisMode.FAST)

    val autoSpeak: StateFlow<Boolean> = preferences.autoSpeak
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    private val _activeView = MutableStateFlow(WorkspaceView.CHAT)
    val activeView: StateFlow<WorkspaceView> = _activeView.asStateFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _messages = MutableStateFlow<List<UiChatMessage>>(emptyList())
    val messages: StateFlow<List<UiChatMessage>> = _messages.asStateFlow()

    private val _memoryNote = MutableStateFlow("")
    val memoryNote: StateFlow<String> = _memoryNote.asStateFlow()

    private val _attachments = MutableStateFlow<List<AttachmentDraft>>(emptyList())
    val attachments: StateFlow<List<AttachmentDraft>> = _attachments.asStateFlow()

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _convSearch = MutableStateFlow("")
    val convSearch: StateFlow<String> = _convSearch.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _isLoadingMessages = MutableStateFlow(false)
    val isLoadingMessages: StateFlow<Boolean> = _isLoadingMessages.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private var streamJob: Job? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        if (!isGuestMode) {
            initProfile()
        }
        observeNetwork(appContext.applicationContext)
    }

    private fun initProfile() {
        val user = firebaseUser ?: return
        val repo = firestoreRepository ?: return
        viewModelScope.launch {
            repo.ensureUserProfile(user)
                .onSuccess { note -> _memoryNote.value = note }
                .onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Erreur d'initialisation du profil."
                }
        }
    }

    private fun observeNetwork(context: Context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        connectivityManager = cm
        val activeCaps = cm.getNetworkCapabilities(cm.activeNetwork)
        _isOffline.value = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                _isOffline.value = false
            }

            override fun onLost(network: Network) {
                val caps = cm.getNetworkCapabilities(cm.activeNetwork)
                _isOffline.value = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
            }
        }
        networkCallback = callback
        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            // Ignore if restricted
        }
    }

    override fun onCleared() {
        super.onCleared()
        streamJob?.cancel()
        val cm = connectivityManager
        val cb = networkCallback
        if (cm != null && cb != null) {
            try {
                cm.unregisterNetworkCallback(cb)
            } catch (_: Exception) {
                // Ignore
            }
        }
    }

    fun setActiveView(view: WorkspaceView) {
        _activeView.value = view
    }

    fun updateInput(text: String) {
        _inputText.value = text
    }

    fun updateConvSearch(query: String) {
        _convSearch.value = query
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun setError(message: String) {
        _errorMessage.value = message
    }

    fun chooseMode(mode: JarvisMode) {
        _errorMessage.value = null
        viewModelScope.launch {
            preferences.setSelectedMode(mode)
        }
    }

    fun toggleAutoSpeak() {
        viewModelScope.launch {
            preferences.setAutoSpeak(!autoSpeak.value)
        }
    }

    fun newConversation() {
        if (_isBusy.value) return
        _messages.value = emptyList()
        _activeConversationId.value = null
        _attachments.value = emptyList()
        _errorMessage.value = null
        _activeView.value = WorkspaceView.CHAT
    }

    fun selectConversation(conversationId: String) {
        if (_isBusy.value) return
        _errorMessage.value = null
        _activeView.value = WorkspaceView.CHAT
        if (isGuestMode) {
            _activeConversationId.value = conversationId
            _messages.value = _guestMessages[conversationId].orEmpty()
            return
        }
        val uid = currentUserId ?: return
        val repo = firestoreRepository ?: return
        _isLoadingMessages.value = true
        viewModelScope.launch {
            repo.loadConversationMessages(uid, conversationId)
                .onSuccess { loaded ->
                    _activeConversationId.value = conversationId
                    _messages.value = loaded
                }
                .onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Impossible de charger la conversation."
                }
            _isLoadingMessages.value = false
        }
    }

    fun renameConversation(conversationId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        if (isGuestMode) {
            val safe = trimmed.replace(Regex("\\s+"), " ").take(BlueprintLimits.TITLE_MAX_LENGTH)
            _guestConversations.value = _guestConversations.value.map {
                if (it.id == conversationId) it.copy(title = safe, updatedAt = Timestamp.now()) else it
            }
            return
        }
        val uid = currentUserId ?: return
        val repo = firestoreRepository ?: return
        viewModelScope.launch {
            repo.renameConversation(uid, conversationId, trimmed)
                .onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Impossible de renommer la conversation."
                }
        }
    }

    fun deleteConversation(conversationId: String) {
        if (_isBusy.value) return
        _errorMessage.value = null
        if (isGuestMode) {
            _guestMessages.remove(conversationId)
            _guestConversations.value = _guestConversations.value.filterNot { it.id == conversationId }
            if (_activeConversationId.value == conversationId) {
                newConversation()
            }
            return
        }
        val uid = currentUserId ?: return
        val repo = firestoreRepository ?: return
        viewModelScope.launch {
            repo.deleteConversation(uid, conversationId)
                .onSuccess {
                    if (_activeConversationId.value == conversationId) {
                        newConversation()
                    }
                }
                .onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Impossible de supprimer la conversation."
                }
        }
    }

    suspend fun saveMemoryNote(nextNote: String): Result<String> {
        if (isGuestMode) {
            val safe = nextNote.trim().take(BlueprintLimits.MEMORY_NOTE_MAX_LENGTH)
            _memoryNote.value = safe
            return Result.success(safe)
        }
        val uid = currentUserId ?: return Result.failure(IllegalStateException("Non connecté"))
        val repo = firestoreRepository ?: return Result.failure(IllegalStateException("Stockage indisponible"))
        val result = repo.saveUserMemoryNote(uid, nextNote)
        result.onSuccess { saved ->
            _memoryNote.value = saved
        }
        return result
    }

    private fun saveGuestExchange(
        conversationId: String,
        isNewConversation: Boolean,
        titleSource: String,
        mode: JarvisMode,
        updatedMessages: List<UiChatMessage>,
    ) {
        _guestMessages[conversationId] = updatedMessages
        val now = Timestamp.now()
        val safeTitle = titleSource.trim()
            .replace(Regex("\\s+"), " ")
            .ifEmpty { "Nouvelle conversation" }
            .take(BlueprintLimits.TITLE_MAX_LENGTH)

        val currentList = _guestConversations.value.toMutableList()
        val existingIdx = currentList.indexOfFirst { it.id == conversationId }
        val updatedSummary = if (existingIdx >= 0 && !isNewConversation) {
            currentList.removeAt(existingIdx).copy(
                lastMode = mode.wireValue,
                messageCount = updatedMessages.size.toLong(),
                updatedAt = now,
            )
        } else {
            ConversationSummary(
                id = conversationId,
                ownerId = "guest",
                title = safeTitle,
                lastMode = mode.wireValue,
                messageCount = updatedMessages.size.toLong(),
                createdAt = now,
                updatedAt = now,
            )
        }
        currentList.add(0, updatedSummary)
        _guestConversations.value = currentList
    }

    fun addAttachmentsFromUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty() || _isBusy.value) return
        _errorMessage.value = null
        viewModelScope.launch {
            AttachmentProcessor.processPickedUris(context, uris, _attachments.value)
                .onSuccess { added ->
                    if (added.isNotEmpty()) {
                        _attachments.value = _attachments.value + added
                        if (selectedMode.value != JarvisMode.ADVANCED) {
                            preferences.setSelectedMode(JarvisMode.ADVANCED)
                        }
                    }
                }
                .onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Erreur lors de la lecture du fichier."
                }
        }
    }

    fun removeAttachment(id: String) {
        _attachments.value = _attachments.value.filterNot { it.id == id }
    }

    fun stopGeneration() {
        streamJob?.cancel()
    }

    fun submitMessage(
        promptOverride: String? = null,
        onAutoSpeak: (messageId: String, text: String) -> Unit,
        onResponseComplete: (String) -> Unit = {},
    ) {
        val clean = (promptOverride ?: _inputText.value).trim()
        val activeAttachments = _attachments.value
        if ((clean.isEmpty() && activeAttachments.isEmpty()) || _isBusy.value) return
        if (clean.length > 12_000) {
            _errorMessage.value = "Le message doit contenir au maximum 12 000 caractères."
            return
        }

        _activeView.value = WorkspaceView.CHAT
        val effectiveMode = if (activeAttachments.isNotEmpty()) JarvisMode.ADVANCED else selectedMode.value
        val existingConvId = _activeConversationId.value
        val isNewConversation = existingConvId == null
        val activeConvId = existingConvId ?: (firestoreRepository?.newConversationId() ?: UUID.randomUUID().toString())
        val priorMessages = _messages.value

        val attachmentNames = activeAttachments.map { it.name }
        val attachmentItems = activeAttachments.map {
            AttachmentPreviewItem(
                name = it.name,
                sizeBytes = it.sizeBytes,
                mimeType = it.mimeType,
                previewBitmap = it.previewBitmap,
            )
        }
        val allAttachmentParts: List<ProcessedPart> = activeAttachments.flatMap { it.parts }

        val displayUserContent = if (attachmentNames.isNotEmpty()) {
            val prefix = "[Pièces jointes : ${attachmentNames.joinToString(", ")}]"
            if (clean.isNotEmpty()) "$prefix\n\n$clean" else prefix
        } else {
            clean
        }

        val now = System.currentTimeMillis()
        val tempUserId = "temp_user_$now"
        val tempAssistantId = "streaming_$now"

        if (promptOverride == null) {
            _inputText.value = ""
        }
        _attachments.value = emptyList()
        _errorMessage.value = null
        _messages.value = priorMessages + listOf(
            UiChatMessage(
                id = tempUserId,
                role = "user",
                content = displayUserContent,
                attachmentItems = attachmentItems,
                rawPrompt = clean,
                rawParts = allAttachmentParts,
            ),
            UiChatMessage(
                id = tempAssistantId,
                role = "assistant",
                content = "",
                mode = effectiveMode,
                isStreaming = true,
            ),
        )
        _isBusy.value = true

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            var latestStreamedText = ""
            var latestModelUsed = if (effectiveMode == JarvisMode.ADVANCED) "gemini-4-hydrogen" else "gemini-3.5-flash-lite"

            try {
                var completedEvent: AiStreamEvent.Completed? = null
                aiRepository.streamChatReply(
                    promptText = clean,
                    history = priorMessages,
                    requestedMode = effectiveMode,
                    attachmentParts = allAttachmentParts,
                    memoryNote = _memoryNote.value,
                ).collect { evt ->
                    when (evt) {
                        is AiStreamEvent.Delta -> {
                            latestStreamedText = evt.accumulatedText
                            latestModelUsed = evt.modelUsed
                            _messages.value = _messages.value.map { msg ->
                                if (msg.id == tempAssistantId) {
                                    msg.copy(content = evt.accumulatedText, modelUsed = evt.modelUsed)
                                } else msg
                            }
                        }
                        is AiStreamEvent.Completed -> {
                            completedEvent = evt
                        }
                    }
                }

                val done = completedEvent
                val finalReply = (done?.reply ?: latestStreamedText).trim()
                val returnedSources = done?.sources.orEmpty()
                val finalMode = done?.effectiveMode ?: effectiveMode
                val finalModel = done?.modelUsed ?: latestModelUsed
                val titleCandidate = clean.ifEmpty { attachmentNames.firstOrNull() ?: "Analyse de fichiers" }

                _activeConversationId.value = activeConvId

                val (finalUserId, finalAssistantId) = if (!isGuestMode && firestoreRepository != null && currentUserId != null) {
                    val persistedReply = if (returnedSources.isNotEmpty()) {
                        "$finalReply\n\nSources :\n${returnedSources.joinToString("\n") { "- ${it.title} : ${it.uri}" }}"
                    } else {
                        finalReply
                    }
                    val saveRes = firestoreRepository.saveExchange(
                        uid = currentUserId,
                        conversationId = activeConvId,
                        isNewConversation = isNewConversation,
                        titleSource = titleCandidate,
                        userContent = displayUserContent,
                        assistantContent = persistedReply,
                        mode = finalMode,
                        modelUsed = finalModel,
                        previousMessageCount = if (isNewConversation) 0 else priorMessages.size,
                    )
                    saveRes.onFailure { err ->
                        _errorMessage.value = err.localizedMessage ?: "Synchronisation Firestore impossible."
                    }
                    val ids = saveRes.getOrNull()
                    (ids?.first ?: tempUserId) to (ids?.second ?: tempAssistantId)
                } else {
                    "guest_user_$now" to "guest_assistant_$now"
                }

                val nextMessages = _messages.value.map { msg ->
                    when (msg.id) {
                        tempUserId -> msg.copy(id = finalUserId)
                        tempAssistantId -> msg.copy(
                            id = finalAssistantId,
                            content = finalReply,
                            mode = finalMode,
                            modelUsed = finalModel,
                            sources = returnedSources,
                            isStreaming = false,
                        )
                        else -> msg
                    }
                }
                _messages.value = nextMessages

                if (isGuestMode) {
                    saveGuestExchange(
                        conversationId = activeConvId,
                        isNewConversation = isNewConversation,
                        titleSource = titleCandidate,
                        mode = finalMode,
                        updatedMessages = nextMessages,
                    )
                }

                if (finalReply.isNotBlank()) {
                    onResponseComplete(finalReply)
                    if (autoSpeak.value) {
                        onAutoSpeak(finalAssistantId, finalReply)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI generation timed out", e)
                _messages.value = _messages.value.filterNot { it.id == tempAssistantId }
                _errorMessage.value = "Délai dépassé lors de la réponse de JARVIS. Réessaie."
            } catch (e: CancellationException) {
                val partial = latestStreamedText.trim()
                if (partial.isNotEmpty()) {
                    _activeConversationId.value = activeConvId
                    val titleCandidate = clean.ifEmpty { attachmentNames.firstOrNull() ?: "Analyse de fichiers" }
                    val savedIds = if (!isGuestMode && firestoreRepository != null && currentUserId != null) {
                        firestoreRepository.saveExchange(
                            uid = currentUserId,
                            conversationId = activeConvId,
                            isNewConversation = isNewConversation,
                            titleSource = titleCandidate,
                            userContent = displayUserContent,
                            assistantContent = partial,
                            mode = effectiveMode,
                            modelUsed = latestModelUsed,
                            previousMessageCount = if (isNewConversation) 0 else priorMessages.size,
                        ).getOrNull()
                    } else {
                        null
                    }
                    val nextMessages = _messages.value.map { msg ->
                        when (msg.id) {
                            tempUserId -> msg.copy(id = savedIds?.first ?: tempUserId)
                            tempAssistantId -> msg.copy(
                                id = savedIds?.second ?: tempAssistantId,
                                content = partial,
                                isStreaming = false,
                            )
                            else -> msg
                        }
                    }
                    _messages.value = nextMessages
                    if (isGuestMode) {
                        saveGuestExchange(
                            conversationId = activeConvId,
                            isNewConversation = isNewConversation,
                            titleSource = titleCandidate,
                            mode = effectiveMode,
                            updatedMessages = nextMessages,
                        )
                    }
                } else {
                    _messages.value = _messages.value.filterNot { it.id == tempAssistantId }
                }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI generation failed", e)
                _messages.value = _messages.value.filterNot { it.id == tempAssistantId }
                _errorMessage.value = e.localizedMessage ?: "Le service IA est momentanément indisponible."
            } finally {
                _isBusy.value = false
                streamJob = null
            }
        }
    }

    fun regenerateResponse(
        assistantIndex: Int,
        onAutoSpeak: (messageId: String, text: String) -> Unit,
        onResponseComplete: (String) -> Unit = {},
    ) {
        if (_isBusy.value) return
        val currentList = _messages.value
        val targetAssistant = currentList.getOrNull(assistantIndex) ?: return
        if (targetAssistant.role != "assistant") return

        var userIndex = -1
        for (i in assistantIndex - 1 downTo 0) {
            if (currentList[i].role == "user") {
                userIndex = i
                break
            }
        }
        if (userIndex < 0) return

        val userMsg = currentList[userIndex]
        val promptText = userMsg.rawPrompt
            ?: userMsg.content.replace(Regex("^\\[Pièces jointes\\s*:\\s*[^\\]]+\\]\\s*"), "")
        val rawParts = userMsg.rawParts
        val effectiveMode = if (rawParts.isNotEmpty()) JarvisMode.ADVANCED else selectedMode.value
        val historyBeforeUser = currentList.take(userIndex)
        val tempStreamId = "streaming_regen_${System.currentTimeMillis()}"

        _errorMessage.value = null
        _messages.value = currentList.mapIndexed { idx, msg ->
            if (idx == assistantIndex) {
                msg.copy(
                    id = tempStreamId,
                    content = "",
                    sources = emptyList(),
                    mode = effectiveMode,
                    isStreaming = true,
                )
            } else msg
        }
        _isBusy.value = true

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            var latestStreamedText = ""
            try {
                var completedEvent: AiStreamEvent.Completed? = null
                aiRepository.streamChatReply(
                    promptText = promptText,
                    history = historyBeforeUser,
                    requestedMode = effectiveMode,
                    attachmentParts = rawParts,
                    memoryNote = _memoryNote.value,
                ).collect { evt ->
                    when (evt) {
                        is AiStreamEvent.Delta -> {
                            latestStreamedText = evt.accumulatedText
                            _messages.value = _messages.value.map { msg ->
                                if (msg.id == tempStreamId) {
                                    msg.copy(content = evt.accumulatedText, modelUsed = evt.modelUsed)
                                } else msg
                            }
                        }
                        is AiStreamEvent.Completed -> completedEvent = evt
                    }
                }

                val done = completedEvent
                val finalReply = (done?.reply ?: latestStreamedText).trim()
                val returnedSources: List<SourceLink> = done?.sources.orEmpty()
                val finalMode = done?.effectiveMode ?: effectiveMode
                val finalModel = done?.modelUsed ?: targetAssistant.modelUsed ?: "gemini-4-hydrogen"
                val persistedReply = if (returnedSources.isNotEmpty()) {
                    "$finalReply\n\nSources :\n${returnedSources.joinToString("\n") { "- ${it.title} : ${it.uri}" }}"
                } else {
                    finalReply
                }

                var nextMessageId = targetAssistant.id
                val convId = _activeConversationId.value
                if (!isGuestMode && convId != null && firestoreRepository != null && currentUserId != null) {
                    firestoreRepository.replaceAssistantMessage(
                        uid = currentUserId,
                        conversationId = convId,
                        oldMessageId = targetAssistant.id,
                        assistantContent = persistedReply,
                        mode = finalMode,
                        modelUsed = finalModel,
                        messageCount = _messages.value.size,
                    ).onSuccess { newId ->
                        nextMessageId = newId
                    }
                }

                val nextMessages = _messages.value.map { msg ->
                    if (msg.id == tempStreamId) {
                        msg.copy(
                            id = nextMessageId,
                            content = finalReply,
                            mode = finalMode,
                            modelUsed = finalModel,
                            sources = returnedSources,
                            isStreaming = false,
                        )
                    } else msg
                }
                _messages.value = nextMessages

                if (isGuestMode && convId != null) {
                    saveGuestExchange(
                        conversationId = convId,
                        isNewConversation = false,
                        titleSource = promptText,
                        mode = finalMode,
                        updatedMessages = nextMessages,
                    )
                }

                if (finalReply.isNotBlank()) {
                    onResponseComplete(finalReply)
                    if (autoSpeak.value) {
                        onAutoSpeak(nextMessageId, finalReply)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Regeneration timed out", e)
                _messages.value = _messages.value.map { msg ->
                    if (msg.id == tempStreamId) targetAssistant else msg
                }
                _errorMessage.value = "Délai dépassé lors de la régénération."
            } catch (e: CancellationException) {
                _messages.value = _messages.value.map { msg ->
                    if (msg.id == tempStreamId) {
                        targetAssistant.copy(
                            content = latestStreamedText.trim().ifEmpty { targetAssistant.content },
                            isStreaming = false,
                        )
                    } else msg
                }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Regeneration failed", e)
                _messages.value = _messages.value.map { msg ->
                    if (msg.id == tempStreamId) targetAssistant else msg
                }
                _errorMessage.value = e.localizedMessage ?: "Erreur lors de la régénération."
            } finally {
                _isBusy.value = false
                streamJob = null
            }
        }
    }
}
