package com.example.data.repository

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.AiModelOption
import com.example.data.model.ChatMessage
import com.example.data.model.PendingAttachment
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "AiRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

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

class AiRepository {

    private val titleModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelOption.FLASH_LITE.modelId,
            generationConfig = generationConfig {
                maxOutputTokens = 64
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content {
                text("Generate a concise 3 to 5 word title summarizing the user's message. Output ONLY the plain title with no quotes, no markdown, and no trailing punctuation.")
            }
        )
    }

    private val imageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AiModelOption.NANO_BANANA.modelId,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private fun buildTextModel(
        modelOption: AiModelOption,
        systemPrompt: String
    ): GenerativeModel {
        val effectiveOption = if (modelOption.isImageModel) AiModelOption.HYDROGEN else modelOption
        val level = effectiveOption.thinkingLevel ?: ThinkingLevel.LOW
        return Firebase.ai.generativeModel(
            modelName = effectiveOption.modelId,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(systemPrompt)
            }
        )
    }

    private fun buildFallbackModel(systemPrompt: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = AiModelOption.FLASH_LITE.modelId,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content {
                text(systemPrompt)
            }
        )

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

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamChatReply(
        modelOption: AiModelOption,
        systemPrompt: String,
        historyMessages: List<ChatMessage>,
        userPromptText: String,
        attachments: List<PendingAttachment>,
        onFirstToken: () -> Unit,
        onTokenAccumulated: (String) -> Unit
    ): String {
        val primary = buildTextModel(modelOption, systemPrompt)
        val fallback = buildFallbackModel(systemPrompt)

        val history: List<Content> = historyMessages
            .filter { it.content.isNotBlank() && (it.role == "user" || it.role == "assistant") }
            .map { msg ->
                val geminiRole = if (msg.role == "assistant") "model" else "user"
                content(role = geminiRole) {
                    if (msg.attachmentNames.isNotEmpty()) {
                        text("[Attached files: ${msg.attachmentNames.joinToString(", ")}]\n${msg.content}")
                    } else {
                        text(msg.content)
                    }
                }
            }

        val userTurnContent: Content = content(role = "user") {
            val promptBuilder = StringBuilder()
            if (userPromptText.isNotBlank()) {
                promptBuilder.append(userPromptText)
            }
            attachments.forEach { attachment ->
                if (attachment.isImage && attachment.bitmap != null) {
                    image(attachment.bitmap)
                } else if (attachment.rawBytes != null && attachment.mimeType == "application/pdf") {
                    inlineData(attachment.rawBytes, "application/pdf")
                } else if (!attachment.textContent.isNullOrBlank()) {
                    promptBuilder.append("\n\n--- Attached File: ${attachment.name} ---\n")
                    promptBuilder.append(attachment.textContent)
                    promptBuilder.append("\n--- End of ${attachment.name} ---")
                }
            }
            val finalPrompt = promptBuilder.toString().ifBlank {
                "Please analyze the attached file(s) in detail."
            }
            text(finalPrompt)
        }

        return runWithFallback(primary = primary, fallback = fallback) { model ->
            val chat = model.startChat(history = history)
            val accumulated = StringBuilder()
            var emittedFirst = false
            chat.sendMessageStream(userTurnContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    if (!emittedFirst) {
                        emittedFirst = true
                        onFirstToken()
                    }
                    accumulated.append(delta)
                    onTokenAccumulated(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    suspend fun generateChatTitle(firstPrompt: String): String {
        return try {
            withTimeout(15_000L) {
                val response = titleModel.generateContent(
                    "Summarize this user message into a 3 to 5 word chat title:\n${firstPrompt.take(400)}"
                )
                response.text
                    ?.trim()
                    ?.removePrefix("\"")
                    ?.removeSuffix("\"")
                    ?.take(80)
                    ?.ifBlank { fallbackTitle(firstPrompt) }
                    ?: fallbackTitle(firstPrompt)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Title generation failed, using concise fallback", e)
            fallbackTitle(firstPrompt)
        }
    }

    suspend fun generateImage(
        prompt: String,
        referenceBitmap: Bitmap? = null
    ): Bitmap? {
        return withTimeout(IMAGE_TIMEOUT_MS) {
            val response = if (referenceBitmap != null) {
                imageModel.generateContent(
                    content {
                        image(referenceBitmap)
                        text(prompt)
                    }
                )
            } else {
                imageModel.generateContent(prompt)
            }
            response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
                ?.image
        }
    }

    private fun fallbackTitle(prompt: String): String {
        val words = prompt.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return if (words.isEmpty()) "New Chat" else words.take(5).joinToString(" ").take(60)
    }
}
