package me.rerere.rikkahub.ui.pages.chat

import kotlinx.coroutines.ensureActive

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Edit01
import me.rerere.hugeicons.stroke.Idea01
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.hugeicons.stroke.Sparkles
import me.rerere.hugeicons.stroke.Tick01
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.ArrowDownDouble
import me.rerere.hugeicons.stroke.ArrowUpDouble
import me.rerere.hugeicons.stroke.CursorPointer01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.BookOpen01
import me.rerere.hugeicons.stroke.ChartColumn
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.Files02
import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.zIndex
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.ChatSuggestionItem
import me.rerere.rikkahub.data.model.currentChatSuggestions
import me.rerere.rikkahub.data.model.suggestionSourceMessage
import me.rerere.rikkahub.data.model.suggestionConfig
import me.rerere.rikkahub.data.model.SuggestionTrigger
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.replaceRegexes
import me.rerere.rikkahub.service.ChatError
import me.rerere.rikkahub.data.ai.canContinueInterruptedResponse
import me.rerere.rikkahub.ui.components.message.ChatMessage
import me.rerere.rikkahub.ui.components.richtext.preloadMarkdownContents
import me.rerere.rikkahub.ui.components.ui.ErrorCardsDisplay
import me.rerere.rikkahub.ui.components.ui.ListSelectableItem
import me.rerere.rikkahub.ui.components.ui.Tooltip
import me.rerere.rikkahub.ui.hooks.ImeLazyListAutoScroller
import me.rerere.rikkahub.ui.modifier.shimmer
import me.rerere.rikkahub.ui.theme.ChatFontProvider
import me.rerere.rikkahub.utils.plus
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.uuid.Uuid

private const val TAG = "ChatList"
private const val LoadingIndicatorKey = "LoadingIndicator"
private const val ImageGenerationLoadingKey = "ImageGenerationLoading"
private const val ScrollBottomKey = "ScrollBottomKey"
private const val HISTORY_PRELOAD_BEFORE_COUNT = 2
private const val HISTORY_PRELOAD_AFTER_COUNT = 2
private const val HISTORY_PRELOAD_CHAR_BUDGET = 256 * 1024
private const val HISTORY_PRELOAD_IDLE_DEBOUNCE_MS = 240L
private const val STREAMING_SCROLL_INTERVAL_MS = 96L

private class MessageNodeListIdentity(val nodes: List<MessageNode>) {
    override fun equals(other: Any?): Boolean = other is MessageNodeListIdentity && nodes === other.nodes
    override fun hashCode(): Int = System.identityHashCode(nodes)
}

private data class StreamingOutputRevision(
    val messageCount: Int,
    val lastMessageId: Uuid?,
    val lastMessagePartCount: Int,
    val visibleTextLength: Int,
)

private fun UIMessage.streamingVisibleTextLength(): Int = parts.sumOf { part ->
    when (part) {
        is UIMessagePart.Text -> part.text.length
        is UIMessagePart.Reasoning -> part.reasoning.length
        else -> 0
    }
}

internal fun shouldFollowStreamingOutput(
    loading: Boolean,
    isScrollInProgress: Boolean,
    lastVisibleItemIndex: Int,
    totalItemCount: Int,
    lastVisibleItemEndPx: Int,
    viewportEndPx: Int,
    bottomInsetPx: Int,
    tolerancePx: Int,
): Boolean = loading &&
    !isScrollInProgress &&
    totalItemCount > 0 &&
    lastVisibleItemIndex == totalItemCount - 1 &&
    lastVisibleItemEndPx <= viewportEndPx - bottomInsetPx + tolerancePx.coerceAtLeast(0)

internal fun streamingBottomOverflowPx(
    lastVisibleItemEndPx: Int,
    viewportEndPx: Int,
    bottomInsetPx: Int,
): Int = (lastVisibleItemEndPx - (viewportEndPx - bottomInsetPx)).coerceAtLeast(0)

internal fun historyPreloadIndices(
    firstVisibleIndex: Int,
    lastVisibleIndex: Int,
    messageCount: Int,
    beforeCount: Int = HISTORY_PRELOAD_BEFORE_COUNT,
    afterCount: Int = HISTORY_PRELOAD_AFTER_COUNT,
): List<Int> {
    if (messageCount <= 0 || firstVisibleIndex !in 0 until messageCount) return emptyList()
    val safeLastVisible = lastVisibleIndex.coerceIn(firstVisibleIndex, messageCount - 1)
    return buildList {
        val firstPreloadIndex = (firstVisibleIndex - beforeCount.coerceAtLeast(0)).coerceAtLeast(0)
        for (index in firstVisibleIndex - 1 downTo firstPreloadIndex) add(index)
        val lastPreloadIndex = (safeLastVisible + afterCount.coerceAtLeast(0))
            .coerceAtMost(messageCount - 1)
        for (index in safeLastVisible + 1..lastPreloadIndex) add(index)
    }
}

private fun UIMessage.markdownPreloadContents(assistant: Assistant?): List<String> {
    val textScope = if (role == MessageRole.USER) {
        AssistantAffectScope.USER
    } else {
        AssistantAffectScope.ASSISTANT
    }
    return parts.mapNotNull { part ->
        when (part) {
            is UIMessagePart.Text -> part.text.replaceRegexes(
                assistant = assistant,
                scope = textScope,
                visual = true,
            )

            is UIMessagePart.Reasoning -> part.reasoning.replaceRegexes(
                assistant = assistant,
                scope = AssistantAffectScope.ASSISTANT,
                visual = true,
            )

            else -> null
        }?.takeIf(String::isNotBlank)
    }
}

@Composable
fun ChatList(
    innerPadding: PaddingValues,
    conversation: Conversation,
    state: LazyListState,
    loading: Boolean,
    imageGenerationLoading: Boolean = false,
    processingStatus: String? = null,
    previewMode: Boolean,
    settings: Settings,
    hazeState: HazeState,
    errors: List<ChatError> = emptyList(),
    onDismissError: (Uuid) -> Unit = {},
    onClearAllErrors: () -> Unit = {},
    onRegenerate: (UIMessage) -> Unit = {},
    onContinue: (UIMessage) -> Unit = {},
    onEdit: (UIMessage) -> Unit = {},
    onForkMessage: (UIMessage) -> Unit = {},
    forkingMessageId: Uuid? = null,
    onDelete: (UIMessage) -> Unit = {},
    onUpdateMessage: (MessageNode) -> Unit = {},
    onSuggestionAction: (ChatSuggestionItem) -> Unit = {},
    onInspirationSelected: (me.rerere.rikkahub.data.model.InspirationCard) -> Unit = {},
    suggestionGenerationState: me.rerere.rikkahub.service.SuggestionGenerationState = me.rerere.rikkahub.service.SuggestionGenerationState.IDLE,
    suggestionActions: SuggestionUiActions = SuggestionUiActions(),
    onRefreshSuggestions: () -> Unit = {},
    onDismissSuggestions: () -> Unit = {},
    onTranslate: ((UIMessage, java.util.Locale) -> Unit)? = null,
    onClearTranslation: (UIMessage) -> Unit = {},
    onJumpToMessage: (Int) -> Unit = {},
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onToolCancel: ((toolCallId: String, reason: String) -> Unit)? = null,
    onToggleFavorite: ((MessageNode) -> Unit)? = null,
    onConversationSystemPromptChange: ((String?) -> Unit)? = null,
) {
    val citationConversation by rememberUpdatedState(conversation)
    val citationJump by rememberUpdatedState(onJumpToMessage)
    val citationContext = remember(conversation.id) {
        me.rerere.rikkahub.ui.components.message.MessageCitationContext(
            resolve = { id -> me.rerere.rikkahub.ui.components.message.messageCitationPreview(citationConversation, id) },
            jump = { id ->
                val index = citationConversation.messageNodes.indexOfFirst { it.messages.getOrNull(it.selectIndex)?.id?.toString() == id }
                if (index >= 0) citationJump(index)
            },
        )
    }
    CompositionLocalProvider(me.rerere.rikkahub.ui.components.message.LocalMessageCitationContext provides citationContext) {
    AnimatedContent(
        targetState = previewMode,
        label = "ChatListMode",
        transitionSpec = {
            fadeIn() togetherWith fadeOut()
        }
    ) { target ->
        if (target) {
            ChatListPreview(
                innerPadding = innerPadding,
                conversation = conversation,
                settings = settings,
                hazeState = hazeState,
                onJumpToMessage = onJumpToMessage,
                animatedVisibilityScope = this@AnimatedContent,
            )
        } else {
            ChatListNormal(
                innerPadding = innerPadding,
                conversation = conversation,
                state = state,
                loading = loading,
                imageGenerationLoading = imageGenerationLoading,
                processingStatus = processingStatus,
                settings = settings,
                hazeState = hazeState,
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                onRegenerate = onRegenerate,
                onContinue = onContinue,
                onEdit = onEdit,
                onForkMessage = onForkMessage,
                forkingMessageId = forkingMessageId,
                onDelete = onDelete,
                onUpdateMessage = onUpdateMessage,
                onSuggestionAction = onSuggestionAction,
                onInspirationSelected = onInspirationSelected,
                suggestionGenerationState = suggestionGenerationState,
                suggestionActions = suggestionActions,
                onRefreshSuggestions = onRefreshSuggestions,
                onDismissSuggestions = onDismissSuggestions,
                onTranslate = onTranslate,
                onClearTranslation = onClearTranslation,
                animatedVisibilityScope = this@AnimatedContent,
                onToolApproval = onToolApproval,
                onToolAnswer = onToolAnswer,
                onToolCancel = onToolCancel,
                onToggleFavorite = onToggleFavorite,
                onConversationSystemPromptChange = onConversationSystemPromptChange,
            )
        }
    }
    }
}

@Composable
private fun ChatListNormal(
    innerPadding: PaddingValues,
    conversation: Conversation,
    state: LazyListState,
    loading: Boolean,
    imageGenerationLoading: Boolean,
    processingStatus: String? = null,
    settings: Settings,
    hazeState: HazeState,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
    onRegenerate: (UIMessage) -> Unit,
    onContinue: (UIMessage) -> Unit,
    onEdit: (UIMessage) -> Unit,
    onForkMessage: (UIMessage) -> Unit,
    forkingMessageId: Uuid?,
    onDelete: (UIMessage) -> Unit,
    onUpdateMessage: (MessageNode) -> Unit,
    onSuggestionAction: (ChatSuggestionItem) -> Unit,
    onInspirationSelected: (me.rerere.rikkahub.data.model.InspirationCard) -> Unit,
    suggestionGenerationState: me.rerere.rikkahub.service.SuggestionGenerationState,
    suggestionActions: SuggestionUiActions,
    onRefreshSuggestions: () -> Unit,
    onDismissSuggestions: () -> Unit,
    onTranslate: ((UIMessage, java.util.Locale) -> Unit)?,
    onClearTranslation: (UIMessage) -> Unit,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onToolCancel: ((toolCallId: String, reason: String) -> Unit)? = null,
    onToggleFavorite: ((MessageNode) -> Unit)? = null,
    onConversationSystemPromptChange: ((String?) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val loadingState by rememberUpdatedState(loading)
    val richTextScrollInProgress by androidx.compose.runtime.produceState(false, state) {
        snapshotFlow { state.isScrollInProgress }.collectLatest { scrolling ->
            if (!scrolling) delay(300)
            value = scrolling
        }
    }
    var isRecentScroll by remember { mutableStateOf(false) }
    val conversationUpdated by rememberUpdatedState(conversation)
    var displayedMessageNodes by remember(conversation.id) { mutableStateOf(conversation.messageNodes) }
    LaunchedEffect(conversation.id, richTextScrollInProgress) {
        if (richTextScrollInProgress) return@LaunchedEffect
        snapshotFlow { MessageNodeListIdentity(conversationUpdated.messageNodes) }
            .distinctUntilChanged()
            .collect { displayedMessageNodes = it.nodes }
    }
    val density = LocalDensity.current
    val activity = LocalActivity.current as? me.rerere.rikkahub.RouteActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentDisplaySetting by rememberUpdatedState(settings.displaySetting)
    val previewReturn = LocalChatPreviewReturn.current
    val allowAutomaticScroll = previewReturn?.anchor == null && previewReturn?.restoring != true &&
        !me.rerere.rikkahub.ui.components.webview.LocalChatWebPreviewVisible.current
    val allowAutomaticScrollUpdated by rememberUpdatedState(allowAutomaticScroll)
    val streamingScrollGate = remember(state, conversation.id) { StreamingScrollGate() }
    LaunchedEffect(state, streamingScrollGate) {
        state.interactionSource.interactions.collect { interaction ->
            if (interaction is androidx.compose.foundation.interaction.DragInteraction.Start) {
                streamingScrollGate.onUserScroll()
            }
        }
    }
    LaunchedEffect(state, streamingScrollGate) {
        snapshotFlow { state.isScrollInProgress to state.canScrollForward }
            .collect { (scrolling, canScrollForward) ->
                if (!scrolling) streamingScrollGate.onScrollSettled(atBottom = !canScrollForward)
            }
    }

    DisposableEffect(activity, lifecycleOwner, state, scope) {
        val listener: (Boolean) -> Boolean = { isVolumeUp ->
            if (currentDisplaySetting.enableVolumeKeyScroll && allowAutomaticScrollUpdated &&
                lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            ) {
                val layout = state.layoutInfo
                val scrollAmount = (layout.viewportSize.height - layout.afterContentPadding).coerceAtLeast(0) *
                    currentDisplaySetting.volumeKeyScrollRatio
                scope.launch { state.scrollBy(if (isVolumeUp) -scrollAmount else scrollAmount) }
                true
            } else false
        }
        activity?.volumeKeyListeners?.add(listener)
        onDispose {
            activity?.volumeKeyListeners?.remove(listener)
        }
    }

    // 聊天选择
    val selectedItems = remember { mutableStateListOf<Uuid>() }
    var selecting by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }

    // 自动跟随键盘滚动
    ImeLazyListAutoScroller(lazyListState = state, enabled = allowAutomaticScroll)

    // 对话大小警告对话框
    val sizeInfo = rememberConversationSizeInfo(conversation.copy(messageNodes = displayedMessageNodes))
    var showSizeWarningDialog by rememberSaveable(conversation.id) { mutableStateOf(true) }
    if (sizeInfo.showWarning && showSizeWarningDialog) {
        ConversationSizeWarningDialog(
            sizeInfo = sizeInfo,
            onDismiss = { showSizeWarningDialog = false }
        )
    }

    val assistant = remember(settings.assistants, conversation.assistantId) {
        settings.getAssistantById(conversation.assistantId)
    }
    val assistantUpdated by rememberUpdatedState(assistant)
    val modelById = remember(settings.providers) {
        settings.providers
            .flatMap { it.models }
            .associateBy { it.id }
    }
    val lastMessageIndex = displayedMessageNodes.lastIndex
    val captureProgress = LocalScrollCaptureInProgress.current
    val visibleConversation = conversation.copy(messageNodes = displayedMessageNodes)
    val hasCurrentSuggestions = remember(conversation.id, displayedMessageNodes, conversation.chatSuggestionItems, conversation.chatSuggestions, conversation.suggestionSession.target, conversation.memoryMode) {
        visibleConversation.currentChatSuggestions().isNotEmpty()
    }
    val showSuggestions = visibleConversation.suggestionConfig(settings).options.trigger != SuggestionTrigger.DISABLED &&
        !conversation.suggestionSession.paused && !conversation.suggestionSession.collapsed && !loading && !imageGenerationLoading && !captureProgress && !selecting &&
        visibleConversation.suggestionSourceMessage() != null &&
        (hasCurrentSuggestions || conversation.suggestionSession.info?.error != null || suggestionGenerationState != me.rerere.rikkahub.service.SuggestionGenerationState.IDLE)
    // The suggestion footer now reserves the composer inset itself. Do not count it twice.
    val messageOverlayPadding = remember(innerPadding, showSuggestions) {
        chatOverlayPadding(innerPadding, reserveComposer = !showSuggestions)
    }
    val messageContentPadding = remember(messageOverlayPadding) { chatMessagePadding(messageOverlayPadding) }
    val composerPadding = remember(innerPadding) { chatComposerPadding(innerPadding) }

    LaunchedEffect(state, conversation.id) {
        snapshotFlow {
            val messageCount = conversationUpdated.messageNodes.size
            val visibleItems = state.layoutInfo.visibleItemsInfo
            val firstVisibleMessage = visibleItems.firstOrNull {
                it.index in 0 until messageCount
            }?.index
            val lastVisibleMessage = visibleItems.lastOrNull {
                it.index in 0 until messageCount
            }?.index
            val visibleRange = if (firstVisibleMessage == null || lastVisibleMessage == null) {
                null
            } else {
                Triple(
                    firstVisibleMessage,
                    lastVisibleMessage,
                    messageCount,
                )
            }
            state.isScrollInProgress to visibleRange
        }
            .distinctUntilChanged()
            .collectLatest { (scrolling, visibleRange) ->
                if (scrolling) return@collectLatest
                if (visibleRange == null) return@collectLatest
                delay(HISTORY_PRELOAD_IDLE_DEBOUNCE_MS)
                if (state.isScrollInProgress) return@collectLatest
                val nodes = conversationUpdated.messageNodes
                val assistantSnapshot = assistantUpdated
                // Capture immutable UI state here; transforms and parsing belong to workers.
                kotlinx.coroutines.withContext(me.rerere.rikkahub.ui.components.richtext.RichTextParsingDispatcher) {
                    var remaining = HISTORY_PRELOAD_CHAR_BUDGET
                    val contents = historyPreloadIndices(
                        firstVisibleIndex = visibleRange.first,
                        lastVisibleIndex = visibleRange.second,
                        messageCount = visibleRange.third,
                    ).flatMap { index ->
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val message = nodes.getOrNull(index)?.currentMessage
                        val size = message?.streamingVisibleTextLength() ?: 0
                        if (size > remaining) emptyList() else {
                            remaining -= size
                            message?.markdownPreloadContents(assistantSnapshot).orEmpty()
                        }
                    }
                    preloadMarkdownContents(contents, HISTORY_PRELOAD_CHAR_BUDGET)
                }
            }
    }

    ChatSuggestionLayout(
        showSuggestions = showSuggestions,
        bottomPadding = composerPadding,
        suggestions = {
            ChatSuggestions(
                conversation = visibleConversation,
                settings = settings,
                generationState = suggestionGenerationState,
                actions = suggestionActions,
                onSuggestionAction = onSuggestionAction,
                onRefreshSuggestions = onRefreshSuggestions,
                onDismissSuggestions = onDismissSuggestions,
            )
        },
    ) {
        // 自动滚动到底部
        if (settings.displaySetting.enableAutoScroll) {
            LaunchedEffect(state, conversation.id) {
                snapshotFlow {
                    val nodes = conversationUpdated.messageNodes
                    val lastNode = nodes.lastOrNull()
                    StreamingOutputRevision(
                        messageCount = nodes.size,
                        lastMessageId = lastNode?.id,
                        lastMessagePartCount = lastNode?.currentMessage?.parts?.size ?: 0,
                        visibleTextLength = lastNode?.currentMessage?.streamingVisibleTextLength() ?: 0,
                    )
                }
                    .distinctUntilChanged()
                    .conflate()
                    .collect {
                        if (!allowAutomaticScrollUpdated || streamingScrollGate.browsing) return@collect
                        val layout = state.layoutInfo
                        val lastVisibleItem = layout.visibleItemsInfo.lastOrNull() ?: return@collect
                        val bottomInsetPx = with(density) {
                            innerPadding.calculateBottomPadding().roundToPx()
                        }
                        val followOutput = shouldFollowStreamingOutput(
                            loading = loadingState,
                            isScrollInProgress = state.isScrollInProgress,
                            lastVisibleItemIndex = lastVisibleItem.index,
                            totalItemCount = layout.totalItemsCount,
                            lastVisibleItemEndPx = lastVisibleItem.offset + lastVisibleItem.size,
                            viewportEndPx = layout.viewportEndOffset,
                            bottomInsetPx = bottomInsetPx,
                            tolerancePx = with(density) { 96.dp.roundToPx() },
                        )
                        if (!followOutput) return@collect
                        val interactionVersion = streamingScrollGate.interactionVersion
                        val originalIndex = state.firstVisibleItemIndex
                        val originalOffset = state.firstVisibleItemScrollOffset
                        delay(STREAMING_SCROLL_INTERVAL_MS)
                        if (!loadingState || state.isScrollInProgress || !allowAutomaticScrollUpdated) return@collect
                        if (!streamingScrollGate.allowsPending(interactionVersion, originalIndex, originalOffset,
                                state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)) return@collect
                        val updatedLayout = state.layoutInfo
                        val updatedLastItem = updatedLayout.visibleItemsInfo.lastOrNull() ?: return@collect
                        if (!shouldFollowStreamingOutput(loadingState, state.isScrollInProgress,
                                updatedLastItem.index, updatedLayout.totalItemsCount,
                                updatedLastItem.offset + updatedLastItem.size, updatedLayout.viewportEndOffset,
                                bottomInsetPx, with(density) { 96.dp.roundToPx() })) return@collect
                        val overflowPx = streamingBottomOverflowPx(
                            lastVisibleItemEndPx = updatedLastItem.offset + updatedLastItem.size,
                            viewportEndPx = updatedLayout.viewportEndOffset,
                            bottomInsetPx = bottomInsetPx,
                        )
                        if (overflowPx > 0) state.scrollBy(overflowPx.toFloat())
                    }
            }
        }

        // 判断最近是否滚动
        LaunchedEffect(state.isScrollInProgress) {
            if (state.isScrollInProgress) {
                isRecentScroll = true
                delay(1500)
                isRecentScroll = false
            } else {
                delay(1500)
                isRecentScroll = false
            }
        }

        ChatFontProvider(displaySetting = settings.displaySetting) {
            LazyColumn(
                state = state,
                // Scroll under floating controls, while keeping the first item
                // below their measured safe-area inset at the start of the list.
                contentPadding = messageContentPadding,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = hazeState),
            ) {
            if (
                displayedMessageNodes.isEmpty() &&
                !loading &&
                !imageGenerationLoading &&
                !captureProgress &&
                settings.displaySetting.showInspirationCards
            ) {
                item(key = "InspirationStarterCards") {
                    InspirationStarterCards(
                        modifier = Modifier
                            .fillParentMaxWidth(),
                        onSelect = onInspirationSelected,
                        conversationId = conversation.id,
                        assistantId = conversation.assistantId,
                        settings = settings,
                    )
                }
            }

            itemsIndexed(
                items = displayedMessageNodes,
                key = { index, item -> item.id },
                contentType = { _, _ -> "ChatMessage" },
            ) { index, node ->
                Column {
                    ListSelectableItem(
                        key = node.id,
                        onSelectChange = {
                            if (!selectedItems.contains(node.id)) {
                                selectedItems.add(node.id)
                            } else {
                                selectedItems.remove(node.id)
                            }
                        },
                        selectedKeys = selectedItems,
                        enabled = selecting,
                    ) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            me.rerere.rikkahub.ui.components.richtext.LocalRichTextLayoutReadiness provides
                                previewReturn?.takeIf { it.anchor?.key == node.id.toString() }?.layoutReadiness,
                            me.rerere.rikkahub.ui.components.richtext.LocalRichTextScrollInProgress provides
                                richTextScrollInProgress,
                        ) {
                        ChatMessage(
                            node = node,
                            model = node.currentMessage.modelId?.let(modelById::get),
                            assistant = assistant,
                            hazeState = hazeState,
                            loading = loading && index == lastMessageIndex,
                            onRegenerate = {
                                onRegenerate(node.currentMessage)
                            },
                            onContinue = if (
                                index == lastMessageIndex &&
                                node.currentMessage.canContinueInterruptedResponse()
                            ) {
                                { onContinue(node.currentMessage) }
                            } else {
                                null
                            },
                            onEdit = {
                                onEdit(node.currentMessage)
                            },
                            onFork = {
                                onForkMessage(node.currentMessage)
                            },
                            forkEnabled = !loading && forkingMessageId == null,
                            forkInProgress = forkingMessageId == node.currentMessage.id,
                            onDelete = {
                                onDelete(node.currentMessage)
                            },
                            onShare = {
                                selecting = true  // 使用 CoroutineScope 延迟状态更新
                                selectedItems.clear()
                                selectedItems.addAll(displayedMessageNodes.map { it.id }
                                    .subList(0, displayedMessageNodes.indexOf(node) + 1))
                            },
                            onUpdate = {
                                onUpdateMessage(it)
                            },
                            isFavorite = node.isFavorite,
                            onToggleFavorite = {
                                onToggleFavorite?.invoke(node)
                            },
                            onTranslate = onTranslate,
                            onClearTranslation = onClearTranslation,
                            onToolApproval = onToolApproval,
                            onToolAnswer = onToolAnswer,
                            onToolCancel = onToolCancel,
                            lastMessage = index == lastMessageIndex,
                        )
                        }
                    }
                }
            }

            if (imageGenerationLoading) {
                item(ImageGenerationLoadingKey, contentType = "ImageGenerationSkeleton") {
                    me.rerere.rikkahub.ui.components.message.ImageGenerationSkeleton()
                }
            }

            if (!loading && !imageGenerationLoading &&
                assistant?.allowConversationSystemPrompt == true &&
                onConversationSystemPromptChange != null
            ) {
                item(key = "ConversationSystemPrompt") {
                    ConversationSystemPromptButton(
                        customSystemPrompt = conversation.customSystemPrompt,
                        onSystemPromptChange = onConversationSystemPromptChange,
                    )
                }
            }

            if (loading) {
                item(LoadingIndicatorKey) {
                    ChatGenerationStatus(processingStatus = processingStatus)
                }
            }

            // 为了能正确滚动到这
            item(ScrollBottomKey) {
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                )
            }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(messageOverlayPadding),
        ) {
            // 错误消息卡片
            ErrorCardsDisplay(
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(5f)
            )

            // 完成选择
            AnimatedVisibility(
                visible = selecting,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = -(48).dp),
                enter = slideInVertically(
                    initialOffsetY = { it * 2 },
                ),
                exit = slideOutVertically(
                    targetOffsetY = { it * 2 },
                ),
            ) {
                HorizontalFloatingToolbar(
                    expanded = true,
                ) {
                    Tooltip(
                        tooltip = {
                            Text(stringResource(R.string.clear_selection))
                        }
                    ) {
                        IconButton(
                            onClick = {
                                selecting = false
                                selectedItems.clear()
                            }
                        ) {
                            Icon(HugeIcons.Cancel01, null)
                        }
                    }
                    Tooltip(
                        tooltip = {
                            Text(stringResource(R.string.select_all))
                        }
                    ) {
                        IconButton(
                            onClick = {
                                if (selectedItems.isNotEmpty()) {
                                    selectedItems.clear()
                                } else {
                                    selectedItems.addAll(displayedMessageNodes.map { it.id })
                                }
                            }
                        ) {
                            Icon(HugeIcons.CursorPointer01, null)
                        }
                    }
                    Tooltip(
                        tooltip = {
                            Text(stringResource(R.string.confirm))
                        }
                    ) {
                        FilledIconButton(
                            onClick = {
                                selecting = false
                                val messages = conversation.messageNodes.filter { it.id in selectedItems }
                                if (messages.isNotEmpty()) {
                                    showExportSheet = true
                                }
                            }
                        ) {
                            Icon(HugeIcons.Tick01, null)
                        }
                    }
                }
            }

            // 导出对话框
            ChatExportSheet(
                visible = showExportSheet,
                onDismissRequest = {
                    showExportSheet = false
                    selectedItems.clear()
                },
                conversation = conversation,
                selectedMessages = conversation.messageNodes.filter { it.id in selectedItems }
                    .map { it.currentMessage }
            )

            // 消息快速跳转
            MessageJumper(
                show = isRecentScroll && !state.isScrollInProgress && settings.displaySetting.showMessageJumper && !captureProgress,
                onLeft = settings.displaySetting.messageJumperOnLeft,
                scope = scope,
                state = state
            )

        }
    }
}

/**
 * 提取包含搜索词的文本片段，确保匹配词在开头可见
 */
private fun extractMatchingSnippet(
    text: String,
    query: String
): String {
    if (query.isBlank()) {
        return text
    }

    val matchIndex = text.indexOf(query, ignoreCase = true)
    if (matchIndex == -1) {
        return text
    }

    // 直接从匹配词开始显示，确保匹配词在最前面
    val snippet = text.substring(matchIndex)

    // 只在前面有内容时添加省略号
    return if (matchIndex > 0) {
        "...$snippet"
    } else {
        snippet
    }
}

private fun buildHighlightedText(
    text: String,
    query: String,
    highlightColor: Color,
    highlightForeground: Color,
): AnnotatedString {
    if (query.isBlank()) {
        return AnnotatedString(text)
    }

    return buildAnnotatedString {
        var startIndex = 0
        var index = text.indexOf(query, startIndex, ignoreCase = true)

        while (index >= 0) {
            // 添加高亮前的文本
            append(text.substring(startIndex, index))

            // 添加高亮文本
            withStyle(
                style = SpanStyle(
                    background = highlightColor,
                    color = highlightForeground
                )
            ) {
                append(text.substring(index, index + query.length))
            }

            startIndex = index + query.length
            index = text.indexOf(query, startIndex, ignoreCase = true)
        }

        // 添加剩余文本
        if (startIndex < text.length) {
            append(text.substring(startIndex))
        }
    }
}

@Composable
private fun ChatListPreview(
    innerPadding: PaddingValues,
    conversation: Conversation,
    settings: Settings,
    hazeState: HazeState,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onJumpToMessage: (Int) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }

    // 过滤消息，同时保留原始 index 避免后续 O(n) indexOf 查找
    val filteredMessages = remember(conversation.messageNodes, searchQuery) {
        if (searchQuery.isBlank()) {
            conversation.messageNodes.mapIndexed { index, node -> index to node }
        } else {
            conversation.messageNodes.mapIndexed { index, node -> index to node }
                .filter { (_, node) -> node.currentMessage.toText().contains(searchQuery, ignoreCase = true) }
        }
    }

    Column(
        modifier = Modifier
            .padding(top = innerPadding.calculateTopPadding())
            .fillMaxSize()
            .hazeSource(state = hazeState),
    ) {
        // 搜索框
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text(stringResource(R.string.history_page_search)) },
            leadingIcon = {
                Icon(
                    imageVector = HugeIcons.Search01,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = HugeIcons.Cancel01,
                            contentDescription = "Clear",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            maxLines = 1,
        )

        // 消息预览
        LazyColumn(
            contentPadding = PaddingValues(16.dp) + PaddingValues(bottom = 32.dp + innerPadding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            itemsIndexed(
                items = filteredMessages,
                key = { index, item -> item.second.id },
            ) { _, (originalIndex, node) ->
                val message = node.currentMessage
                val isUser = message.role == me.rerere.ai.core.MessageRole.USER
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (!isUser) Modifier.padding(end = 24.dp) else Modifier
                        ),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable {
                                    onJumpToMessage(originalIndex)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val highlightColor = MaterialTheme.colorScheme.tertiaryContainer
                            val messageContainer = if (isUser) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.secondaryContainer
                            val highlightForeground = me.rerere.rikkahub.ui.components.message.readableSearchHighlightForeground(
                                highlight = highlightColor,
                                underlays = listOf(messageContainer),
                                preferredForeground = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            val highlightedText = remember(searchQuery, message, highlightColor, highlightForeground) {
                                val fullText = message.toText().trim().ifBlank { "[...]" }
                                val messageText = extractMatchingSnippet(
                                    text = fullText,
                                    query = searchQuery
                                )
                                buildHighlightedText(
                                    text = messageText,
                                    query = searchQuery,
                                    highlightColor = highlightColor,
                                    highlightForeground = highlightForeground,
                                )
                            }
                            Text(
                                text = highlightedText,
                                style = MaterialTheme.typography.bodyMedium,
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

@Composable
private fun BoxScope.MessageJumper(
    show: Boolean,
    onLeft: Boolean,
    scope: CoroutineScope,
    state: LazyListState
) {
    AnimatedVisibility(
        visible = show,
        modifier = Modifier.align(if (onLeft) Alignment.CenterStart else Alignment.CenterEnd),
        enter = slideInHorizontally(
            initialOffsetX = { if (onLeft) -it * 2 else it * 2 },
        ),
        exit = slideOutHorizontally(
            targetOffsetX = { if (onLeft) -it * 2 else it * 2 },
        )
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = {
                    scope.launch {
                        state.scrollToItem(0)
                    }
                },
                shape = CircleShape,
                tonalElevation = 4.dp,
                color = MaterialTheme.colorScheme.surfaceColorAtElevation(
                    4.dp
                ).copy(alpha = 0.65f)
            ) {
                Icon(
                    imageVector = HugeIcons.ArrowUpDouble,
                    contentDescription = stringResource(R.string.prompt_page_position_top_of_chat),
                    modifier = Modifier
                        .padding(12.dp)
                )
            }
            Surface(
                onClick = {
                    scope.launch {
                        state.animateScrollToItem(
                            (state.firstVisibleItemIndex - 1).fastCoerceAtLeast(
                                0
                            )
                        )
                    }
                },
                shape = CircleShape,
                tonalElevation = 4.dp,
                color = MaterialTheme.colorScheme.surfaceColorAtElevation(
                    4.dp
                ).copy(alpha = 0.65f)
            ) {
                Icon(
                    imageVector = HugeIcons.ArrowUp01,
                    contentDescription = stringResource(R.string.prompt_page_position_top_of_chat),
                    modifier = Modifier
                        .padding(12.dp)
                )
            }
            Surface(
                onClick = {
                    scope.launch {
                        state.animateScrollToItem(state.firstVisibleItemIndex + 1)
                    }
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceColorAtElevation(
                    4.dp
                ).copy(alpha = 0.65f)
            ) {
                Icon(
                    imageVector = HugeIcons.ArrowDown01,
                    contentDescription = stringResource(R.string.chat_page_scroll_to_bottom),
                    modifier = Modifier
                        .padding(12.dp)
                )
            }
            Surface(
                onClick = {
                    scope.launch {
                        state.scrollToItem(state.layoutInfo.totalItemsCount - 1)
                    }
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceColorAtElevation(
                    4.dp
                ).copy(alpha = 0.65f),
            ) {
                Icon(
                    imageVector = HugeIcons.ArrowDownDouble,
                    contentDescription = stringResource(R.string.chat_page_scroll_to_bottom),
                    modifier = Modifier
                        .padding(12.dp)
                )
            }
        }
    }
}
