package me.rerere.rikkahub.ui.pages.assistant.detail

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import me.rerere.ai.provider.*
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.ui.components.ai.ReasoningButton
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.FormItem
import me.rerere.rikkahub.ui.components.ui.LargeFlexibleTopAppBar
import me.rerere.rikkahub.ui.components.ui.Select
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.theme.CustomColors
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun AssistantHunyuanPage(id: String) {
    val vm: AssistantDetailVM = koinViewModel(parameters = { parametersOf(id) })
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val model = settings.providers.findModelById(assistant.chatModelId ?: settings.chatModelId)
    val provider = model?.findProvider(settings.providers)
    val nav = LocalNavController.current
    LaunchedEffect(settings.init, model) {
        if (!settings.init && model != null && model.inferParameterFamily() != ModelParameterFamily.HUNYUAN) nav.popBackStack()
    }
    if (model?.inferParameterFamily() != ModelParameterFamily.HUNYUAN) return
    val baseUrl = when (provider) {
        is ProviderSetting.OpenAI -> provider.baseUrl
        is ProviderSetting.Claude -> provider.baseUrl
        else -> ""
    }
    val native = isTencentTokenHub(baseUrl)
    val translation = model.hunyuanModel() == HunyuanModel.TRANSLATION
    val enabled = native && model.hunyuanModel() != null && !translation
    val options = assistant.hunyuanOptions
    val support = resolveReasoningLevelSupport(model, provider)
    fun update(value: HunyuanGenerationOptions) = vm.update(assistant.copy(hunyuanOptions = value))
    Scaffold(topBar = { LargeFlexibleTopAppBar(title = { Text("混元参数") }, navigationIcon = { BackButton() }, colors = CustomColors.topBarColors) },
        containerColor = CustomColors.scaffoldContainerColor) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(16.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(model.displayName.ifBlank { model.modelId }, style = MaterialTheme.typography.titleMedium)
                    Text(when {
                        translation -> "翻译模型仅接收文字，不发送思考、函数工具或保留式思考参数。上下文 8K，输入和输出各 4K。"
                        enabled -> "Hy4 / Flash 的思考深度为 high；Hy3 另支持 low，有工具时采用 high。温度、Top-P 与输出上限在基础设置中配置。"
                        else -> "专有参数仅向 TokenHub 官方接口发送。当前接口继续使用基础参数。"
                    })
                    provider?.parameterRequestRoute()?.DisplayText()
                }
            }
            if (!translation) Card(colors = CustomColors.cardColorsOnSurfaceContainer) {
                FormItem(Modifier.padding(12.dp), label = { Text("思考深度") }) {
                    ReasoningButton(reasoningLevel = support.coerce(assistant.reasoningLevel), availableLevels = support.levels,
                        onUpdateReasoningLevel = { vm.update(assistant.copy(reasoningLevel = it)) })
                }
                FormItem(Modifier.padding(12.dp), label = { Text("保留式思考") },
                    description = { Text("默认由供应商决定；启用时保留历史思考，有助于多轮工具调用。平台仍会校验历史内容。") }) {
                    Select(HunyuanToggle.entries, options.preservedThinking, { update(options.copy(preservedThinking = it)) },
                        optionToString = { when (it) { HunyuanToggle.DEFAULT -> "供应商默认"; HunyuanToggle.ENABLED -> "开启"; HunyuanToggle.DISABLED -> "关闭" } }, enabled = enabled)
                }
                FormItem(Modifier.padding(12.dp), label = { Text("工具选择") }) {
                    Select(HunyuanToolChoice.entries, options.toolChoice, { update(options.copy(toolChoice = it)) },
                        optionToString = { when (it) { HunyuanToolChoice.DEFAULT -> "供应商默认"; HunyuanToolChoice.AUTO -> "自动"; HunyuanToolChoice.NONE -> "不调用" } }, enabled = enabled)
                }
                FormItem(Modifier.padding(12.dp), label = { Text("输出格式") }) {
                    val formats = if (provider is ProviderSetting.Claude) listOf(HunyuanResponseFormat.AUTO, HunyuanResponseFormat.JSON_SCHEMA) else HunyuanResponseFormat.entries
                    Select(formats, options.responseFormat.takeIf { it in formats } ?: HunyuanResponseFormat.AUTO,
                        { update(options.copy(responseFormat = it)) }, optionToString = { it.name }, enabled = enabled)
                }
                if (options.responseFormat == HunyuanResponseFormat.JSON_SCHEMA) {
                    var draft by remember(assistant.id, options.responseJsonSchema) { mutableStateOf(options.responseJsonSchema) }
                    val valid = draft.isBlank() || runCatching { Json.parseToJsonElement(draft) is JsonObject }.getOrDefault(false)
                    OutlinedTextField(value = draft, onValueChange = { value ->
                        draft = value
                        if (value.isBlank() || runCatching { Json.parseToJsonElement(value) is JsonObject }.getOrDefault(false))
                            update(options.copy(responseJsonSchema = value))
                    }, label = { Text("JSON Schema") }, isError = !valid, enabled = enabled,
                        supportingText = { Text(if (valid) "填写根类型为 object 的 JSON Schema；不同型号的约束能力可能不同。" else "请输入合法的 JSON 对象") },
                        modifier = Modifier.fillMaxWidth().padding(12.dp), minLines = 4)
                }
            }
        }
    }
}
