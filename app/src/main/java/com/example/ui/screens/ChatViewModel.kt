package com.example.ui.screens

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.MediaUtils
import com.example.core.ThemePreferences
import com.example.data.model.AiModelOption
import com.example.data.model.ChatMessage
import com.example.data.model.ChatPersona
import com.example.data.model.ChatThread
import com.example.data.model.GeneratedImageRecord
import com.example.data.model.PendingAttachment
import com.example.data.model.UserProfile
import com.example.data.repository.AiRepository
import com.example.data.repository.ChatRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.UUID

private const val TAG = "ChatViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

enum class DateBucket(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    PREVIOUS_7_DAYS("Previous 7 Days"),
    OLDER("Older")
}

data class GroupedChats(
    val bucket: DateBucket,
    val chats: List<ChatThread>
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val aiRepository: AiRepository,
    private val themePreferences: ThemePreferences,
    private val currentUserId: String,
    currentUser: FirebaseUser?
) : ViewModel() {

    private val _activeChatId = MutableStateFlow<String?>(null)
    val activeChatId: StateFlow<String?> = _activeChatId.asStateFlow()

    private val _isTemporaryChat = MutableStateFlow(false)
    val isTemporaryChat: StateFlow<Boolean> = _isTemporaryChat.asStateFlow()

    private val _temporaryMessages = MutableStateFlow<List<ChatMessage>>(emptyList())

    private val _selectedModel = MutableStateFlow(AiModelOption.HYDROGEN)
    val selectedModel: StateFlow<AiModelOption> = _selectedModel.asStateFlow()

    private val _selectedPersona = MutableStateFlow(ChatPersona.ASSISTANT)
    val selectedPersona: StateFlow<ChatPersona> = _selectedPersona.asStateFlow()

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _pendingAttachments = MutableStateFlow<List<PendingAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<PendingAttachment>> = _pendingAttachments.asStateFlow()

    private val _editingMessage = MutableStateFlow<ChatMessage?>(null)
    val editingMessage: StateFlow<ChatMessage?> = _editingMessage.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    private val _isWaitingFirstToken = MutableStateFlow(false)
    val isWaitingFirstToken: StateFlow<Boolean> = _isWaitingFirstToken.asStateFlow()

    private val _streamingContent = MutableStateFlow("")
    val streamingContent: StateFlow<String> = _streamingContent.asStateFlow()

    private val _isGeneratingImage = MutableStateFlow(false)
    val isGeneratingImage: StateFlow<Boolean> = _isGeneratingImage.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private var activeGenerationJob: Job? = null

    val userProfile: StateFlow<UserProfile?> = chatRepository.observeUserProfile(currentUserId)
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            Log.w(TAG, "Failed observing user profile", fsError ?: error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val chatsState: StateFlow<DataUiState<List<ChatThread>>> = chatRepository.observeChats(currentUserId)
        .map<List<ChatThread>, DataUiState<List<ChatThread>>> { DataUiState.Success(it) }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error observing chats", root)
            emit(DataUiState.Error(root.message ?: "Failed to load chat history"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val filteredGroupedChats: StateFlow<List<GroupedChats>> = combine(
        chatsState,
        _searchQuery
    ) { state, query ->
        val chats = (state as? DataUiState.Success)?.data.orEmpty()
        val filtered = if (query.isBlank()) {
            chats
        } else {
            val q = query.trim().lowercase()
            chats.filter {
                it.title.lowercase().contains(q) ||
                    it.lastMessagePreview.lowercase().contains(q)
            }
        }
        groupChatsByDate(filtered)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val activeMessagesState: StateFlow<DataUiState<List<ChatMessage>>> = combine(
        _activeChatId,
        _isTemporaryChat,
        _temporaryMessages
    ) { chatId, isTemp, tempMessages ->
        Triple(chatId, isTemp, tempMessages)
    }.flatMapLatest { (chatId, isTemp, tempMessages) ->
        if (isTemp) {
            flowOf(DataUiState.Success(tempMessages))
        } else if (chatId.isNullOrBlank()) {
            flowOf(DataUiState.Success(emptyList()))
        } else {
            chatRepository.observeMessages(currentUserId, chatId)
                .map<List<ChatMessage>, DataUiState<List<ChatMessage>>> { DataUiState.Success(it) }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    val root = fsError ?: error
                    Log.w(TAG, "Error observing messages", root)
                    emit(DataUiState.Error(root.message ?: "Failed to load messages"))
                }
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        DataUiState.Success(emptyList())
    )

    val generatedImagesState: StateFlow<DataUiState<List<GeneratedImageRecord>>> =
        chatRepository.observeGeneratedImages(currentUserId)
            .map<List<GeneratedImageRecord>, DataUiState<List<GeneratedImageRecord>>> { DataUiState.Success(it) }
            .catch { error ->
                val fsError = unwrapFirestoreError(error)
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing generated images", root)
                emit(DataUiState.Error(root.message ?: "Failed to load image gallery"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    init {
        if (currentUser != null) {
            viewModelScope.launch {
                val res = chatRepository.ensureUserProfile(currentUser)
                if (res.isFailure) {
                    _toastEvents.tryEmit("Profile sync warning: ${res.exceptionOrNull()?.localizedMessage ?: "Unknown error"}")
                }
            }
        }
    }

    fun updateInputText(value: String) {
        _inputText.value = value
    }

    fun updateSearchQuery(value: String) {
        _searchQuery.value = value
    }

    fun addAttachment(attachment: PendingAttachment) {
        val current = _pendingAttachments.value
        if (current.size >= 5) {
            _toastEvents.tryEmit("Maximum 5 attachments per message.")
            return
        }
        _pendingAttachments.value = current + attachment
    }

    fun removeAttachment(attachmentId: String) {
        _pendingAttachments.value = _pendingAttachments.value.filterNot { it.id == attachmentId }
    }

    fun selectModel(option: AiModelOption) {
        _selectedModel.value = option
        val chatId = _activeChatId.value
        if (!chatId.isNullOrBlank() && !_isTemporaryChat.value && !option.isImageModel) {
            viewModelScope.launch {
                chatRepository.updateChatModel(currentUserId, chatId, option.modelId)
            }
        }
    }

    fun selectPersona(persona: ChatPersona) {
        _selectedPersona.value = persona
    }

    fun startNewChat(persona: ChatPersona = ChatPersona.ASSISTANT, temporary: Boolean = false) {
        stopStreaming()
        _activeChatId.value = null
        _isTemporaryChat.value = temporary
        _temporaryMessages.value = emptyList()
        _editingMessage.value = null
        _pendingAttachments.value = emptyList()
        _selectedPersona.value = persona
        if (_selectedModel.value.isImageModel) {
            _selectedModel.value = AiModelOption.HYDROGEN
        }
    }

    fun toggleTemporaryChat() {
        val next = !_isTemporaryChat.value
        startNewChat(persona = _selectedPersona.value, temporary = next)
        _toastEvents.tryEmit(
            if (next) "Temporary chat enabled — history won't be saved"
            else "Standard cloud-synced chat active"
        )
    }

    fun openChat(chat: ChatThread) {
        stopStreaming()
        _isTemporaryChat.value = false
        _temporaryMessages.value = emptyList()
        _editingMessage.value = null
        _pendingAttachments.value = emptyList()
        _activeChatId.value = chat.id
        _selectedModel.value = AiModelOption.fromId(chat.model)
        _selectedPersona.value = ChatPersona.safeValueOf(chat.persona)
    }

    fun startEditMessage(message: ChatMessage) {
        if (_isStreaming.value) return
        _editingMessage.value = message
        _inputText.value = message.content
    }

    fun cancelEdit() {
        _editingMessage.value = null
        _inputText.value = ""
    }

    fun setMessageFeedback(message: ChatMessage, feedback: String) {
        if (_isTemporaryChat.value) {
            _temporaryMessages.value = _temporaryMessages.value.map {
                if (it.id == message.id) it.copy(feedback = feedback) else it
            }
            return
        }
        val chatId = _activeChatId.value ?: return
        val nextFeedback = if (message.feedback == feedback) "none" else feedback
        viewModelScope.launch {
            val res = chatRepository.updateMessageFeedback(currentUserId, chatId, message.id, nextFeedback)
            if (res.isFailure) {
                _toastEvents.tryEmit("Failed to save feedback.")
            }
        }
    }

    fun renameChat(chatId: String, newTitle: String) {
        viewModelScope.launch {
            val res = chatRepository.renameChat(currentUserId, chatId, newTitle)
            if (res.isFailure) {
                _toastEvents.tryEmit("Failed to rename chat.")
            }
        }
    }

    fun togglePinChat(chat: ChatThread) {
        viewModelScope.launch {
            val res = chatRepository.toggleChatPinned(currentUserId, chat.id, !chat.pinned)
            if (res.isFailure) {
                _toastEvents.tryEmit("Failed to update pin status.")
            }
        }
    }

    fun deleteChat(chatId: String) {
        if (_activeChatId.value == chatId) {
            startNewChat()
        }
        viewModelScope.launch {
            val res = chatRepository.deleteChat(currentUserId, chatId)
            if (res.isFailure) {
                _toastEvents.tryEmit("Failed to delete chat.")
            }
        }
    }

    fun saveCustomInstructions(instructions: String, preferredModel: AiModelOption) {
        viewModelScope.launch {
            val res = chatRepository.updateUserPreferences(
                userId = currentUserId,
                customInstructions = instructions,
                preferredModel = preferredModel.modelId
            )
            if (res.isSuccess) {
                _selectedModel.value = preferredModel
                _toastEvents.tryEmit("Preferences saved")
            } else {
                _toastEvents.tryEmit("Failed to save preferences.")
            }
        }
    }

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch {
            themePreferences.setDarkMode(enabled)
            chatRepository.updateUserPreferences(userId = currentUserId, darkMode = enabled)
        }
    }

    fun deleteGeneratedImage(imageId: String) {
        viewModelScope.launch {
            val res = chatRepository.deleteGeneratedImage(currentUserId, imageId)
            if (res.isFailure) {
                _toastEvents.tryEmit("Failed to delete image.")
            }
        }
    }

    fun generateStandaloneImage(prompt: String, onDone: (Boolean) -> Unit = {}) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty() || _isGeneratingImage.value) return
        viewModelScope.launch {
            _isGeneratingImage.value = true
            try {
                val bitmap = aiRepository.generateImage(cleanPrompt)
                if (bitmap != null) {
                    val base64 = MediaUtils.compressBitmapToBase64(bitmap)
                    val saveRes = chatRepository.saveGeneratedImage(
                        userId = currentUserId,
                        chatId = _activeChatId.value,
                        prompt = cleanPrompt,
                        imageBase64 = base64,
                        model = AiModelOption.NANO_BANANA.modelId
                    )
                    if (saveRes.isFailure) {
                        _toastEvents.tryEmit("Image created, but cloud save failed.")
                    } else {
                        _toastEvents.tryEmit("Image saved to studio gallery")
                    }
                    onDone(true)
                } else {
                    _toastEvents.tryEmit("Model did not return an image. Try refining your prompt.")
                    onDone(false)
                }
            } catch (e: TimeoutCancellationException) {
                _toastEvents.tryEmit("Image generation timed out. Please try again.")
                onDone(false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Standalone image generation failed", e)
                _toastEvents.tryEmit(formatAiErrorMessage(e))
                onDone(false)
            } finally {
                _isGeneratingImage.value = false
            }
        }
    }

    fun stopStreaming() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _isStreaming.value = false
        _isWaitingFirstToken.value = false
    }

    fun sendMessage(overridePrompt: String? = null) {
        if (_isStreaming.value) return
        val prompt = (overridePrompt ?: _inputText.value).trim()
        val attachments = _pendingAttachments.value.toList()
        if (prompt.isEmpty() && attachments.isEmpty()) return

        val editing = _editingMessage.value
        if (overridePrompt == null) {
            _inputText.value = ""
        }
        _pendingAttachments.value = emptyList()
        _editingMessage.value = null

        val currentMessages = (activeMessagesState.value as? DataUiState.Success)?.data.orEmpty()
        val currentModel = _selectedModel.value

        activeGenerationJob = viewModelScope.launch {
            val isTemp = _isTemporaryChat.value
            var targetChatId = _activeChatId.value
            var isBrandNewChat = false

            try {
                // If editing an earlier user prompt, truncate everything from that orderIndex onward
                val baseHistory: List<ChatMessage> = if (editing != null) {
                    if (isTemp) {
                        val trimmed = currentMessages.filter { it.orderIndex < editing.orderIndex }
                        _temporaryMessages.value = trimmed
                        trimmed
                    } else if (!targetChatId.isNullOrBlank()) {
                        val delRes = chatRepository.deleteMessagesFromIndex(
                            currentUserId,
                            targetChatId,
                            editing.orderIndex
                        )
                        if (delRes.isFailure) {
                            _toastEvents.tryEmit("Could not update conversation thread.")
                            return@launch
                        }
                        currentMessages.filter { it.orderIndex < editing.orderIndex }
                    } else {
                        currentMessages
                    }
                } else {
                    currentMessages
                }

                // Create chat document if this is a fresh persistent chat
                if (!isTemp && targetChatId.isNullOrBlank()) {
                    isBrandNewChat = true
                    targetChatId = chatRepository.newChatId(currentUserId)
                    val initialTitle = prompt.split(Regex("\\s+")).take(5).joinToString(" ")
                        .ifBlank { "New Chat" }.take(120)
                    val createRes = chatRepository.createChat(
                        userId = currentUserId,
                        chatId = targetChatId,
                        title = initialTitle,
                        model = currentModel.modelId,
                        persona = _selectedPersona.value.name,
                        lastMessagePreview = prompt.ifBlank { attachments.firstOrNull()?.name ?: "Attachment" }
                    )
                    if (createRes.isFailure) {
                        _toastEvents.tryEmit("Failed to create chat in cloud database.")
                        return@launch
                    }
                    _activeChatId.value = targetChatId
                }

                val nextOrderIndex = (baseHistory.maxOfOrNull { it.orderIndex } ?: -1L) + 1L
                val userMsgId = if (isTemp) {
                    UUID.randomUUID().toString()
                } else {
                    chatRepository.newMessageId(currentUserId, targetChatId!!)
                }

                val attachmentNames = attachments.map { it.name }
                val attachmentTypes = attachments.map { it.mimeType }
                val userMessage = ChatMessage(
                    id = userMsgId,
                    userId = currentUserId,
                    chatId = targetChatId ?: "temp",
                    role = "user",
                    content = prompt,
                    model = currentModel.modelId,
                    attachmentNames = attachmentNames,
                    attachmentTypes = attachmentTypes,
                    orderIndex = nextOrderIndex,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )

                if (isTemp) {
                    _temporaryMessages.value = baseHistory + userMessage
                } else {
                    val saveUserMsg = chatRepository.createMessage(
                        userId = currentUserId,
                        chatId = targetChatId!!,
                        messageId = userMsgId,
                        role = "user",
                        content = prompt,
                        model = currentModel.modelId,
                        orderIndex = nextOrderIndex,
                        attachmentNames = attachmentNames,
                        attachmentTypes = attachmentTypes
                    )
                    if (saveUserMsg.isFailure) {
                        _toastEvents.tryEmit("Failed to save message.")
                        return@launch
                    }
                    chatRepository.updateChatPreview(
                        currentUserId,
                        targetChatId,
                        prompt.ifBlank { attachmentNames.firstOrNull() ?: "Attachment" }
                    )
                }

                // Auto-generate 3-5 word title asynchronously for brand new persistent chat
                if (isBrandNewChat && !targetChatId.isNullOrBlank() && prompt.isNotBlank()) {
                    val chatIdForTitle = targetChatId
                    launch {
                        val aiTitle = aiRepository.generateChatTitle(prompt)
                        chatRepository.renameChat(currentUserId, chatIdForTitle, aiTitle)
                    }
                }

                // Run AI generation (image mode vs streaming text mode)
                if (currentModel.isImageModel) {
                    runImageGenerationTurn(
                        chatId = targetChatId,
                        isTemp = isTemp,
                        prompt = prompt.ifBlank { "Create a detailed artistic illustration" },
                        referenceBitmap = attachments.firstOrNull { it.isImage }?.bitmap,
                        assistantOrderIndex = nextOrderIndex + 1L
                    )
                } else {
                    runTextStreamingTurn(
                        chatId = targetChatId,
                        isTemp = isTemp,
                        modelOption = currentModel,
                        history = baseHistory,
                        userPrompt = prompt,
                        attachments = attachments,
                        assistantOrderIndex = nextOrderIndex + 1L
                    )
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun regenerateLastResponse() {
        if (_isStreaming.value) return
        val messages = (activeMessagesState.value as? DataUiState.Success)?.data.orEmpty()
        if (messages.isEmpty()) return

        val lastUserIdx = messages.indexOfLast { it.role == "user" }
        if (lastUserIdx == -1) return

        val lastUserMsg = messages[lastUserIdx]
        val historyBeforeUser = messages.subList(0, lastUserIdx)
        val afterUserStartOrder = lastUserMsg.orderIndex + 1L

        val isTemp = _isTemporaryChat.value
        val chatId = _activeChatId.value
        val model = _selectedModel.value

        activeGenerationJob = viewModelScope.launch {
            if (isTemp) {
                _temporaryMessages.value = messages.subList(0, lastUserIdx + 1)
            } else if (!chatId.isNullOrBlank()) {
                val delRes = chatRepository.deleteMessagesFromIndex(currentUserId, chatId, afterUserStartOrder)
                if (delRes.isFailure) {
                    _toastEvents.tryEmit("Failed to reset previous reply.")
                    return@launch
                }
            }

            if (model.isImageModel) {
                runImageGenerationTurn(
                    chatId = chatId,
                    isTemp = isTemp,
                    prompt = lastUserMsg.content,
                    referenceBitmap = null,
                    assistantOrderIndex = afterUserStartOrder
                )
            } else {
                runTextStreamingTurn(
                    chatId = chatId,
                    isTemp = isTemp,
                    modelOption = model,
                    history = historyBeforeUser,
                    userPrompt = lastUserMsg.content,
                    attachments = emptyList(),
                    assistantOrderIndex = afterUserStartOrder
                )
            }
        }
    }

    private suspend fun runImageGenerationTurn(
        chatId: String?,
        isTemp: Boolean,
        prompt: String,
        referenceBitmap: Bitmap?,
        assistantOrderIndex: Long
    ) {
        _isStreaming.value = true
        _isWaitingFirstToken.value = true
        _streamingContent.value = "Generating artwork..."

        try {
            val bitmap = aiRepository.generateImage(prompt, referenceBitmap)
            if (bitmap != null) {
                val base64 = MediaUtils.compressBitmapToBase64(bitmap)
                val caption = "Generated with **Image Studio** for: *\"${prompt.take(180)}\"*"
                persistAssistantReply(
                    chatId = chatId,
                    isTemp = isTemp,
                    modelId = AiModelOption.NANO_BANANA.modelId,
                    content = caption,
                    generatedImageBase64 = base64,
                    orderIndex = assistantOrderIndex
                )
                if (!isTemp) {
                    chatRepository.saveGeneratedImage(
                        userId = currentUserId,
                        chatId = chatId,
                        prompt = prompt,
                        imageBase64 = base64,
                        model = AiModelOption.NANO_BANANA.modelId
                    )
                }
            } else {
                _toastEvents.tryEmit("Model did not return an image. Try a different prompt.")
            }
        } catch (e: TimeoutCancellationException) {
            _toastEvents.tryEmit("Image generation timed out after 60s.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image generation turn failed", e)
            _toastEvents.tryEmit(formatAiErrorMessage(e))
        } finally {
            _isStreaming.value = false
            _isWaitingFirstToken.value = false
            _streamingContent.value = ""
        }
    }

    private suspend fun runTextStreamingTurn(
        chatId: String?,
        isTemp: Boolean,
        modelOption: AiModelOption,
        history: List<ChatMessage>,
        userPrompt: String,
        attachments: List<PendingAttachment>,
        assistantOrderIndex: Long
    ) {
        _isStreaming.value = true
        _isWaitingFirstToken.value = true
        _streamingContent.value = ""

        val customInstructions = userProfile.value?.customInstructions.orEmpty().trim()
        val combinedSystemPrompt = buildString {
            append(_selectedPersona.value.systemPrompt)
            if (customInstructions.isNotEmpty()) {
                append("\n\nUser Custom Instructions:\n")
                append(customInstructions)
            }
        }

        try {
            val fullReply = aiRepository.streamChatReply(
                modelOption = modelOption,
                systemPrompt = combinedSystemPrompt,
                historyMessages = history,
                userPromptText = userPrompt,
                attachments = attachments,
                onFirstToken = {
                    _isWaitingFirstToken.value = false
                },
                onTokenAccumulated = { partial ->
                    _streamingContent.value = partial
                }
            )

            if (fullReply.isNotBlank()) {
                persistAssistantReply(
                    chatId = chatId,
                    isTemp = isTemp,
                    modelId = modelOption.modelId,
                    content = fullReply,
                    generatedImageBase64 = null,
                    orderIndex = assistantOrderIndex
                )
            } else {
                _toastEvents.tryEmit("Model returned an empty response.")
            }
        } catch (e: TimeoutCancellationException) {
            val partial = _streamingContent.value.trim()
            if (partial.isNotEmpty()) {
                persistAssistantReply(
                    chatId = chatId,
                    isTemp = isTemp,
                    modelId = modelOption.modelId,
                    content = partial,
                    generatedImageBase64 = null,
                    orderIndex = assistantOrderIndex
                )
            }
            _toastEvents.tryEmit("Response timed out. Please try again.")
        } catch (e: CancellationException) {
            // User pressed Stop Generating — preserve partial response if any tokens arrived
            val partial = _streamingContent.value.trim()
            if (partial.isNotEmpty()) {
                viewModelScope.launch {
                    persistAssistantReply(
                        chatId = chatId,
                        isTemp = isTemp,
                        modelId = modelOption.modelId,
                        content = partial,
                        generatedImageBase64 = null,
                        orderIndex = assistantOrderIndex
                    )
                }
            }
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Streaming chat turn failed", e)
            _toastEvents.tryEmit(formatAiErrorMessage(e))
        } finally {
            _isStreaming.value = false
            _isWaitingFirstToken.value = false
            _streamingContent.value = ""
        }
    }

    private suspend fun persistAssistantReply(
        chatId: String?,
        isTemp: Boolean,
        modelId: String,
        content: String,
        generatedImageBase64: String?,
        orderIndex: Long
    ) {
        if (isTemp) {
            val msg = ChatMessage(
                id = UUID.randomUUID().toString(),
                userId = currentUserId,
                chatId = "temp",
                role = "assistant",
                content = content,
                model = modelId,
                feedback = "none",
                generatedImageBase64 = generatedImageBase64,
                orderIndex = orderIndex,
                createdAt = Timestamp.now(),
                updatedAt = Timestamp.now()
            )
            _temporaryMessages.value = _temporaryMessages.value + msg
        } else if (!chatId.isNullOrBlank()) {
            val msgId = chatRepository.newMessageId(currentUserId, chatId)
            val res = chatRepository.createMessage(
                userId = currentUserId,
                chatId = chatId,
                messageId = msgId,
                role = "assistant",
                content = content,
                model = modelId,
                orderIndex = orderIndex,
                generatedImageBase64 = generatedImageBase64
            )
            if (res.isFailure) {
                _toastEvents.tryEmit("Failed to save AI response to database.")
            } else {
                chatRepository.updateChatPreview(currentUserId, chatId, content.take(120))
            }
        }
    }

    private fun formatAiErrorMessage(e: Exception): String {
        val raw = e.localizedMessage.orEmpty()
        return when {
            "403" in raw || "app check" in raw.lowercase() ->
                "App attestation error (403). Verify Firebase AI Logic & App Check setup."
            "429" in raw || "quota" in raw.lowercase() ->
                "Rate limit or quota reached. Please wait a moment and try again."
            "network" in raw.lowercase() || "unable to resolve host" in raw.lowercase() ->
                "Network connection issue. Check your internet connection."
            else -> raw.ifBlank { "AI generation failed. Please try again." }
        }
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private fun groupChatsByDate(chats: List<ChatThread>): List<GroupedChats> {
        if (chats.isEmpty()) return emptyList()
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val todayStart = cal.timeInMillis
        val yesterdayStart = todayStart - 24L * 60 * 60 * 1000
        val sevenDaysStart = todayStart - 7L * 24 * 60 * 60 * 1000

        val map = linkedMapOf<DateBucket, MutableList<ChatThread>>(
            DateBucket.TODAY to mutableListOf(),
            DateBucket.YESTERDAY to mutableListOf(),
            DateBucket.PREVIOUS_7_DAYS to mutableListOf(),
            DateBucket.OLDER to mutableListOf()
        )

        chats.sortedByDescending {
            (it.updatedAt ?: it.createdAt ?: Timestamp(0, 0)).toDate().time
        }.forEach { chat ->
            val timeMs = (chat.updatedAt ?: chat.createdAt)?.toDate()?.time ?: System.currentTimeMillis()
            val bucket = when {
                timeMs >= todayStart -> DateBucket.TODAY
                timeMs >= yesterdayStart -> DateBucket.YESTERDAY
                timeMs >= sevenDaysStart -> DateBucket.PREVIOUS_7_DAYS
                else -> DateBucket.OLDER
            }
            map[bucket]?.add(chat)
        }

        return map.entries
            .filter { it.value.isNotEmpty() }
            .map { GroupedChats(it.key, it.value) }
    }
}
