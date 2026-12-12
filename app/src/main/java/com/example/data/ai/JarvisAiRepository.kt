package com.example.data.ai

import android.util.Log
import com.example.data.model.JarvisMode
import com.example.data.model.ProcessedPart
import com.example.data.model.SourceLink
import com.example.data.model.UiChatMessage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "JarvisAiRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private const val MODEL_HYDROGEN = "gemini-4-hydrogen"
private const val MODEL_FLASH_LITE = "gemini-3.5-flash-lite"

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val SYSTEM_PROMPT_FAST = """
Tu es JARVIS, un assistant personnel intelligent, méthodique et fiable, créé par Bénédiction Charigufi.
Tu réponds principalement en français, sauf si l'utilisateur demande une autre langue.
Tu es actuellement en MODE RAPIDE : fournis des réponses claires, concises et directes.
Tu distingues les faits certains des hypothèses. Tu n'affirmes jamais avoir effectué une action externe
ou accédé au web si ce n'est pas le cas. Si l'utilisateur demande une recherche web/réseaux sociaux
ou l'analyse de documents complexes (PDF, Word, ZIP), suggère-lui d'activer le Mode Avancé.
""".trimIndent()

private val SYSTEM_PROMPT_ADVANCED = """
Tu es JARVIS, un assistant personnel intelligent, méthodique et fiable, créé par Bénédiction Charigufi.
Tu réponds principalement en français, sauf si l'utilisateur demande une autre langue.
Tu es actuellement en MODE AVANCÉ :
- Tu disposes de la recherche Google en temps réel pour rechercher des informations sur internet et les contenus publics des réseaux sociaux (X/Twitter, LinkedIn, Instagram, TikTok, YouTube, Reddit, Facebook, etc.).
- Tu analyses en profondeur les pièces jointes fournies par l'utilisateur (documents PDF, fichiers Word, archives ZIP décompressées, fichiers texte, code et images).
- Tu distingues toujours les faits vérifiés des hypothèses et tu cites tes sources quand tu t'appuies sur une recherche web.
- Tu n'affirmes jamais avoir exécuté une action non effectuée ni accédé à des comptes privés protégés par mot de passe.
""".trimIndent()

sealed interface AiStreamEvent {
    data class Delta(val accumulatedText: String, val modelUsed: String) : AiStreamEvent
    data class Completed(
        val reply: String,
        val modelUsed: String,
        val effectiveMode: JarvisMode,
        val sources: List<SourceLink>,
    ) : AiStreamEvent
}

class JarvisAiRepository {

    private data class AttemptSpec(
        val modelName: String,
        val thinkingLevel: ThinkingLevel,
        val enableSearch: Boolean,
        val timeoutMs: Long,
    )

    private fun buildSystemInstruction(
        mode: JarvisMode,
        enableSearch: Boolean,
        memoryNote: String,
    ): Content {
        val base = when (mode) {
            JarvisMode.FAST -> SYSTEM_PROMPT_FAST
            JarvisMode.ADVANCED -> if (enableSearch) {
                SYSTEM_PROMPT_ADVANCED
            } else {
                "$SYSTEM_PROMPT_ADVANCED\n\nNote système : La recherche Google en direct est temporairement indisponible pour cette requête. Analyse complètement les pièces jointes et le contexte fourni sans inventer d'informations web récentes."
            }
        }
        val cleanMemory = memoryNote.trim().take(2000)
        val full = if (cleanMemory.isNotEmpty()) {
            "$base\n\nMémoire personnelle de l'utilisateur (préférences et consignes permanentes à respecter) :\n$cleanMemory"
        } else {
            base
        }
        return content { text(full) }
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        mode: JarvisMode,
        enableSearch: Boolean,
        memoryNote: String,
    ): GenerativeModel {
        val config = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
        val tools = if (enableSearch) listOf(Tool.googleSearch()) else null
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = config,
            tools = tools,
            systemInstruction = buildSystemInstruction(mode, enableSearch, memoryNote),
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    fun streamChatReply(
        promptText: String,
        history: List<UiChatMessage>,
        requestedMode: JarvisMode,
        attachmentParts: List<ProcessedPart>,
        memoryNote: String,
    ): Flow<AiStreamEvent> = flow {
        val hasAttachments = attachmentParts.isNotEmpty()
        val effectiveMode = if (hasAttachments) JarvisMode.ADVANCED else requestedMode

        val historyContents = history
            .filter { it.content.isNotBlank() && !it.isStreaming }
            .takeLast(12)
            .map { msg ->
                val role = if (msg.role == "assistant") "model" else "user"
                content(role = role) { text(msg.content.take(12_000)) }
            }

        val cleanPrompt = promptText.trim()
        val userContent = content(role = "user") {
            for (part in attachmentParts) {
                when (part) {
                    is ProcessedPart.TextPart -> text(part.text)
                    is ProcessedPart.InlineBytesPart -> inlineData(part.bytes, part.mimeType)
                }
            }
            if (cleanPrompt.isNotEmpty()) {
                text(cleanPrompt)
            } else if (hasAttachments) {
                text("Analyse les fichiers joints et résume leur contenu de manière claire.")
            }
        }

        val shouldUseSearch = effectiveMode == JarvisMode.ADVANCED && !hasAttachments
        val attempts = when (effectiveMode) {
            JarvisMode.ADVANCED -> buildList {
                if (shouldUseSearch) {
                    add(AttemptSpec(MODEL_HYDROGEN, ThinkingLevel.LOW, true, PRIMARY_TIMEOUT_MS))
                }
                add(AttemptSpec(MODEL_HYDROGEN, ThinkingLevel.LOW, false, PRIMARY_TIMEOUT_MS))
                add(AttemptSpec(MODEL_FLASH_LITE, ThinkingLevel.MINIMAL, false, FALLBACK_TIMEOUT_MS))
            }
            JarvisMode.FAST -> listOf(
                AttemptSpec(MODEL_FLASH_LITE, ThinkingLevel.MINIMAL, false, PRIMARY_TIMEOUT_MS),
                AttemptSpec(MODEL_HYDROGEN, ThinkingLevel.LOW, false, FALLBACK_TIMEOUT_MS),
            )
        }

        var lastError: Exception? = null
        for ((index, attempt) in attempts.withIndex()) {
            currentCoroutineContext().ensureActive()
            val accumulated = StringBuilder()
            val sources = mutableListOf<SourceLink>()
            val seenUris = mutableSetOf<String>()

            try {
                val model = createModel(
                    modelName = attempt.modelName,
                    level = attempt.thinkingLevel,
                    mode = effectiveMode,
                    enableSearch = attempt.enableSearch,
                    memoryNote = memoryNote,
                )
                withTimeout(attempt.timeoutMs) {
                    val chat = model.startChat(history = historyContents)
                    chat.sendMessageStream(userContent).collect { chunk ->
                        chunk.candidates.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { gChunk ->
                            val web = gChunk.web
                            val uri = web?.uri
                            if (!uri.isNullOrBlank() &&
                                (uri.startsWith("http://") || uri.startsWith("https://")) &&
                                seenUris.add(uri) &&
                                sources.size < 8
                            ) {
                                sources.add(
                                    SourceLink(
                                        title = web.title?.takeIf { it.isNotBlank() } ?: uri,
                                        uri = uri,
                                    )
                                )
                            }
                        }

                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            emit(
                                AiStreamEvent.Delta(
                                    accumulatedText = accumulated.toString(),
                                    modelUsed = attempt.modelName,
                                )
                            )
                        }
                    }
                }

                val finalText = accumulated.toString().trim()
                if (finalText.isNotEmpty()) {
                    emit(
                        AiStreamEvent.Completed(
                            reply = finalText,
                            modelUsed = attempt.modelName,
                            effectiveMode = effectiveMode,
                            sources = sources,
                        )
                    )
                    return@flow
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Model ${attempt.modelName} timed out (search=${attempt.enableSearch})", e)
                if (accumulated.isNotEmpty() || index == attempts.lastIndex) {
                    throw e
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Model ${attempt.modelName} failed (search=${attempt.enableSearch}): ${e.message}", e)
                val canFallback = accumulated.isEmpty() &&
                    index < attempts.lastIndex &&
                    (isTransientAiFailure(e) || attempt.enableSearch)
                if (!canFallback) {
                    throw e
                }
            }
        }

        throw lastError ?: IllegalStateException("Le modèle n'a produit aucune réponse.")
    }
}
