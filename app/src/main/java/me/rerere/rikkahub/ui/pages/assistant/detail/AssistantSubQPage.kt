package me.rerere.rikkahub.ui.pages.assistant.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.ModelParameterFamily
import me.rerere.ai.provider.OpenAIResponseFormat
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.parameterModelId
import me.rerere.ai.provider.resolveParameterFamily
import me.rerere.ai.provider.resolveReasoningLevelSupport
import me.rerere.ai.provider.providers.openai.isSubQSavant14Model
import me.rerere.ai.provider.providers.openai.supportedOpenAIResponseFormats
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.FormItem
import me.rerere.rikkahub.ui.components.ui.LargeFlexibleTopAppBar
import me.rerere.rikkahub.ui.components.ui.Select
import me.rerere.rikkahub.ui.theme.CustomColors
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun AssistantSubQPage(id: String) {
    val vm: AssistantDetailVM = koinViewModel(parameters = { parametersOf(id) })
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()
    val model = providers.findModelById(assistant.chatModelId ?: settings.chatModelId)
    val provider = model?.findProvider(providers) as? ProviderSetting.OpenAI
    val enabled = model != null && provider != null &&
        model.resolveParameterFamily(provider) == ModelParameterFamily.SUBQ &&
        isSubQSavant14Model(model.parameterModelId())
    val reasoningLevels = model?.let { resolveReasoningLevelSupport(it, provider).levels }
        ?.filter { it in setOf(ReasoningLevel.AUTO, ReasoningLevel.LOW, ReasoningLevel.HIGH, ReasoningLevel.MAX) }
        .orEmpty()
    val selectedReasoning = reasoningLevels.let { levels ->
        if (levels.isEmpty()) ReasoningLevel.AUTO else resolveReasoningLevelSupport(model!!, provider).coerce(assistant.reasoningLevel)
    }
    val route = provider?.parameterRequestRouteForModel(model?.parameterModelId().orEmpty())
    val responseFormats = if (provider != null && model != null) supportedOpenAIResponseFormats(provider, model)
        else listOf(OpenAIResponseFormat.AUTO)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("SubQ Savant 参数") },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.scaffoldContainerColor,
    ) { innerPadding ->
        AssistantSubQContent(
            innerPadding = innerPadding,
            enabled = enabled,
            selectedReasoning = selectedReasoning,
            reasoningLevels = reasoningLevels,
            formats = responseFormats,
            assistant = assistant,
            isChat = route?.protocol != ParameterWireProtocol.OPENAI_RESPONSES,
            route = route,
            unavailable = when {
                model == null -> stringResource(R.string.assistant_openai_unavailable_no_model)
                provider == null -> stringResource(R.string.assistant_openai_unavailable_protocol)
                !isSubQSavant14Model(model.parameterModelId()) -> "当前模型不匹配 SubQ Savant 1.4。"
                else -> null
            },
            onUpdate = vm::update,
        )
    }
}

@Composable
private fun AssistantSubQContent(
    innerPadding: PaddingValues,
    enabled: Boolean,
    selectedReasoning: ReasoningLevel,
    reasoningLevels: List<ReasoningLevel>,
    formats: List<OpenAIResponseFormat>,
    assistant: me.rerere.rikkahub.data.model.Assistant,
    isChat: Boolean,
    route: ParameterRequestRoute?,
    unavailable: String?,
    onUpdate: (me.rerere.rikkahub.data.model.Assistant) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(innerPadding).imePadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
            FormItem(
                modifier = Modifier.padding(12.dp),
                label = { Text("SubQ Savant 1.4") },
                description = {
                    Text(unavailable ?: "官方规格：4M 上下文，文字和图片输入；始终启用推理。音频和视频输入不开放。")
                    route?.DisplayText()
                    Text("温度只能省略或设为 1，本应用省略温度与 Top P。推理强度可选低、高、最大；默认省略并采用高。")
                    ParameterWarningText(stringResource(R.string.assistant_parameter_experimental_warning))
                    if (route?.endpoint == ParameterEndpoint.THIRD_PARTY) {
                        ParameterWarningText(stringResource(R.string.assistant_openai_compatible_warning))
                    }
                },
            )
        }
        Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
            FormItem(
                modifier = Modifier.padding(12.dp),
                label = { Text("推理强度") },
                description = { Text("SubQ Savant 1.4 始终推理。选择默认时省略字段，服务端采用高强度。") },
            ) {
                Select(
                    options = reasoningLevels,
                    selectedOption = selectedReasoning,
                    enabled = enabled && reasoningLevels.isNotEmpty(),
                    onOptionSelected = { onUpdate(assistant.copy(reasoningLevel = it)) },
                    optionToString = { when (it) {
                        ReasoningLevel.AUTO -> "默认（高）"
                        ReasoningLevel.LOW -> "低"
                        ReasoningLevel.HIGH -> "高"
                        ReasoningLevel.MAX -> "最大"
                        else -> it.effort
                    } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        OpenAIOutputSettings(
            options = assistant.openAIOptions,
            formats = formats,
            enabled = enabled,
            mimo = false,
            chat = isChat,
            update = { transform -> onUpdate(assistant.copy(openAIOptions = transform(assistant.openAIOptions))) },
        )
    }
}
