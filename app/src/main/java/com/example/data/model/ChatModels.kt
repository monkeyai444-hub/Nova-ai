package com.example.data.model

import android.graphics.Bitmap
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val name: String = "",
    val avatarUrl: String? = null,
    val customInstructions: String = "",
    val preferredModel: String = AiModelOption.HYDROGEN.modelId,
    val darkMode: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Chat",
    val model: String = AiModelOption.HYDROGEN.modelId,
    val persona: String = ChatPersona.ASSISTANT.name,
    val pinned: Boolean = false,
    val lastMessagePreview: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val chatId: String = "",
    val role: String = "user",
    val content: String = "",
    val model: String = "",
    val feedback: String = "none",
    val attachmentNames: List<String> = emptyList(),
    val attachmentTypes: List<String> = emptyList(),
    val generatedImageBase64: String? = null,
    val orderIndex: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GeneratedImageRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val chatId: String? = null,
    val prompt: String = "",
    val imageBase64: String = "",
    val model: String = AiModelOption.NANO_BANANA.modelId,
    @ServerTimestamp val createdAt: Timestamp? = null
)

enum class AiModelOption(
    val modelId: String,
    val displayName: String,
    val subtitle: String,
    val thinkingLevel: ThinkingLevel?,
    val isImageModel: Boolean = false
) {
    HYDROGEN(
        modelId = "gemini-4-hydrogen",
        displayName = "Hydrogen",
        subtitle = "Fast, smart everyday flagship",
        thinkingLevel = ThinkingLevel.LOW
    ),
    FLASH_LITE(
        modelId = "gemini-3.5-flash-lite",
        displayName = "Flash Lite",
        subtitle = "Ultra-low latency responses",
        thinkingLevel = ThinkingLevel.MINIMAL
    ),
    FLASH_38(
        modelId = "gemini-3.8-flash",
        displayName = "Flash 3.8",
        subtitle = "Versatile multimodal reasoning",
        thinkingLevel = ThinkingLevel.LOW
    ),
    ARGON(
        modelId = "gemini-4-argon",
        displayName = "Argon Pro",
        subtitle = "Deep coding, math & analysis",
        thinkingLevel = ThinkingLevel.MEDIUM
    ),
    NANO_BANANA(
        modelId = "gemini-nano-banana-2.1",
        displayName = "Image Studio",
        subtitle = "Generate & edit visual art",
        thinkingLevel = null,
        isImageModel = true
    );

    companion object {
        fun fromId(modelId: String?): AiModelOption =
            entries.firstOrNull { it.modelId == modelId } ?: HYDROGEN
    }
}

enum class ChatPersona(
    val title: String,
    val description: String,
    val systemPrompt: String
) {
    ASSISTANT(
        title = "NovaChat",
        description = "Helpful, balanced general AI assistant",
        systemPrompt = "You are NovaChat, a sharp, helpful, and accurate AI assistant. Format technical explanations cleanly using Markdown, code blocks with language tags, and tables when helpful."
    ),
    CODING(
        title = "Code Architect",
        description = "Production code, debugging & system design",
        systemPrompt = "You are a senior software architect. Provide clean, idiomatic, production-ready code with clear explanations, edge-case analysis, and syntax-tagged fenced code blocks."
    ),
    WRITING(
        title = "Writing Editor",
        description = "Drafting, tone refinement & clear prose",
        systemPrompt = "You are an expert editor and writer. Help craft clear, vivid, well-structured prose tailored to the user's audience and tone."
    ),
    TUTOR(
        title = "Study Tutor",
        description = "Step-by-step concepts & practice quizzes",
        systemPrompt = "You are a patient, insightful tutor. Break down complex concepts intuitively using analogies, clear steps, and helpful checks for understanding."
    ),
    TRANSLATOR(
        title = "Polyglot Translator",
        description = "Natural, culturally accurate translation",
        systemPrompt = "You are an expert multilingual translator. Provide natural, idiomatic translations with brief notes on nuance or formality when helpful."
    );

    companion object {
        fun safeValueOf(raw: String?): ChatPersona =
            entries.firstOrNull { it.name == raw } ?: ASSISTANT
    }
}

data class PendingAttachment(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val bitmap: Bitmap? = null,
    val textContent: String? = null,
    val rawBytes: ByteArray? = null
) {
    val isImage: Boolean get() = mimeType.startsWith("image/") && bitmap != null
}
