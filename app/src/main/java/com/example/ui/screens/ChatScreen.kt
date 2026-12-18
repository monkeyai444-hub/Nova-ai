package com.example.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.MediaUtils
import com.example.data.model.AiModelOption
import com.example.data.model.ChatMessage
import com.example.data.model.ChatPersona
import com.example.data.model.PendingAttachment
import com.example.ui.components.MarkdownMessageContent
import kotlinx.coroutines.launch

@Composable
fun MainChatApp(
    viewModel: ChatViewModel,
    userEmail: String,
    userInitials: String,
    isDarkTheme: Boolean,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    val groupedChats by viewModel.filteredGroupedChats.collectAsStateWithLifecycle()
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val imagesState by viewModel.generatedImagesState.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val activeChatId by viewModel.activeChatId.collectAsStateWithLifecycle()
    val isTemporaryChat by viewModel.isTemporaryChat.collectAsStateWithLifecycle()
    val selectedModel by viewModel.selectedModel.collectAsStateWithLifecycle()
    val selectedPersona by viewModel.selectedPersona.collectAsStateWithLifecycle()
    val inputText by viewModel.inputText.collectAsStateWithLifecycle()
    val pendingAttachments by viewModel.pendingAttachments.collectAsStateWithLifecycle()
    val editingMessage by viewModel.editingMessage.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isStreaming by viewModel.isStreaming.collectAsStateWithLifecycle()
    val isWaitingFirstToken by viewModel.isWaitingFirstToken.collectAsStateWithLifecycle()
    val streamingContent by viewModel.streamingContent.collectAsStateWithLifecycle()
    val isGeneratingImage by viewModel.isGeneratingImage.collectAsStateWithLifecycle()

    var secondaryDestination by remember { mutableStateOf(SecondaryDestination.NONE) }

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val attachment = MediaUtils.loadAttachmentFromUri(context, uri)
                if (attachment != null) {
                    viewModel.addAttachment(attachment)
                } else {
                    snackbarHostState.showSnackbar("Could not load selected image.")
                }
            }
        }
    }

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val attachment = MediaUtils.loadAttachmentFromUri(context, uri)
                if (attachment != null) {
                    viewModel.addAttachment(attachment)
                } else {
                    snackbarHostState.showSnackbar("File too large or unreadable (max 12 MB PDF).")
                }
            }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                val combined = if (inputText.isBlank()) spoken else "$inputText $spoken"
                viewModel.updateInputText(combined)
            }
        }
    }

    when (secondaryDestination) {
        SecondaryDestination.IMAGES -> {
            ImagesStudioScreen(
                imagesState = imagesState,
                isGeneratingImage = isGeneratingImage,
                onGenerateImage = { prompt, cb -> viewModel.generateStandaloneImage(prompt, cb) },
                onDeleteImage = { viewModel.deleteGeneratedImage(it) },
                onBack = { secondaryDestination = SecondaryDestination.NONE }
            )
        }
        SecondaryDestination.LIBRARY -> {
            val allChats = (chatsState as? DataUiState.Success)?.data.orEmpty()
            LibraryScreen(
                chats = allChats,
                onSelectChat = { chat ->
                    viewModel.openChat(chat)
                    secondaryDestination = SecondaryDestination.NONE
                },
                onUsePromptTemplate = { prompt ->
                    viewModel.startNewChat()
                    viewModel.updateInputText(prompt)
                    secondaryDestination = SecondaryDestination.NONE
                },
                onBack = { secondaryDestination = SecondaryDestination.NONE }
            )
        }
        SecondaryDestination.CUSTOMIZE -> {
            CustomizeScreen(
                userProfile = userProfile,
                userEmail = userEmail,
                isDarkTheme = isDarkTheme,
                selectedModel = selectedModel,
                onToggleTheme = { viewModel.setDarkMode(it) },
                onSavePreferences = { instructions, model ->
                    viewModel.saveCustomInstructions(instructions, model)
                },
                onSignOut = {
                    secondaryDestination = SecondaryDestination.NONE
                    onSignOut()
                },
                onBack = { secondaryDestination = SecondaryDestination.NONE }
            )
        }
        SecondaryDestination.EXPLORE -> {
            ExplorePersonasScreen(
                activePersona = selectedPersona,
                onSelectPersona = { persona ->
                    viewModel.startNewChat(persona = persona)
                    secondaryDestination = SecondaryDestination.NONE
                },
                onBack = { secondaryDestination = SecondaryDestination.NONE }
            )
        }
        SecondaryDestination.NONE -> {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    NovaDrawerSheet(
                        groupedChats = groupedChats,
                        activeChatId = activeChatId,
                        searchQuery = searchQuery,
                        userProfile = userProfile,
                        userInitials = userInitials,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onSelectChat = { chat ->
                            viewModel.openChat(chat)
                            scope.launch { drawerState.close() }
                        },
                        onNewChat = {
                            viewModel.startNewChat()
                            scope.launch { drawerState.close() }
                        },
                        onRenameChat = viewModel::renameChat,
                        onTogglePinChat = viewModel::togglePinChat,
                        onDeleteChat = viewModel::deleteChat,
                        onOpenDestination = { dest ->
                            scope.launch { drawerState.close() }
                            secondaryDestination = dest
                        }
                    )
                }
            ) {
                ChatMainScaffold(
                    snackbarHostState = snackbarHostState,
                    messagesState = messagesState,
                    selectedModel = selectedModel,
                    selectedPersona = selectedPersona,
                    isTemporaryChat = isTemporaryChat,
                    isDarkTheme = isDarkTheme,
                    inputText = inputText,
                    pendingAttachments = pendingAttachments,
                    editingMessage = editingMessage,
                    isStreaming = isStreaming,
                    isWaitingFirstToken = isWaitingFirstToken,
                    streamingContent = streamingContent,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onSelectModel = viewModel::selectModel,
                    onToggleTemporaryChat = viewModel::toggleTemporaryChat,
                    onNewChat = { viewModel.startNewChat() },
                    onInputChange = viewModel::updateInputText,
                    onSendMessage = { viewModel.sendMessage() },
                    onStopStreaming = viewModel::stopStreaming,
                    onRegenerate = viewModel::regenerateLastResponse,
                    onEditMessage = viewModel::startEditMessage,
                    onCancelEdit = viewModel::cancelEdit,
                    onFeedback = viewModel::setMessageFeedback,
                    onRemoveAttachment = viewModel::removeAttachment,
                    onPickPhoto = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onPickDocument = {
                        docPickerLauncher.launch(
                            arrayOf("application/pdf", "text/*", "application/json")
                        )
                    },
                    onLaunchVoiceInput = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                            )
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to NovaChat")
                        }
                        try {
                            speechLauncher.launch(intent)
                        } catch (_: ActivityNotFoundException) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Voice dictation is not available on this device.")
                            }
                        }
                    },
                    onShowCopied = {
                        scope.launch { snackbarHostState.showSnackbar("Copied to clipboard") }
                    },
                    onStarterClick = { starter ->
                        when (starter.action) {
                            StarterAction.IMAGE_MODE -> {
                                viewModel.selectModel(AiModelOption.NANO_BANANA)
                                viewModel.updateInputText("Create a stylized illustration of ")
                            }
                            StarterAction.FILL_PROMPT -> {
                                viewModel.updateInputText(starter.prompt)
                            }
                            StarterAction.SEND_PROMPT -> {
                                viewModel.sendMessage(starter.prompt)
                            }
                        }
                    }
                )
            }
        }
    }
}

private enum class StarterAction {
    IMAGE_MODE,
    FILL_PROMPT,
    SEND_PROMPT
}

private data class StarterPromptItem(
    val icon: ImageVector,
    val label: String,
    val prompt: String,
    val action: StarterAction
)

@Composable
private fun ChatMainScaffold(
    snackbarHostState: SnackbarHostState,
    messagesState: DataUiState<List<ChatMessage>>,
    selectedModel: AiModelOption,
    selectedPersona: ChatPersona,
    isTemporaryChat: Boolean,
    isDarkTheme: Boolean,
    inputText: String,
    pendingAttachments: List<PendingAttachment>,
    editingMessage: ChatMessage?,
    isStreaming: Boolean,
    isWaitingFirstToken: Boolean,
    streamingContent: String,
    onOpenDrawer: () -> Unit,
    onSelectModel: (AiModelOption) -> Unit,
    onToggleTemporaryChat: () -> Unit,
    onNewChat: () -> Unit,
    onInputChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onStopStreaming: () -> Unit,
    onRegenerate: () -> Unit,
    onEditMessage: (ChatMessage) -> Unit,
    onCancelEdit: () -> Unit,
    onFeedback: (ChatMessage, String) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onPickDocument: () -> Unit,
    onLaunchVoiceInput: () -> Unit,
    onShowCopied: () -> Unit,
    onStarterClick: (StarterPromptItem) -> Unit
) {
    val listState = rememberLazyListState()
    val messages = (messagesState as? DataUiState.Success)?.data.orEmpty()

    LaunchedEffect(messages.size, streamingContent.length, isStreaming) {
        val total = messages.size + (if (isStreaming) 1 else 0)
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            ChatTopBar(
                selectedModel = selectedModel,
                selectedPersona = selectedPersona,
                isTemporaryChat = isTemporaryChat,
                hasMessages = messages.isNotEmpty(),
                onOpenDrawer = onOpenDrawer,
                onSelectModel = onSelectModel,
                onToggleTemporaryChat = onToggleTemporaryChat,
                onNewChat = onNewChat
            )
        },
        bottomBar = {
            ChatBottomInputArea(
                inputText = inputText,
                selectedModel = selectedModel,
                pendingAttachments = pendingAttachments,
                editingMessage = editingMessage,
                isStreaming = isStreaming,
                onInputChange = onInputChange,
                onSendMessage = onSendMessage,
                onStopStreaming = onStopStreaming,
                onCancelEdit = onCancelEdit,
                onRemoveAttachment = onRemoveAttachment,
                onPickPhoto = onPickPhoto,
                onPickDocument = onPickDocument,
                onSelectImageMode = { onSelectModel(AiModelOption.NANO_BANANA) },
                onLaunchVoiceInput = onLaunchVoiceInput
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (messagesState) {
                is DataUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is DataUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = messagesState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
                is DataUiState.Success -> {
                    if (messages.isEmpty() && !isStreaming) {
                        EmptyChatState(
                            isTemporaryChat = isTemporaryChat,
                            selectedPersona = selectedPersona,
                            selectedModel = selectedModel,
                            onStarterClick = onStarterClick,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        val lastAssistantId = messages.lastOrNull { it.role == "assistant" }?.id
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 760.dp)
                                .align(Alignment.TopCenter)
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                if (msg.role == "user") {
                                    UserMessageItem(
                                        message = msg,
                                        onCopy = onShowCopied,
                                        onEdit = { onEditMessage(msg) }
                                    )
                                } else {
                                    AssistantMessageItem(
                                        message = msg,
                                        isLatest = msg.id == lastAssistantId && !isStreaming,
                                        isDarkTheme = isDarkTheme,
                                        onCopy = onShowCopied,
                                        onRegenerate = onRegenerate,
                                        onLike = { onFeedback(msg, "liked") },
                                        onDislike = { onFeedback(msg, "disliked") }
                                    )
                                }
                            }

                            if (isStreaming) {
                                item(key = "streaming_assistant") {
                                    StreamingAssistantItem(
                                        model = selectedModel,
                                        isWaitingFirstToken = isWaitingFirstToken,
                                        streamingContent = streamingContent,
                                        isDarkTheme = isDarkTheme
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

@Composable
private fun ChatTopBar(
    selectedModel: AiModelOption,
    selectedPersona: ChatPersona,
    isTemporaryChat: Boolean,
    hasMessages: Boolean,
    onOpenDrawer: () -> Unit,
    onSelectModel: (AiModelOption) -> Unit,
    onToggleTemporaryChat: () -> Unit,
    onNewChat: () -> Unit
) {
    var modelMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Two-line drawer menu button in circular surface (matching screenshot)
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            onClick = onOpenDrawer,
            modifier = Modifier.testTag("top_menu_button")
        ) {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                TwoLineMenuIcon(
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Center: Model Selector Pill
        Box {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.75f),
                onClick = { modelMenuExpanded = true },
                modifier = Modifier.testTag("model_selector_button")
            ) {
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (selectedPersona != ChatPersona.ASSISTANT) {
                            "${selectedModel.displayName} · ${selectedPersona.title}"
                        } else {
                            selectedModel.displayName
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = "Select AI model",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            DropdownMenu(
                expanded = modelMenuExpanded,
                onDismissRequest = { modelMenuExpanded = false }
            ) {
                AiModelOption.entries.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(option.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    option.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        trailingIcon = {
                            if (option == selectedModel) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        onClick = {
                            modelMenuExpanded = false
                            onSelectModel(option)
                        }
                    )
                }
            }
        }

        // Right: Temporary chat / New chat circular buttons
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (hasMessages) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    onClick = onNewChat,
                    modifier = Modifier.testTag("top_new_chat_button")
                ) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "New chat",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Surface(
                shape = CircleShape,
                color = if (isTemporaryChat) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainer,
                border = if (isTemporaryChat) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                onClick = onToggleTemporaryChat,
                modifier = Modifier.testTag("temporary_chat_toggle")
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChatBubbleOutline,
                        contentDescription = stringResource(R.string.temporary_chat_label),
                        tint = if (isTemporaryChat) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TwoLineMenuIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = 2.2.dp.toPx()
        drawLine(
            color = color,
            start = Offset(size.width * 0.12f, size.height * 0.35f),
            end = Offset(size.width * 0.88f, size.height * 0.35f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.12f, size.height * 0.65f),
            end = Offset(size.width * 0.62f, size.height * 0.65f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun EmptyChatState(
    isTemporaryChat: Boolean,
    selectedPersona: ChatPersona,
    selectedModel: AiModelOption,
    onStarterClick: (StarterPromptItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val starters = remember {
        listOf(
            StarterPromptItem(
                icon = Icons.Outlined.Image,
                label = "Create an image or sticker",
                prompt = "",
                action = StarterAction.IMAGE_MODE
            ),
            StarterPromptItem(
                icon = Icons.Outlined.Edit,
                label = "Write or edit",
                prompt = "Help me write and polish: ",
                action = StarterAction.FILL_PROMPT
            ),
            StarterPromptItem(
                icon = Icons.Outlined.Lightbulb,
                label = "Explain a complex topic",
                prompt = "Explain how quantum entanglement works in simple terms with an analogy.",
                action = StarterAction.SEND_PROMPT
            ),
            StarterPromptItem(
                icon = Icons.Outlined.Code,
                label = "Analyze code or a document",
                prompt = "Help me review and optimize this code or file: ",
                action = StarterAction.FILL_PROMPT
            )
        )
    }

    Column(
        modifier = modifier
            .padding(horizontal = 20.dp)
            .widthIn(max = 640.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Subtle centered emblem / status
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NovaStarMark(
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(38.dp)
                )
                if (isTemporaryChat) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Text(
                            text = "Temporary Chat · Not saved to history",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                } else if (selectedPersona != ChatPersona.ASSISTANT) {
                    Text(
                        text = selectedPersona.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = selectedPersona.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (selectedModel.isImageModel) {
                    Text(
                        text = "Image Studio",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Describe any image or attach a photo to remix it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Bottom 4 clickable starter rows (cleanly matching reference screenshot)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            starters.forEachIndexed { idx, starter ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onStarterClick(starter) }
                        .padding(horizontal = 10.dp)
                        .testTag("starter_prompt_$idx"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = starter.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = starter.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun UserMessageItem(
    message: ChatMessage,
    onCopy: () -> Unit,
    onEdit: () -> Unit
) {
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        if (message.attachmentNames.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                items(message.attachmentNames) { name ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = name,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (message.content.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.widthIn(max = 310.dp)
            ) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(message.content))
                    onCopy()
                },
                modifier = Modifier.testTag("copy_user_msg_${message.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy prompt",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.testTag("edit_user_msg_${message.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Edit prompt",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun AssistantMessageItem(
    message: ChatMessage,
    isLatest: Boolean,
    isDarkTheme: Boolean,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val modelOption = remember(message.model) { AiModelOption.fromId(message.model) }
    val generatedBitmap = remember(message.generatedImageBase64) {
        MediaUtils.decodeBase64ToBitmap(message.generatedImageBase64)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NovaStarMark(
                primaryColor = MaterialTheme.colorScheme.primary,
                secondaryColor = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = modelOption.displayName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (generatedBitmap != null) {
            Image(
                bitmap = generatedBitmap.asImageBitmap(),
                contentDescription = message.content,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
            )
        }

        if (message.content.isNotBlank()) {
            MarkdownMessageContent(
                markdown = message.content,
                isStreaming = false,
                isDarkTheme = isDarkTheme
            )
        }

        // Message Action Row (Copy, Like, Dislike, Regenerate)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(message.content))
                    onCopy()
                },
                modifier = Modifier.testTag("copy_assistant_msg_${message.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy response",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onLike,
                modifier = Modifier.testTag("like_msg_${message.id}")
            ) {
                Icon(
                    imageVector = if (message.feedback == "liked") Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                    contentDescription = "Like response",
                    tint = if (message.feedback == "liked") MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onDislike,
                modifier = Modifier.testTag("dislike_msg_${message.id}")
            ) {
                Icon(
                    imageVector = if (message.feedback == "disliked") Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                    contentDescription = "Dislike response",
                    tint = if (message.feedback == "disliked") MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (isLatest) {
                IconButton(
                    onClick = onRegenerate,
                    modifier = Modifier.testTag("regenerate_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.regenerate_response),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamingAssistantItem(
    model: AiModelOption,
    isWaitingFirstToken: Boolean,
    streamingContent: String,
    isDarkTheme: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NovaStarMark(
                primaryColor = MaterialTheme.colorScheme.primary,
                secondaryColor = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = model.displayName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isWaitingFirstToken && streamingContent.isBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Text(
                    text = if (model.isImageModel) "Generating artwork (30–60s)…" else "Thinking…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            MarkdownMessageContent(
                markdown = streamingContent,
                isStreaming = true,
                isDarkTheme = isDarkTheme
            )
        }
    }
}

@Composable
private fun ChatBottomInputArea(
    inputText: String,
    selectedModel: AiModelOption,
    pendingAttachments: List<PendingAttachment>,
    editingMessage: ChatMessage?,
    isStreaming: Boolean,
    onInputChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onStopStreaming: () -> Unit,
    onCancelEdit: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onPickDocument: () -> Unit,
    onSelectImageMode: () -> Unit,
    onLaunchVoiceInput: () -> Unit
) {
    var attachMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Editing indicator banner
        AnimatedVisibility(visible = editingMessage != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Editing prompt · Re-runs from here",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onCancelEdit) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cancel edit", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Pending Attachments Preview Strip
        AnimatedVisibility(visible = pendingAttachments.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                items(pendingAttachments, key = { it.id }) { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.isImage && item.bitmap != null) {
                                Image(
                                    bitmap = item.bitmap.asImageBitmap(),
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(32.dp)
                                    .clickable { onRemoveAttachment(item.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "Remove ${item.name}",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Main Floating Pill Input Bar (matching screenshot)
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                // + Attachment / Mode Button
                Box {
                    IconButton(
                        onClick = { attachMenuExpanded = true },
                        enabled = !isStreaming,
                        modifier = Modifier.testTag("attach_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add image or file",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    DropdownMenu(
                        expanded = attachMenuExpanded,
                        onDismissRequest = { attachMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Photos") },
                            leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                            onClick = {
                                attachMenuExpanded = false
                                onPickPhoto()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Files (PDF, TXT, Code)") },
                            leadingIcon = { Icon(Icons.Outlined.AttachFile, contentDescription = null) },
                            onClick = {
                                attachMenuExpanded = false
                                onPickDocument()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Create Image") },
                            leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
                            onClick = {
                                attachMenuExpanded = false
                                onSelectImageMode()
                            }
                        )
                    }
                }

                // Auto-expanding Input Text Field
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 12.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = if (selectedModel.isImageModel) {
                                stringResource(R.string.ask_image_placeholder)
                            } else {
                                stringResource(R.string.ask_placeholder)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = onInputChange,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                        keyboardActions = KeyboardActions(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chat_input_field")
                    )
                }

                // Mic Voice Dictation Button
                IconButton(
                    onClick = onLaunchVoiceInput,
                    enabled = !isStreaming,
                    modifier = Modifier.testTag("voice_input_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Mic,
                        contentDescription = "Voice input",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Send / Stop Generating Cobalt Circle Button
                val canSend = inputText.isNotBlank() || pendingAttachments.isNotEmpty()
                Box(
                    modifier = Modifier.padding(end = 2.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = when {
                            isStreaming -> MaterialTheme.colorScheme.onSurface
                            canSend -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        },
                        onClick = {
                            if (isStreaming) onStopStreaming()
                            else if (canSend) onSendMessage()
                        },
                        modifier = Modifier.testTag(if (isStreaming) "stop_generating_button" else "send_message_button")
                    ) {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isStreaming) Icons.Filled.Stop else Icons.Filled.ArrowUpward,
                                contentDescription = if (isStreaming) {
                                    stringResource(R.string.stop_generating)
                                } else {
                                    "Send message"
                                },
                                tint = if (isStreaming) MaterialTheme.colorScheme.background else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
