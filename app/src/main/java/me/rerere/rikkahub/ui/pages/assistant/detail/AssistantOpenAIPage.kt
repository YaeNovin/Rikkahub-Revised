package me.rerere.rikkahub.ui.pages.assistant.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import me.rerere.rikkahub.ui.components.ui.LargeFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ai.provider.OpenAIGenerationOptions
import me.rerere.ai.provider.OpenAIParallelToolCalls
import me.rerere.ai.provider.OpenAIReasoningContext
import me.rerere.ai.provider.OpenAIReasoningMode
import me.rerere.ai.provider.OpenAIReasoningSummary
import me.rerere.ai.provider.OpenAIServiceTier
import me.rerere.ai.provider.OpenAITextVerbosity
import me.rerere.ai.provider.OpenAIToolChoice
import me.rerere.ai.provider.OpenAIResponseFormat
import me.rerere.ai.provider.VendorOptionalToggle
import me.rerere.ai.provider.isMiMo26
import me.rerere.ai.provider.officialChatVendor
import me.rerere.ai.provider.OfficialChatVendor
import me.rerere.ai.provider.providers.openai.supportedOpenAIResponseFormats
import me.rerere.ai.provider.providers.openai.supportsOpenAIUltrafastEndpoint
import me.rerere.ai.provider.ModelParameterFamily
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.providers.openai.resolveOpenAIModelParameterSupport
import me.rerere.ai.provider.resolveParameterFamily
import me.rerere.ai.provider.parameterModelId
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.FormItem
import me.rerere.rikkahub.ui.components.ui.Select
import me.rerere.rikkahub.ui.theme.CustomColors
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun AssistantOpenAIPage(id: String) {
    val vm: AssistantDetailVM = koinViewModel(parameters = { parametersOf(id) })
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()
    val model = providers.findModelById(assistant.chatModelId ?: settings.chatModelId)
    val provider = model?.findProvider(providers) as? ProviderSetting.OpenAI
    val support = resolveOpenAIModelParameterSupport(model?.parameterModelId().orEmpty())
    val enabled = model != null && provider != null &&
        model.resolveParameterFamily(provider) == ModelParameterFamily.OPENAI &&
        !support.retired
    val route = provider?.parameterRequestRouteForModel(model?.parameterModelId().orEmpty())
    val isResponses = route?.protocol == ParameterWireProtocol.OPENAI_RESPONSES
    val isOfficial = route?.endpoint == ParameterEndpoint.OPENAI
    val supportsToolCalling = !(
        isOfficial && !isResponses && support.requiresResponsesForToolCalling
    )
    val unavailableMessage = when {
        model == null -> stringResource(R.string.assistant_openai_unavailable_no_model)
        provider == null -> stringResource(R.string.assistant_openai_unavailable_protocol)
        support.retired -> stringResource(R.string.assistant_openai_unavailable_retired)
        else -> null
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (support.available) R.string.assistant_page_tab_openai
                            else R.string.assistant_page_tab_model_parameters
                        )
                    )
                },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.scaffoldContainerColor,
    ) { innerPadding ->
        AssistantOpenAIContent(
            innerPadding = innerPadding,
            assistant = assistant,
            enabled = enabled,
            isResponses = isResponses,
            isOfficial = isOfficial,
            supportsVerbosity = support.supportsVerbosity,
            supportsReasoningOptions = support.supportsReasoningOptions,
            supportsReasoningContext = support.supportsReasoningContext,
            supportsReasoningMode = support.supportsReasoningMode,
            supportsUltrafast = support.supportsUltrafast && isOfficial && provider?.baseUrl?.let(::supportsOpenAIUltrafastEndpoint) == true,
            supportsToolCalling = supportsToolCalling,
            route = route,
            unavailableMessage = unavailableMessage,
            onUpdate = vm::update,
            responseFormats = if (provider != null && model != null) supportedOpenAIResponseFormats(provider, model) else listOf(OpenAIResponseFormat.AUTO),
            mimo = model?.isMiMo26() == true && provider?.baseUrl?.let(::officialChatVendor) == OfficialChatVendor.MIMO,
            supportsServiceTier = route?.endpoint in setOf(ParameterEndpoint.OPENAI, ParameterEndpoint.THIRD_PARTY),
            supportsParallelTools = route?.endpoint != ParameterEndpoint.MIMO &&
                !(isResponses && route?.endpoint in setOf(ParameterEndpoint.KIMI, ParameterEndpoint.GLM)),
            supportsRequiredTools = route?.endpoint != ParameterEndpoint.MIMO &&
                !(isResponses && route?.endpoint == ParameterEndpoint.GLM),
            glmControls = route?.endpoint == ParameterEndpoint.GLM && !isResponses,
        )
    }
}

@Composable
private fun AssistantOpenAIContent(
    innerPadding: PaddingValues,
    assistant: Assistant,
    enabled: Boolean,
    isResponses: Boolean,
    isOfficial: Boolean,
    supportsVerbosity: Boolean,
    supportsReasoningOptions: Boolean,
    supportsReasoningContext: Boolean,
    supportsReasoningMode: Boolean,
    supportsUltrafast: Boolean,
    supportsToolCalling: Boolean,
    route: ParameterRequestRoute?,
    unavailableMessage: String?,
    onUpdate: (Assistant) -> Unit,
    responseFormats: List<OpenAIResponseFormat>,
    mimo: Boolean,
    supportsServiceTier: Boolean,
    supportsParallelTools: Boolean,
    supportsRequiredTools: Boolean,
    glmControls: Boolean,
) {
    val options = assistant.openAIOptions
    val advancedEnabled = enabled && isResponses
    val reasoningEnabled = advancedEnabled && supportsReasoningOptions

    fun update(transform: (OpenAIGenerationOptions) -> OpenAIGenerationOptions) {
        onUpdate(assistant.copy(openAIOptions = transform(options)))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(innerPadding)
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
            FormItem(
                modifier = Modifier.padding(12.dp),
                label = { Text(stringResource(R.string.assistant_openai_experimental_title)) },
                description = {
                    Text(
                        unavailableMessage ?: stringResource(
                            if (supportsVerbosity || supportsReasoningOptions) {
                                R.string.assistant_openai_available_desc
                            } else {
                                R.string.assistant_openai_compatible_model_desc
                            }
                        )
                    )
                    route?.DisplayText()
                    Text(stringResource(R.string.assistant_openai_apply_and_log_desc))
                    ParameterWarningText(stringResource(R.string.assistant_parameter_experimental_warning))
                    if (route?.endpoint == ParameterEndpoint.THIRD_PARTY) {
                        ParameterWarningText(stringResource(R.string.assistant_openai_compatible_warning))
                    }
                },
            )
        }

        Column(
            modifier = Modifier.alpha(if (enabled) 1f else 0.45f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OpenAIOutputSettings(options = options, formats = responseFormats, enabled = enabled,
                mimo = mimo, chat = !isResponses, update = ::update)
            if (glmControls) Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
                fun label(value: VendorOptionalToggle) = when (value) {
                    VendorOptionalToggle.AUTO -> "供应商默认"
                    VendorOptionalToggle.ENABLED -> "开启"
                    VendorOptionalToggle.DISABLED -> "关闭"
                }
                OpenAISelectItem(title = "保留历史思考", description = "控制 thinking.clear_thinking；保留时将原始思考内容回传给模型。",
                    warning = "保留思考会增加上下文用量；默认行为由当前型号和接口决定。",
                    options = VendorOptionalToggle.entries, selected = options.glmPreservedThinking, enabled = enabled,
                    label = { label(it) }, onSelected = { value -> update { it.copy(glmPreservedThinking = value) } })
                HorizontalDivider()
                OpenAISelectItem(title = "流式工具参数", description = "控制 tool_stream，仅在流式 Chat Completions 请求中发送。",
                    warning = "Responses 协议使用自己的工具流事件，不复用此字段。",
                    options = VendorOptionalToggle.entries, selected = options.glmToolStream, enabled = enabled,
                    label = { label(it) }, onSelected = { value -> update { it.copy(glmToolStream = value) } })
            }
            Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
                OpenAISelectItem(
                    title = stringResource(R.string.assistant_openai_verbosity),
                    description = stringResource(R.string.assistant_openai_verbosity_desc),
                    warning = stringResource(R.string.assistant_openai_verbosity_warning),
                    options = OpenAITextVerbosity.entries,
                    selected = options.verbosity,
                    enabled = enabled && supportsVerbosity,
                    label = { it.displayName() },
                    onSelected = { value -> update { it.copy(verbosity = value) } },
                )
                HorizontalDivider()
                OpenAISelectItem(
                    title = stringResource(R.string.assistant_openai_service_tier),
                    description = stringResource(R.string.assistant_openai_service_tier_desc),
                    warning = stringResource(R.string.assistant_openai_service_tier_warning),
                    options = OpenAIServiceTier.entries.filter {
                        it != OpenAIServiceTier.ULTRAFAST || supportsUltrafast
                    },
                    selected = options.serviceTier.takeIf {
                        it != OpenAIServiceTier.ULTRAFAST || supportsUltrafast
                    } ?: OpenAIServiceTier.AUTO,
                    enabled = enabled && supportsServiceTier,
                    label = { it.displayName() },
                    onSelected = { value -> update { it.copy(serviceTier = value) } },
                )
            }

            Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
                OpenAISelectItem(
                    title = stringResource(R.string.assistant_openai_parallel_tools),
                    description = stringResource(R.string.assistant_openai_parallel_tools_desc),
                    warning = stringResource(
                        if (supportsToolCalling) {
                            R.string.assistant_openai_parallel_tools_warning
                        } else {
                            R.string.assistant_openai_astra_tools_require_responses
                        }
                    ),
                    options = OpenAIParallelToolCalls.entries,
                    selected = options.parallelToolCalls,
                    enabled = enabled && supportsToolCalling && supportsParallelTools,
                    label = { it.displayName() },
                    onSelected = { value -> update { it.copy(parallelToolCalls = value) } },
                )
                HorizontalDivider()
                OpenAISelectItem(
                    title = stringResource(R.string.assistant_openai_tool_choice),
                    description = stringResource(R.string.assistant_openai_tool_choice_desc),
                    warning = stringResource(
                        if (supportsToolCalling) {
                            R.string.assistant_openai_tool_choice_warning
                        } else {
                            R.string.assistant_openai_astra_tools_require_responses
                        }
                    ),
                    options = OpenAIToolChoice.entries.filter { supportsRequiredTools || it != OpenAIToolChoice.REQUIRED },
                    selected = options.toolChoice.takeUnless { !supportsRequiredTools && it == OpenAIToolChoice.REQUIRED } ?: OpenAIToolChoice.AUTO,
                    enabled = enabled && supportsToolCalling,
                    label = { it.displayName() },
                    onSelected = { value -> update { it.copy(toolChoice = value) } },
                )
            }

            Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
                FormItem(
                    modifier = Modifier.padding(12.dp),
                    label = { Text(stringResource(R.string.assistant_openai_responses_title)) },
                    description = {
                        Text(
                            if (isResponses) {
                                stringResource(R.string.assistant_openai_responses_desc)
                            } else {
                                stringResource(R.string.assistant_openai_responses_unavailable)
                            }
                        )
                    },
                )
                HorizontalDivider()
                OpenAISelectItem(
                    title = stringResource(R.string.assistant_openai_reasoning_summary),
                    description = stringResource(R.string.assistant_openai_reasoning_summary_desc),
                    warning = stringResource(R.string.assistant_openai_reasoning_summary_warning),
                    options = OpenAIReasoningSummary.entries,
                    selected = options.reasoningSummary,
                    enabled = reasoningEnabled,
                    label = { it.displayName() },
                    onSelected = { value -> update { it.copy(reasoningSummary = value) } },
                )
                HorizontalDivider()
                OpenAISelectItem(
                    title = stringResource(R.string.assistant_openai_reasoning_context),
                    description = stringResource(R.string.assistant_openai_reasoning_context_desc),
                    warning = stringResource(R.string.assistant_openai_reasoning_context_warning),
                    options = OpenAIReasoningContext.entries,
                    selected = options.reasoningContext,
                    enabled = reasoningEnabled && isOfficial && supportsReasoningContext,
                    label = { it.displayName() },
                    onSelected = { value -> update { it.copy(reasoningContext = value) } },
                )
                HorizontalDivider()
                OpenAISelectItem(
                    title = stringResource(R.string.assistant_openai_reasoning_mode),
                    description = stringResource(R.string.assistant_openai_reasoning_mode_desc),
                    warning = stringResource(R.string.assistant_openai_reasoning_mode_warning),
                    options = OpenAIReasoningMode.entries,
                    selected = options.reasoningMode,
                    enabled = reasoningEnabled && isOfficial && supportsReasoningMode,
                    label = { it.displayName() },
                    onSelected = { value -> update { it.copy(reasoningMode = value) } },
                )
                HorizontalDivider()
                OpenAIMaxToolCallsItem(
                    value = options.maxToolCalls,
                    enabled = advancedEnabled,
                    onValueChange = { value -> update { it.copy(maxToolCalls = value) } },
                )
                if (isOfficial && supportsReasoningContext) OpenAISelectItem(
                    title = "前缀缓存有效期", description = "GPT-5.6 及更新模型使用 prompt_cache_options.ttl。",
                    warning = "30 分钟和 12 小时的缓存写入价格不同，按供应商计费。",
                    options = me.rerere.ai.provider.OpenAIPromptCacheTtl.entries, selected = options.promptCacheTtl,
                    enabled = advancedEnabled,
                    label = { it.apiValue ?: "默认" },
                    onSelected = { value -> update { it.copy(promptCacheTtl = value) } },
                )
            }
        }
    }
}

@Composable
private fun <T> OpenAISelectItem(
    title: String,
    description: String,
    warning: String,
    options: List<T>,
    selected: T,
    enabled: Boolean,
    label: @Composable (T) -> String,
    onSelected: (T) -> Unit,
) {
    FormItem(
        modifier = Modifier.padding(12.dp),
        label = { Text(title) },
        description = {
            Text(description)
            ParameterWarningText(warning)
        },
    ) {
        Select(
            options = options,
            selectedOption = selected,
            onOptionSelected = onSelected,
            enabled = enabled,
            optionToString = label,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun OpenAIMaxToolCallsItem(
    value: Int?,
    enabled: Boolean,
    onValueChange: (Int?) -> Unit,
) {
    FormItem(
        modifier = Modifier.padding(12.dp),
        label = { Text(stringResource(R.string.assistant_openai_max_tool_calls)) },
        description = {
            Text(stringResource(R.string.assistant_openai_max_tool_calls_desc))
            ParameterWarningText(stringResource(R.string.assistant_openai_max_tool_calls_warning))
        },
    ) {
        OutlinedTextField(
            value = value?.toString().orEmpty(),
            onValueChange = { raw ->
                when {
                    raw.isBlank() -> onValueChange(null)
                    raw.toIntOrNull()?.let { it > 0 } == true -> onValueChange(raw.toInt())
                }
            },
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            placeholder = { Text(stringResource(R.string.assistant_openai_option_auto)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun OpenAITextVerbosity.displayName(): String = stringResource(
    when (this) {
        OpenAITextVerbosity.AUTO -> R.string.assistant_openai_option_auto
        OpenAITextVerbosity.LOW -> R.string.assistant_openai_option_low
        OpenAITextVerbosity.MEDIUM -> R.string.assistant_openai_option_medium
        OpenAITextVerbosity.HIGH -> R.string.assistant_openai_option_high
    }
)

@Composable
private fun OpenAIServiceTier.displayName(): String = stringResource(
    when (this) {
        OpenAIServiceTier.AUTO -> R.string.assistant_openai_option_auto
        OpenAIServiceTier.DEFAULT -> R.string.assistant_openai_tier_default
        OpenAIServiceTier.FLEX -> R.string.assistant_openai_tier_flex
        OpenAIServiceTier.FAST -> R.string.assistant_openai_tier_fast
        OpenAIServiceTier.ULTRAFAST -> R.string.assistant_openai_tier_ultrafast
    }
)

@Composable
private fun OpenAIParallelToolCalls.displayName(): String = stringResource(
    when (this) {
        OpenAIParallelToolCalls.AUTO -> R.string.assistant_openai_option_auto
        OpenAIParallelToolCalls.ENABLED -> R.string.assistant_openai_option_enabled
        OpenAIParallelToolCalls.DISABLED -> R.string.assistant_openai_option_disabled
    }
)

@Composable
private fun OpenAIToolChoice.displayName(): String = stringResource(
    when (this) {
        OpenAIToolChoice.DEFAULT -> R.string.assistant_openai_option_default
        OpenAIToolChoice.AUTO -> R.string.assistant_openai_tool_auto
        OpenAIToolChoice.NONE -> R.string.assistant_openai_tool_none
        OpenAIToolChoice.REQUIRED -> R.string.assistant_openai_tool_required
    }
)

@Composable
private fun OpenAIReasoningSummary.displayName(): String = stringResource(
    when (this) {
        OpenAIReasoningSummary.DISABLED -> R.string.assistant_openai_option_disabled
        OpenAIReasoningSummary.AUTO -> R.string.assistant_openai_option_auto
        OpenAIReasoningSummary.CONCISE -> R.string.assistant_openai_summary_concise
        OpenAIReasoningSummary.DETAILED -> R.string.assistant_openai_summary_detailed
    }
)

@Composable
private fun OpenAIReasoningContext.displayName(): String = stringResource(
    when (this) {
        OpenAIReasoningContext.AUTO -> R.string.assistant_openai_option_auto
        OpenAIReasoningContext.CURRENT_TURN -> R.string.assistant_openai_context_current
        OpenAIReasoningContext.ALL_TURNS -> R.string.assistant_openai_context_all
    }
)

@Composable
private fun OpenAIReasoningMode.displayName(): String = stringResource(
    when (this) {
        OpenAIReasoningMode.STANDARD -> R.string.assistant_openai_mode_standard
        OpenAIReasoningMode.PRO -> R.string.assistant_openai_mode_pro
    }
)
