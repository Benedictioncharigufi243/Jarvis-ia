package com.example.data.model

import android.graphics.Bitmap
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class JarvisMode(val wireValue: String, val label: String) {
    FAST("fast", "MODE RAPIDE"),
    ADVANCED("advanced", "MODE AVANCÉ");

    companion object {
        fun fromWire(value: String?): JarvisMode =
            entries.firstOrNull { it.wireValue == value } ?: FAST
    }
}

enum class WorkspaceView {
    CHAT,
    MEMORY,
}

data class SourceLink(
    val title: String,
    val uri: String,
)

data class AttachmentPreviewItem(
    val name: String,
    val sizeBytes: Long = 0L,
    val mimeType: String = "",
    val previewBitmap: Bitmap? = null,
)

sealed interface ProcessedPart {
    data class TextPart(val text: String) : ProcessedPart
    data class InlineBytesPart(val bytes: ByteArray, val mimeType: String) : ProcessedPart
}

data class AttachmentDraft(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val previewBitmap: Bitmap? = null,
    val parts: List<ProcessedPart> = emptyList(),
)

data class UiChatMessage(
    val id: String,
    val role: String,
    val content: String,
    val mode: JarvisMode? = null,
    val modelUsed: String? = null,
    val sources: List<SourceLink> = emptyList(),
    val attachmentItems: List<AttachmentPreviewItem> = emptyList(),
    val rawPrompt: String? = null,
    val rawParts: List<ProcessedPart> = emptyList(),
    val isStreaming: Boolean = false,
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String? = null,
    val memoryNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ConversationSummary(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val title: String = "Conversation",
    val lastMode: String? = null,
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessageDoc(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val content: String = "",
    val mode: String? = null,
    val modelUsed: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

object BlueprintLimits {
    val ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")
    const val ID_MAX_LENGTH = 128
    const val EMAIL_MIN_LENGTH = 3
    const val EMAIL_MAX_LENGTH = 320
    const val DISPLAY_NAME_MAX_LENGTH = 120
    const val MEMORY_NOTE_MAX_LENGTH = 2000
    const val TITLE_MAX_LENGTH = 120
    const val CONTENT_MAX_LENGTH = 32000
    const val MODEL_MAX_LENGTH = 100
}
