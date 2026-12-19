package me.rerere.rikkahub.ui.pages.assistant.detail

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.*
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
fun AssistantAgnesPage(id: String) {
    val vm: AssistantDetailVM = koinViewModel(parameters = { parametersOf(id) })
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()
    val model = providers.findModelById(assistant.chatModelId ?: settings.chatModelId)
    val provider = model?.findProvider(providers)
    val spec = model?.agnesModelSpec()
    val enabled = model?.resolveParameterFamily(provider) == ModelParameterFamily.AGNES
    val levels = model?.let { resolveReasoningLevelSupport(it, provider) }
    val responses = provider is ProviderSetting.OpenAI && provider.useResponseApi
    Scaffold(
        topBar = { LargeFlexibleTopAppBar(title = { Text("Agnes 参数") }, navigationIcon = { BackButton() }, colors = CustomColors.topBarColors) },
        containerColor = CustomColors.scaffoldContainerColor,
    ) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
                FormItem(modifier = Modifier.padding(12.dp), label = { Text(model?.parameterModelId() ?: "Agnes") }, description = {
                    Text(if (spec == null) "请选择 Agnes 文本模型。" else
                        "上下文 ${formatContextWindowTokens(spec.contextWindow)}，最大输出 ${spec.maxOutput} Token；支持图片与工具调用。")
                    Text(if (responses) "Responses 使用服务端默认推理；官方尚未给出该路径的思考开关格式。"
                        else "默认省略思考参数；可开启或关闭思考。温度、Top P、最大输出沿用助手模型设置。")
                    Text("视频仅在 Agnes 3 系列的 Chat Completions 路径开放；音频不开放。")
                })
            }
            Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
                FormItem(modifier = Modifier.padding(12.dp), label = { Text("思考模式") }) {
                    Select(options = levels?.levels ?: listOf(ReasoningLevel.AUTO),
                        selectedOption = levels?.coerce(assistant.reasoningLevel) ?: ReasoningLevel.AUTO,
                        enabled = enabled && !responses,
                        onOptionSelected = { vm.update(assistant.copy(reasoningLevel = it)) },
                        optionToString = { when(it) {
                            ReasoningLevel.OFF -> "关闭"
                            ReasoningLevel.AUTO -> "默认（由服务端决定）"
                            else -> "开启"
                        } }, modifier = Modifier.fillMaxWidth())
                }
            }
            if (provider is ProviderSetting.OpenAI && !responses) {
                Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
                    FormItem(modifier = Modifier.padding(12.dp), label = { Text("工具选择") },
                        description = { Text("仅在已提供可用工具时发送 tool_choice。") }) {
                        Select(options = OpenAIToolChoice.entries, selectedOption = assistant.openAIOptions.toolChoice,
                            enabled = enabled, onOptionSelected = {
                                vm.update(assistant.copy(openAIOptions = assistant.openAIOptions.copy(toolChoice = it)))
                            }, optionToString = { it.apiValue ?: "默认" }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
