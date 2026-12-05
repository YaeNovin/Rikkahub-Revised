package me.rerere.rikkahub.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.CustomBody
import me.rerere.ai.provider.CustomHeader
import me.rerere.ai.provider.ClaudeGenerationOptions
import me.rerere.ai.provider.DeepSeekGenerationOptions
import me.rerere.ai.provider.GeminiGenerationOptions
import me.rerere.ai.provider.GrokGenerationOptions
import me.rerere.ai.provider.OpenAIGenerationOptions
import me.rerere.ai.provider.QwenGenerationOptions
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.core.ReasoningLevel
import me.rerere.rikkahub.data.ai.context.DEFAULT_ROLLING_CONTEXT_THRESHOLD_TOKENS
import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.utils.SimpleCache
import java.util.concurrent.TimeUnit
import kotlin.uuid.Uuid

@Serializable
data class Assistant(
    val id: Uuid = Uuid.random(),
    val chatModelId: Uuid? = null, // 如果为null, 使用全局默认模型
    val name: String = "",
    val avatar: Avatar = Avatar.Dummy,
    val useAssistantAvatar: Boolean = false, // 使用助手头像替代模型头像
    val tags: List<Uuid> = emptyList(),
    val systemPrompt: String = "",
    val temperature: Float? = null,
    val topP: Float? = null,
    val enableRollingContextCompression: Boolean = true,
    val rollingContextCompressionThresholdTokens: Int = DEFAULT_ROLLING_CONTEXT_THRESHOLD_TOKENS,
    val streamOutput: Boolean = true,
    val enableMemory: Boolean = false,
    val enableMemoryRag: Boolean = false,
    val enableEpisodicMemory: Boolean = false,
    val useGlobalMemory: Boolean = false, // 使用全局共享记忆而非助手隔离记忆
    val enableRecentChatsReference: Boolean = false,
    val messageTemplate: String = "{{ message }}",
    val presetMessages: List<UIMessage> = emptyList(),
    val quickMessageIds: Set<Uuid> = emptySet(),
    val quickMessageGroups: List<QuickMessageGroup> = emptyList(),
    val suggestionSettings: ChatSuggestionConfig? = null,
    val inspirationSettings: InspirationSettings? = null,
    val suggestionFeedback: List<SuggestionFeedback> = emptyList(),
    val regexes: List<AssistantRegex> = emptyList(),
    val reasoningLevel: ReasoningLevel = ReasoningLevel.AUTO,
    val maxTokens: Int? = null,
    val openAIOptions: OpenAIGenerationOptions = OpenAIGenerationOptions(),
    val grokOptions: GrokGenerationOptions = GrokGenerationOptions(),
    val qwenOptions: QwenGenerationOptions = QwenGenerationOptions(),
    val deepSeekOptions: DeepSeekGenerationOptions = DeepSeekGenerationOptions(),
    val geminiOptions: GeminiGenerationOptions = GeminiGenerationOptions(),
    val claudeOptions: ClaudeGenerationOptions = ClaudeGenerationOptions(),
    val miniMaxOptions: me.rerere.ai.provider.MiniMaxGenerationOptions = me.rerere.ai.provider.MiniMaxGenerationOptions(),
    val hunyuanOptions: me.rerere.ai.provider.HunyuanGenerationOptions = me.rerere.ai.provider.HunyuanGenerationOptions(),
    val customHeaders: List<CustomHeader> = emptyList(),
    val customBodies: List<CustomBody> = emptyList(),
    val mcpServers: Set<Uuid> = emptySet(),
    val localTools: List<LocalToolOption> = listOf(LocalToolOption.TimeInfo),
    val creativeTextTools: CreativeTextToolSettings = CreativeTextToolSettings(),
    val entertainmentTools: EntertainmentToolSettings = EntertainmentToolSettings(),
    val enableWebSearch: Boolean = false, // 网络搜索开关(每个助手独立)
    val enableImageGenerationTool: Boolean = false,
    /** Explicit user opt-in; the model can invoke, but cannot choose request parameters. */
    val autoApproveImageGeneration: Boolean = false,
    val workspaceId: Uuid? = null,
    val background: String? = null, // 聊天页背景图地址(本地文件 URI 或网络 URL), 为 null 时无背景
    val backgroundOpacity: Float = 1.0f, // 背景图不透明度(0~1)
    val backgroundBlurRadius: Float = 0f, // 背景图高斯模糊半径(dp), 0 表示关闭
    val useGradientBackground: Boolean = false, // 开启后聊天页使用动态渐变背景
    val gradientBackgroundAnimation: Boolean = true,
    val gradientBackgroundSpeed: Float = 1f,
    val gradientBackgroundFollowTheme: Boolean = false,
    val gradientBackgroundPreset: GradientBackgroundPreset = GradientBackgroundPreset.CLASSIC,
    /** Optional custom colors. Empty lists keep using the selected preset. */
    val gradientBackgroundCustomColors: GradientBackgroundCustomColors = GradientBackgroundCustomColors(),
    val gradientBackgroundIntensity: Float = 1f,
    val gradientBackgroundMotionScale: Float = 1f,
    val gradientBackgroundBlobCount: Int = 4,
    val gradientBackgroundSoftness: Float = 1f,
    /** Base gradient direction in degrees; 0 is top-to-bottom, positive values rotate clockwise. */
    val gradientBackgroundAngle: Float = 0f,
    /** Optional edge darkening that keeps the center readable. */
    val gradientBackgroundVignette: Float = 0f,
    val modeInjectionIds: Set<Uuid> = emptySet(),      // 关联的模式注入 ID
    val lorebookIds: Set<Uuid> = emptySet(),            // 关联的 Lorebook ID
    val useGlobalLorebooks: Boolean = true,
    val usePersonaLorebooks: Boolean = true,
    val lorebookCharacterFields: Map<String, String> = emptyMap(),
    val enabledSkills: Set<String> = emptySet(),        // 启用的 skill 名称列表
    val enableTimeReminder: Boolean = false,            // 时间间隔提醒注入
    val allowConversationSystemPrompt: Boolean = false, // 允许对话单独重写 system prompt
    val allowConversationPromptInjection: Boolean = false, // 允许对话单独绑定提示词注入
    val knowledgeBaseIds: Set<Uuid> = emptySet(),
)

@Serializable
enum class GradientBackgroundPreset {
    /** Serialized as gemini to preserve existing assistant settings. */
    @SerialName("gemini")
    CLASSIC,

    @SerialName("aurora")
    AURORA,

    @SerialName("sunset")
    SUNSET,

    @SerialName("monochrome")
    MONOCHROME,
}

/**
 * User-defined gradient colors stored as opaque ARGB values. The first five
 * colors replace the base gradient stops; the next four replace animated blobs.
 * Missing entries fall back to the selected preset, keeping older settings
 * compatible while allowing every visible color to be edited.
 */
@Serializable
data class GradientBackgroundCustomColors(
    val baseColors: List<Long> = emptyList(),
    val blobColors: List<Long> = emptyList(),
)

@Serializable
data class QuickMessage(
    val id: Uuid = Uuid.random(),
    val title: String = "",
    val content: String = "",
    val category: String = "",
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    val useCount: Long = 0,
    val lastUsedAt: Long = 0,
)

@Serializable
data class QuickMessageGroup(
    val id: Uuid = Uuid.random(),
    val name: String = "",
    val quickMessageIds: Set<Uuid> = emptySet(),
)

fun Assistant.withQuickMessageIds(ids: Set<Uuid>): Assistant = copy(
    quickMessageIds = ids,
    quickMessageGroups = quickMessageGroups.map { group ->
        group.copy(quickMessageIds = group.quickMessageIds.intersect(ids))
    },
)

@Serializable
enum class MemoryType {
    @SerialName("fact")
    FACT,

    @SerialName("episodic")
    EPISODIC,
    ;

    companion object {
        fun fromWireName(value: String?): MemoryType = when (value?.lowercase()) {
            "episodic" -> EPISODIC
            else -> FACT
        }
    }
}

@Serializable
data class AssistantMemory(
    val id: Int,
    val content: String = "",
    val type: MemoryType = MemoryType.FACT,
    val createdAt: Long = 0L,
    val sourceConversationId: String? = null,
    val lifecycleState: MemoryLifecycleState = MemoryLifecycleState.ACTIVE,
    val lifecycleUpdatedAt: Long = 0L,
    val supersededByMemoryId: Int? = null,
    val uid: String = "",
    val revision: Long = 1,
    val contentHash: String = "",
    val scopeType: MemoryScopeType? = null,
    val scopeId: String? = null,
    val supersededByUid: String? = null,
    val createdByRunId: String? = null,
)

@Serializable
enum class AssistantAffectScope {
    USER,
    ASSISTANT,
}

@Serializable
data class AssistantRegex(
    val id: Uuid,
    val name: String = "",
    val enabled: Boolean = true,
    val findRegex: String = "", // 正则表达式
    val replaceString: String = "", // 替换字符串
    val affectingScope: Set<AssistantAffectScope> = setOf(AssistantAffectScope.ASSISTANT),
    val visualOnly: Boolean = false, // 是否仅在视觉上影响
)

// 流式输出时每个chunk都会调用replaceRegexes，正则必须缓存编译结果，
// 否则长回复期间会重复编译上万次；编译失败也缓存，避免反复构造异常
private val regexCache = SimpleCache.builder<String, Result<Regex>>()
    .expireAfterWrite(10, TimeUnit.MINUTES)
    .build()

private fun compileRegexCached(pattern: String): Regex? {
    regexCache.getIfPresent(pattern)?.let { return it.getOrNull() }
    // Invalid user-authored expressions are expected input. Cache the failure
    // without printing a stack trace on every streamed response chunk.
    val result = runCatching { Regex(pattern) }
    regexCache.put(pattern, result)
    return result.getOrNull()
}

private data class VisualRegexKey(val text: String, val rules: List<AssistantRegex>, val scope: AssistantAffectScope)
private val visualRegexResults = LinkedHashMap<VisualRegexKey, String>(32, .75f, true)

fun String.replaceRegexes(
    assistant: Assistant?,
    scope: AssistantAffectScope,
    visual: Boolean = false
): String {
    if (assistant == null) return this
    if (assistant.regexes.isEmpty()) return this
    val cacheKey = if (visual && length <= 256 * 1024) VisualRegexKey(this, assistant.regexes, scope) else null
    cacheKey?.let { synchronized(visualRegexResults) { visualRegexResults[it] } }?.let { return it }
    val result = assistant.regexes.fold(this) { acc, regex ->
        if (regex.enabled && regex.visualOnly == visual && regex.affectingScope.contains(scope)) {
            val compiled = compileRegexCached(regex.findRegex) ?: return@fold acc
            try {
                acc.replace(
                    regex = compiled,
                    replacement = regex.replaceString,
                )
            } catch (_: RuntimeException) {
                // 替换字符串可能引用不存在的分组，失败时返回原字符串
                acc
            }
        } else {
            acc
        }
    }
    if (cacheKey != null && result.length <= 256 * 1024) synchronized(visualRegexResults) {
        visualRegexResults[cacheKey] = result
        var chars = visualRegexResults.entries.sumOf { it.key.text.length + it.value.length }
        while (visualRegexResults.size > 48 || chars > 1024 * 1024) {
            val oldest = visualRegexResults.entries.first()
            chars -= oldest.key.text.length + oldest.value.length
            visualRegexResults.remove(oldest.key)
        }
    }
    return result
}

/**
 * 注入位置
 */
@Serializable
enum class InjectionPosition {
    @SerialName("before_system_prompt")
    BEFORE_SYSTEM_PROMPT,   // 系统提示词之前

    @SerialName("after_system_prompt")
    AFTER_SYSTEM_PROMPT,    // 系统提示词之后（最常用）

    @SerialName("top_of_chat")
    TOP_OF_CHAT,            // 对话最开头（第一条用户消息之前）

    @SerialName("bottom_of_chat")
    BOTTOM_OF_CHAT,         // 最新消息之前（当前用户输入之前）

    @SerialName("at_depth")
    AT_DEPTH,               // 在指定深度位置插入（从最新消息往前数）

    @SerialName("outlet")
    OUTLET,                 // 由 {{outlet::Name}} 宏显式拉取
}

/**
 * 提示词注入
 *
 * - ModeInjection: 基于模式开关的注入（如学习模式）
 * - RegexInjection: 基于正则匹配的注入（Lorebook）
 */
@Serializable
sealed class PromptInjection {
    abstract val id: Uuid
    abstract val name: String
    abstract val enabled: Boolean
    abstract val priority: Int
    abstract val position: InjectionPosition
    abstract val content: String
    abstract val injectDepth: Int  // 当 position 为 AT_DEPTH 时使用，表示从最新消息往前数的位置
    abstract val role: MessageRole  // 注入角色：USER 或 ASSISTANT

    /**
     * 模式注入 - 基于开关状态触发
     */
    @Serializable
    @SerialName("mode")
    data class ModeInjection(
        override val id: Uuid = Uuid.random(),
        override val name: String = "",
        override val enabled: Boolean = true,
        override val priority: Int = 0,
        override val position: InjectionPosition = InjectionPosition.AFTER_SYSTEM_PROMPT,
        override val content: String = "",
        override val injectDepth: Int = 4,
        override val role: MessageRole = MessageRole.USER,
        val exclusiveGroup: String = "",
    ) : PromptInjection()

    /**
     * 正则注入 - 基于内容匹配触发（世界书）
     */
    @Serializable
    @SerialName("regex")
    data class RegexInjection(
        override val id: Uuid = Uuid.random(),
        override val name: String = "",
        override val enabled: Boolean = true,
        override val priority: Int = 0,
        override val position: InjectionPosition = InjectionPosition.AFTER_SYSTEM_PROMPT,
        override val content: String = "",
        override val injectDepth: Int = 4,
        override val role: MessageRole = MessageRole.USER,
        val keywords: List<String> = emptyList(),  // 触发关键词
        val useRegex: Boolean = false,             // 是否使用正则匹配
        val caseSensitive: Boolean = false,        // 大小写敏感
        val scanDepth: Int = 4,                    // 扫描最近N条消息
        val constantActive: Boolean = false,       // 常驻激活（无需匹配）
        val keywordExpression: String = "",
        val triggerProbability: Int = 100,
        val stickyTurns: Int = 1,
        val cooldownTurns: Int = 0,
        val settingKeys: List<String> = emptyList(),
        val category: String = "",
        val scanSource: LorebookScanSource = LorebookScanSource.ALL,
        val scanMode: LorebookScanMode = LorebookScanMode.CUSTOM,
        val exclusiveGroup: String = "",
        /** All SillyTavern inclusion groups; exclusiveGroup remains the legacy first-group alias. */
        val inclusionGroups: List<String> = emptyList(),
        val selectionWeight: Int = 0,
        val groupOverride: Boolean = false,
        // Null preserves the ordering of existing native books. Imported order is ascending.
        val insertionOrder: Int? = null,
        val timingUnit: LorebookTimingUnit = LorebookTimingUnit.USER_TURNS,
        val delayMessages: Int = 0,
        val matchWholeWords: Boolean = false,
        val sourceFormat: LorebookSourceFormat = LorebookSourceFormat.NATIVE,
        val sourceData: kotlinx.serialization.json.JsonObject? = null,
        val unsupportedPosition: String? = null,
        /** SillyTavern recursion flags. The evaluator rescans selected content when enabled on the book. */
        val preventRecursion: Boolean = false,
        val excludeRecursion: Boolean = false,
        /** Only eligible during a recursive scan, matching SillyTavern delayUntilRecursion. */
        val delayUntilRecursion: Boolean = false,
        /** Recursive activation level. Zero means any recursive level. */
        val recursionLevel: Int = 0,
        /** SillyTavern group-scoring override. */
        val useGroupScoring: Boolean = false,
        /** Source outlet name. When outlets are unavailable, the evaluator uses the mapped position. */
        val outletName: String = "",
        /** SillyTavern generation-type filters; empty means all generation types. */
        val generationTriggers: Set<LorebookGenerationTrigger> = emptySet(),
        /** Character name filter. Empty means all characters. */
        val characterFilter: List<String> = emptyList(),
        val characterFilterExclude: Boolean = false,
        /** SillyTavern Prioritize Inclusion (highest order wins before weights). */
        val prioritizeInclusion: Boolean = false,
        /** Include this entry even when the book/token budget is exhausted. */
        val ignoreBudget: Boolean = false,
        val characterFilterTags: List<String> = emptyList(),
        val vectorized: Boolean = false,
        val additionalMatchingSources: Set<String> = emptySet(),
        @kotlinx.serialization.Transient val lorebookSourceRank: Int = 0,
    ) : PromptInjection()
}

@Serializable
enum class LorebookOverflowStrategy {
    DROP_LOW_PRIORITY,
    TRUNCATE_LAST,
    SKIP_BOOK,
}

/**
 * Lorebook - 组织管理多个 RegexInjection
 */
@Serializable
data class Lorebook(
    val id: Uuid = Uuid.random(),
    val name: String = "",
    val description: String = "",
    val enabled: Boolean = true,
    val entries: List<PromptInjection.RegexInjection> = emptyList(),
    val tokenBudget: Int = 0,
    val overflowStrategy: LorebookOverflowStrategy = LorebookOverflowStrategy.DROP_LOW_PRIORITY,
    val revisions: List<LorebookRevision> = emptyList(),
    val importWarnings: List<String> = emptyList(),
    val defaultScanDepth: Int = 4,
    val sourceFormat: LorebookSourceFormat = LorebookSourceFormat.NATIVE,
    val sourceData: kotlinx.serialization.json.JsonObject? = null,
    /** SillyTavern book-level scanning controls. */
    val recursiveScanning: Boolean = false,
    val maxRecursionSteps: Int = 0,
    val minActivations: Int = 0,
    val maxScanDepth: Int = 0,
    val includeNames: Boolean = false,
    val useGroupScoring: Boolean = false,
    val defaultCaseSensitive: Boolean = false,
    val defaultMatchWholeWords: Boolean = false,
    val alertOnOverflow: Boolean = false,
    /** Runtime source scope used for deterministic Chat > Persona > Character > Global ordering. */
    val sourceScope: LorebookSourceScope = LorebookSourceScope.GLOBAL,
)

@Serializable
enum class LorebookSourceFormat { NATIVE, SILLY_TAVERN, CHARACTER_CARD_V2, CHARACTER_CARD_V3 }

@Serializable
enum class LorebookSourceScope { CHAT, PERSONA, CHARACTER, GLOBAL }

@Serializable
enum class LorebookTimingUnit { USER_TURNS, MESSAGES }

@Serializable
enum class LorebookGenerationTrigger { NORMAL, CONTINUE, IMPERSONATE, SWIPE, REGENERATE, QUIET }

@Serializable
enum class LorebookScanSource { ALL, USER, ASSISTANT, TEXT_ONLY }

@Serializable
enum class LorebookScanMode { CUSTOM, INHERIT, CURRENT_INPUT, NONE }

@Serializable
data class LorebookRevision(
    val savedAt: Long,
    val name: String,
    val description: String,
    val enabled: Boolean,
    val entries: List<PromptInjection.RegexInjection>,
    val tokenBudget: Int,
    val overflowStrategy: LorebookOverflowStrategy,
    val defaultScanDepth: Int = 4,
    val sourceFormat: LorebookSourceFormat = LorebookSourceFormat.NATIVE,
    val sourceData: kotlinx.serialization.json.JsonObject? = null,
    val recursiveScanning: Boolean = false,
    val maxRecursionSteps: Int = 0,
    val minActivations: Int = 0,
    val maxScanDepth: Int = 0,
    val includeNames: Boolean = false,
    val useGroupScoring: Boolean = false,
    val defaultCaseSensitive: Boolean = false,
    val defaultMatchWholeWords: Boolean = false,
    val alertOnOverflow: Boolean = false,
    val sourceScope: LorebookSourceScope = LorebookSourceScope.GLOBAL,
)

/**
 * 检查 RegexInjection 是否被触发
 *
 * @param context 要扫描的上下文文本
 * @return 是否触发
 */
fun PromptInjection.RegexInjection.isTriggered(context: String): Boolean {
    if (!enabled || unsupportedPosition != null) return false
    return evaluateKeywords(context).matched
}

/**
 * 从消息列表中提取用于匹配的上下文文本
 *
 * @param messages 消息列表
 * @param scanDepth 扫描深度（最近N条消息）
 * @return 拼接的文本内容
 */
fun extractContextForMatching(
    messages: List<UIMessage>,
    scanDepth: Int
): String {
    if (scanDepth == 0) return ""
    return messages
        .takeLast(scanDepth.coerceIn(1, 1000))
        .joinToString("\n") { it.toText() }
}

/**
 * 获取所有被触发的注入，按优先级排序
 *
 * @param injections 所有注入规则
 * @param context 上下文文本
 * @return 被触发的注入列表，按优先级降序排列
 */
fun getTriggeredInjections(
    injections: List<PromptInjection.RegexInjection>,
    context: String
): List<PromptInjection.RegexInjection> {
    return injections
        .filter { it.isTriggered(context) }
        .sortedByDescending { it.priority }
}
