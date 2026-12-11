package me.rerere.rikkahub.ui.components.ai
import me.rerere.rikkahub.ui.components.ui.AppearanceOptionSurface
import me.rerere.rikkahub.ui.components.ui.appearanceOutlinedTextFieldColors
import me.rerere.rikkahub.ui.components.ui.appearanceTextButtonColors

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.BasicAlertDialog
import me.rerere.rikkahub.ui.components.ui.AppearanceDropdownMenu as DropdownMenu
import me.rerere.rikkahub.ui.components.ui.IsolatedOverlaySurface
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.dokar.sonner.ToastType
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.resolveReasoningLevelSupport
import me.rerere.ai.provider.supportsReasoningCapability
import me.rerere.asr.ASRStatus
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.ArrowUp02
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.FullScreen
import me.rerere.hugeicons.stroke.Zap
import me.rerere.rikkahub.R
import me.rerere.rikkahub.service.formatUserFacingError
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.ExtensionManagementMode
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.datastore.getCurrentChatModel
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getQuickMessagesOfAssistant
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.QuickMessage
import me.rerere.rikkahub.ui.components.ai.completion.ChatCompletionContext
import me.rerere.rikkahub.ui.components.ai.completion.ChatCompletionItem
import me.rerere.rikkahub.ui.components.ai.completion.ChatCompletionList
import me.rerere.rikkahub.ui.components.ai.completion.ChatCompletionProvider
import me.rerere.rikkahub.ui.components.ui.KeepScreenOn
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.ui.components.ui.permission.PermissionManager
import me.rerere.rikkahub.ui.components.ui.permission.PermissionRecordAudio
import me.rerere.rikkahub.ui.components.ui.permission.rememberPermissionState
import me.rerere.rikkahub.ui.context.LocalASRState
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.utils.SoundEffectPlayer
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.seconds

@Composable
fun ChatInput(
    state: ChatInputState,
    loading: Boolean,
    settings: Settings,
    hazeState: HazeState,
    enableSearch: Boolean,
    onUpdateSearchMode: (SearchMode) -> Unit,
    modifier: Modifier = Modifier,
    completionProviders: List<ChatCompletionProvider> = emptyList(),
    onUpdateChatModel: (Model) -> Unit,
    onUpdateAssistant: (Assistant) -> Unit,
    onUpdateSearchService: (Int) -> Unit,
    onMoreClick: () -> Unit,
    imageModel: Model? = null,
    imageGenerationLoading: Boolean = false,
    onGenerateImageClick: () -> Unit = {},
    onCancelClick: () -> Unit,
    onSendClick: () -> Unit,
) {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val assistant = settings.getCurrentAssistant()
    val chatModel = settings.getCurrentChatModel()

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var showSendTargetMenu by remember(imageModel?.id) { mutableStateOf(false) }

    val containerShape = MaterialTheme.shapes.largeIncreased

    fun mediaImportPending(): Boolean {
        if (!state.importingMedia) return false
        toaster.show("附件正在导入或预处理，请完成后再发送。", type = ToastType.Warning)
        return true
    }

    fun sendMessage() {
        if (loading) {
            onCancelClick()
            return
        }
        if (mediaImportPending()) return
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        when {
            loading -> onCancelClick()
            imageModel != null && !state.isEditing() -> showSendTargetMenu = true
            else -> onSendClick()
        }
    }

    fun sendToChatModel() {
        if (mediaImportPending()) return
        showSendTargetMenu = false
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        onSendClick()
    }

    fun sendToImageModel() {
        if (mediaImportPending()) return
        showSendTargetMenu = false
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        onGenerateImageClick()
    }

    val asr = LocalASRState.current
    val asrState by asr.state.collectAsState()
    val hapticFeedback = LocalHapticFeedback.current
    val soundEffectPlayer: SoundEffectPlayer = koinInject()
    val asrPermission = rememberPermissionState(PermissionRecordAudio)
    PermissionManager(permissionState = asrPermission)
    var asrDraft by remember(state) { mutableStateOf("") }
    var ownsAsr by remember(state) { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(state) {
        onDispose { if (ownsAsr) asr.cancel() }
    }
    LaunchedEffect(asrState.status) {
        when (asrState.status) {
            ASRStatus.Listening -> {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                soundEffectPlayer.play(R.raw.asr_start)
            }

            ASRStatus.Stopping -> {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
                soundEffectPlayer.play(R.raw.asr_stop)
            }

            else -> {}
        }
    }
    LaunchedEffect(asrState.errorMessage) {
        asrState.errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
            toaster.show(message = context.formatUserFacingError(message), type = ToastType.Error)
        }
    }

    Surface(color = Color.Transparent) {
        Column(
            modifier = modifier
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp)
                .padding(bottom = 8.dp),
        ) {
            ChatComposerSurface(
                settings = settings,
                hazeState = hazeState,
                shape = containerShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (state.messageContent.isNotEmpty()) {
                        MediaFileInputRow(state = state)
                    }

                    if (ownsAsr) {
                        AppearanceOptionSurface(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (asrDraft.isNotBlank()) {
                                    if (asrState.isRecording) Text(asrDraft, maxLines = 3)
                                    else androidx.compose.material3.OutlinedTextField(
                                        colors = appearanceOutlinedTextFieldColors(),
                                        value = asrDraft, onValueChange = { asrDraft = it },
                                        modifier = Modifier.fillMaxWidth(), maxLines = 4,
                                        label = { Text("转写草稿") })
                                }
                                androidx.compose.foundation.layout.FlowRow {
                                    androidx.compose.material3.TextButton(
                                        colors = appearanceTextButtonColors(),
                                        enabled = !asrState.isRecording && asrDraft.isNotBlank(),
                                        onClick = {
                                            state.textContent.edit {
                                                replace(selection.min, selection.max, asrDraft)
                                            }
                                            asrDraft = ""; ownsAsr = false
                                        }) { Text("插入输入框") }
                                    if (asrState.canRetry) androidx.compose.material3.TextButton(colors = appearanceTextButtonColors(), onClick = { asr.retry() }) { Text("重试转写") }
                                    androidx.compose.material3.TextButton(colors = appearanceTextButtonColors(), onClick = {
                                        asr.cancel(); asrDraft = ""; ownsAsr = false
                                    }) { Text("取消录音") }
                                }
                            }
                        }
                    }
                    TextInputRow(
                        state = state,
                        completionProviders = completionProviders,
                        onSendMessage = { sendMessage() },
                    )

                    Box(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                    ModelSelector(
                        modelId = assistant.chatModelId ?: settings.chatModelId,
                        providers = settings.providers,
                        onSelect = onUpdateChatModel,
                        type = ModelType.CHAT,
                        onlyIcon = true,
                        modifier = Modifier,
                    )

                    val enableSearchMsg = stringResource(R.string.web_search_enabled)
                    val disableSearchMsg = stringResource(R.string.web_search_disabled)
                    SearchPickerButton(
                        enableSearch = enableSearch,
                        settings = settings,
                        onUpdateSearchMode = { mode ->
                            onUpdateSearchMode(mode)
                            val enabled = mode != SearchMode.OFF
                            toaster.show(
                                message = if (enabled) enableSearchMsg else disableSearchMsg,
                                duration = 1.seconds,
                                type = if (enabled) ToastType.Success else ToastType.Normal,
                            )
                        },
                        onUpdateSearchService = onUpdateSearchService,
                        model = chatModel,
                    )

                    val model = settings.findModelById(assistant.chatModelId ?: settings.chatModelId)
                    if (model?.supportsReasoningCapability() == true) {
                        val provider = model.findProvider(settings.providers)
                        val reasoningSupport = remember(model, provider) {
                            resolveReasoningLevelSupport(model, provider)
                        }
                        val effectiveReasoningLevel = reasoningSupport.coerce(assistant.reasoningLevel)
                        LaunchedEffect(
                            model.id,
                            provider?.id,
                            reasoningSupport.levels,
                            assistant.reasoningLevel,
                        ) {
                            if (effectiveReasoningLevel != assistant.reasoningLevel) {
                                onUpdateAssistant(
                                    assistant.copy(reasoningLevel = effectiveReasoningLevel)
                                )
                            }
                        }
                        ReasoningButton(
                            reasoningLevel = effectiveReasoningLevel,
                            onUpdateReasoningLevel = {
                                onUpdateAssistant(
                                    assistant.copy(reasoningLevel = reasoningSupport.coerce(it))
                                )
                            },
                            availableLevels = reasoningSupport.levels,
                            modelName = model.displayName.ifBlank { model.modelId },
                            compatibleEndpoint = reasoningSupport.compatibleEndpoint,
                            onlyIcon = true,
                        )
                     }
                }

                ActionIconButton(
                    onClick = onMoreClick,
                ) {
                    Icon(
                        imageVector = HugeIcons.Add01,
                        contentDescription = stringResource(R.string.more_options),
                    )
                }

                if (asrState.isAvailable || asrState.isRecording) {
                    AsrButton(
                        state = asrState,
                        onClick = {
                            when (asrState.status) {
                                ASRStatus.Listening -> asr.stop()
                                ASRStatus.Idle, ASRStatus.Error -> {
                                    if (!asrPermission.allRequiredPermissionsGranted) {
                                        asrPermission.requestPermissions()
                                    } else {
                                        asrDraft = ""
                                        ownsAsr = true
                                        asr.start { transcript ->
                                            asrDraft = transcript
                                        }
                                    }
                                }

                                ASRStatus.Connecting -> { asr.cancel(); ownsAsr = false }
                                ASRStatus.Stopping -> Unit
                            }
                        },
                    )
                }

                AnimatedVisibility(
                    visible = !asrState.isRecording,
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut(),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("chat_send_button")
                            .clip(CircleShape)
                            .combinedClickable(
                                enabled = loading || (!state.importingMedia && !state.isEmpty()),
                                onClick = { sendMessage() },
                                onLongClick = {},
                            ),
                    ) {
                        val containerColor = when {
                            loading -> MaterialTheme.colorScheme.errorContainer
                            state.isEmpty() || state.importingMedia -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            else -> MaterialTheme.colorScheme.primary
                        }
                        val contentColor = when {
                            loading -> MaterialTheme.colorScheme.onErrorContainer
                            state.isEmpty() || state.importingMedia -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            else -> MaterialTheme.colorScheme.onPrimary
                        }
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            shape = CircleShape,
                            color = containerColor,
                            content = {},
                        )
                        if (loading) {
                            KeepScreenOn()
                            Icon(
                                imageVector = HugeIcons.Cancel01,
                                contentDescription = stringResource(R.string.stop),
                                tint = contentColor,
                                modifier = Modifier.size(18.dp),
                            )
                        } else if (state.importingMedia) {
                            androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = HugeIcons.ArrowUp02,
                                contentDescription = stringResource(R.string.send),
                                tint = contentColor,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = showSendTargetMenu,
                            onDismissRequest = { showSendTargetMenu = false },
                            modifier = Modifier.widthIn(min = 232.dp, max = 320.dp),
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = stringResource(R.string.chat_send_to_chat_model),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                        Text(
                                            text = chatModel?.let { model ->
                                                model.displayName.ifBlank { model.modelId }
                                            }
                                                ?: stringResource(R.string.chat_page_select_model_required),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                },
                                enabled = chatModel != null,
                                leadingIcon = {
                                    AutoAIIcon(
                                        model = chatModel ?: Model(displayName = "chat"),
                                        modifier = Modifier.size(24.dp),
                                    )
                                },
                                onClick = ::sendToChatModel,
                            )
                            imageModel?.let { model ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = stringResource(R.string.chat_send_to_image_model),
                                                style = MaterialTheme.typography.labelLarge,
                                            )
                                            Text(
                                                text = model.displayName.ifBlank { model.modelId },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    },
                                    enabled = !imageGenerationLoading,
                                    leadingIcon = {
                                        AutoAIIcon(
                                            model = model,
                                            modifier = Modifier.size(24.dp),
                                            loading = imageGenerationLoading,
                                        )
                                    },
                                    trailingIcon = if (imageGenerationLoading) {
                                        {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = ::sendToImageModel,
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
    }
}

@Composable
private fun ActionIconButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(30.dp),
        shape = CircleShape,
        tonalElevation = 0.dp,
        color = Color.Transparent,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

@Composable
private fun TextInputRow(
    state: ChatInputState,
    completionProviders: List<ChatCompletionProvider>,
    onSendMessage: () -> Unit,
) {
    val settings = LocalSettings.current
    val filesManager: FilesManager = koinInject()
    val scope = rememberCoroutineScope()
    val assistant = settings.getCurrentAssistant()
    val quickMessages = remember(settings.quickMessages, assistant.quickMessageIds) {
        settings.getQuickMessagesOfAssistant(assistant)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (state.isEditing()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = stringResource(R.string.editing))
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = HugeIcons.Cancel01,
                        contentDescription = stringResource(R.string.cancel_edit),
                        modifier = Modifier.clickable { state.clearInput() }
                    )
                }
            }
        }

        var isFocused by remember { mutableStateOf(false) }
        var isFullScreen by remember { mutableStateOf(false) }
        var completionList by remember { mutableStateOf<ChatCompletionList?>(null) }
        val receiveContentListener = remember(
            settings.displaySetting.pasteLongTextAsFile, settings.displaySetting.pasteLongTextThreshold
        ) {
            ReceiveContentListener { transferableContent ->
                when {
                    transferableContent.hasMediaType(MediaType.Image) -> {
                        transferableContent.consume { item ->
                            val uri = item.uri
                            if (uri != null) {
                                scope.launch {
                                    state.addImages(filesManager.createChatFilesByContents(listOf(uri)))
                                }
                            }
                            uri != null
                        }
                    }

                    settings.displaySetting.pasteLongTextAsFile && transferableContent.hasMediaType(MediaType.Text) -> {
                        transferableContent.consume { item ->
                            val text = item.text?.toString()
                            if (text != null && text.length > settings.displaySetting.pasteLongTextThreshold) {
                                val document = filesManager.createChatTextFile(text)
                                state.addFiles(listOf(document))
                                true
                            } else {
                                false
                            }
                        }
                    }

                    else -> transferableContent
                }
            }
        }

        LaunchedEffect(completionProviders, isFocused) {
            if (!isFocused || completionProviders.isEmpty()) {
                completionList = null
                return@LaunchedEffect
            }

            snapshotFlow {
                ChatCompletionContext(
                    text = state.textContent.text.toString(),
                    selection = state.textContent.selection,
                )
            }.collectLatest { context ->
                val lists = completionProviders.mapNotNull { provider ->
                    try {
                        provider.complete(context)
                            ?.takeIf { it.items.isNotEmpty() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
                val primary = lists.firstOrNull()
                completionList = primary?.let { list ->
                    val mergedItems = lists
                        .filter { it.replacementRange == list.replacementRange }
                        .flatMap { it.items }
                        .distinctBy { it.label to it.insertText }
                        .sortedWith(
                            compareByDescending<ChatCompletionItem> { it.sortScore }
                                .thenBy { it.label.length }
                                .thenBy { it.label.lowercase() }
                        )
                        .take(8)
                    list.copy(items = mergedItems)
                }
            }
        }

        completionList?.takeIf { it.items.isNotEmpty() }?.let { list ->
            CompletionPopup(
                completionList = list,
                onItemClick = { item ->
                    state.applyCompletion(list.replacementRange, item)
                    completionList = null
                },
            )
        }

        TextField(
            state = state.textContent,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("chat_input")
                .contentReceiver(receiveContentListener)
                .onFocusChanged {
                    isFocused = it.isFocused
                },
            shape = MaterialTheme.shapes.largeIncreased,
            placeholder = { Text(stringResource(R.string.chat_input_placeholder)) },
            leadingIcon = if (quickMessages.isNotEmpty()) {
                {
                    if (settings.extensionManagementMode == ExtensionManagementMode.ENTERTAINMENT) {
                        EntertainmentQuickMessageButton(
                            quickMessages = quickMessages,
                            assistant = assistant,
                            sortMode = settings.quickMessageSortMode,
                            state = state,
                        )
                    } else {
                        QuickMessageButton(quickMessages = quickMessages, state = state)
                    }
                }
            } else {
                null
            },
            trailingIcon = if (isFocused) {
                {
                    IconButton(onClick = { isFullScreen = !isFullScreen }) {
                        Icon(HugeIcons.FullScreen, null)
                    }
                }
            } else {
                null
            },
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
            keyboardOptions = KeyboardOptions(
                imeAction = if (settings.displaySetting.sendOnEnter) ImeAction.Send else ImeAction.Default
            ),
            onKeyboardAction = {
                if (settings.displaySetting.sendOnEnter && !state.isEmpty()) {
                    onSendMessage()
                }
            },
            colors = TextFieldDefaults.colors().copy(
                unfocusedIndicatorColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
            ),
        )
        if (isFullScreen) {
            FullScreenEditor(state = state) {
                isFullScreen = false
            }
        }
    }
}

@Composable
private fun CompletionPopup(
    completionList: ChatCompletionList,
    onItemClick: (ChatCompletionItem) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp),
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            items(
                items = completionList.items,
                key = { item -> "${item.label}:${item.insertText}" },
            ) { item ->
                Surface(
                    onClick = { onItemClick(item) },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.Transparent,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item.icon?.let { icon ->
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            item.detail?.let { detail ->
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun ChatInputState.applyCompletion(
    replacementRange: TextRange,
    item: ChatCompletionItem,
) {
    val textLength = textContent.text.length
    val start = replacementRange.min.coerceIn(0, textLength)
    val end = replacementRange.max.coerceIn(start, textLength)
    textContent.edit {
        replace(start, end, item.insertText)
        selection = TextRange(start + item.insertText.length)
    }
}

@Composable
private fun QuickMessageButton(
    quickMessages: List<QuickMessage>,
    state: ChatInputState,
) {
    val settingsStore: SettingsStore = koinInject()
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    IconButton(
        onClick = {
            expanded = !expanded
        }) {
        Icon(HugeIcons.Zap, null)
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 200.dp, max = 360.dp)
        ) {
            quickMessages.forEach { quickMessage ->
                Surface(
                    onClick = {
                        state.appendText(quickMessage.content)
                        scope.launch { settingsStore.recordQuickMessageUse(quickMessage.id) }
                        expanded = false
                    },
                    color = Color.Transparent,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp)
                    ) {
                        Text(
                            text = quickMessage.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = quickMessage.content,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenEditor(
    state: ChatInputState, onDone: () -> Unit
) {
    BasicAlertDialog(
        onDismissRequest = {
            onDone()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding(),
            verticalArrangement = Arrangement.Bottom
        ) {
            IsolatedOverlaySurface(
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .fillMaxHeight(0.9f),
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(8.dp)
                        .fillMaxSize(),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row {
                        TextButton(
                            onClick = {
                                onDone()
                            }) {
                            Text(stringResource(R.string.chat_page_save))
                        }
                    }
                    TextField(
                        state = state.textContent,
                        modifier = Modifier
                            .padding(bottom = 2.dp)
                            .fillMaxSize(),
                        shape = RoundedCornerShape(32.dp),
                        placeholder = {
                            Text(stringResource(R.string.chat_input_placeholder))
                        },
                        colors = TextFieldDefaults.colors().copy(
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                        ),
                    )
                }
            }
        }
    }
}
