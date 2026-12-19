package me.rerere.rikkahub.ui.pages.assistant.detail

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.BookOpen01
import me.rerere.hugeicons.stroke.Brain02
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.Message02
import me.rerere.hugeicons.stroke.Settings03
import me.rerere.hugeicons.stroke.Sparkles
import me.rerere.hugeicons.stroke.Puzzle
import me.rerere.hugeicons.stroke.Wrench01
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import me.rerere.rikkahub.ui.components.ui.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.ModelParameterFamily
import me.rerere.ai.provider.inferParameterFamily
import me.rerere.ai.provider.resolveParameterFamily
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.UIAvatar
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.hooks.heroAnimation
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun AssistantDetailPage(id: String) {
    val vm: AssistantDetailVM = koinViewModel(
        parameters = {
            parametersOf(id)
        }
    )
    val settings by vm.settings.collectAsStateWithLifecycle()
    val assistant = settings.assistants.find { it.id.toString() == id } ?: return
    val providers = settings.providers
    val selectedModel = providers.findModelById(assistant.chatModelId ?: settings.chatModelId)
    val selectedProvider = selectedModel?.findProvider(providers)
    val inferredFamily = selectedModel?.inferParameterFamily()
    val modelParameterEntry = when (selectedModel?.resolveParameterFamily(selectedProvider)) {
        ModelParameterFamily.AGNES -> Triple(Screen.AssistantAgnes(id),
            R.string.assistant_page_tab_model_parameters, R.string.assistant_detail_compatible_parameters_desc)
        ModelParameterFamily.HUNYUAN -> Triple(Screen.AssistantHunyuan(id),
            R.string.assistant_page_tab_model_parameters, R.string.assistant_detail_compatible_parameters_desc)
        ModelParameterFamily.SUBQ -> Triple(Screen.AssistantSubQ(id),
            R.string.assistant_page_tab_model_parameters, R.string.assistant_detail_compatible_parameters_desc)
        ModelParameterFamily.MINIMAX -> Triple(Screen.AssistantMiniMax(id),
            R.string.assistant_page_tab_model_parameters, R.string.assistant_detail_compatible_parameters_desc)
        ModelParameterFamily.CLAUDE -> Triple(
                Screen.AssistantClaude(id),
                R.string.assistant_page_tab_claude,
                R.string.assistant_detail_claude_desc,
            )
        ModelParameterFamily.DEEPSEEK -> Triple(
                Screen.AssistantDeepSeek(id),
                R.string.assistant_page_tab_deepseek,
                R.string.assistant_detail_deepseek_desc,
            )
        ModelParameterFamily.QWEN -> Triple(
                Screen.AssistantQwen(id),
                R.string.assistant_page_tab_qwen,
                R.string.assistant_detail_qwen_desc,
            )
        ModelParameterFamily.GROK -> Triple(
                Screen.AssistantGrok(id),
                R.string.assistant_page_tab_grok,
                R.string.assistant_detail_grok_desc,
            )
        ModelParameterFamily.OPENAI -> Triple(
                Screen.AssistantOpenAI(id),
                if (inferredFamily == ModelParameterFamily.OPENAI) {
                    R.string.assistant_page_tab_openai
                } else {
                    R.string.assistant_page_tab_model_parameters
                },
                if (inferredFamily == ModelParameterFamily.OPENAI) {
                    R.string.assistant_detail_openai_desc
                } else {
                    R.string.assistant_detail_compatible_parameters_desc
                },
            )
        ModelParameterFamily.GEMINI -> if (showGeminiToolsSettings(selectedModel)) Triple(
            Screen.AssistantGemini(id), R.string.assistant_page_tab_gemini, R.string.assistant_detail_gemini_desc,
        ) else Triple<Screen?, Int, Int>(null, R.string.assistant_page_tab_model_parameters, R.string.assistant_detail_model_parameters_unavailable)
        null -> Triple<Screen?, Int, Int>(
            null,
            R.string.assistant_page_tab_model_parameters,
            R.string.assistant_detail_model_parameters_unavailable,
        )
    }
    val navController = LocalNavController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = assistant.name.ifBlank {
                            stringResource(R.string.assistant_page_default_assistant)
                        },
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    BackButton()
                },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.scaffoldContainerColor
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = innerPadding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                AssistantHeader(
                    assistant = assistant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp)
                )
            }

            item {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    item(
                        onClick = { navController.navigate(Screen.AssistantBasic(id)) },
                        leadingContent = { Icon(HugeIcons.Settings03, null) },
                        supportingContent = { Text(stringResource(R.string.assistant_detail_basic_desc)) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_basic)) },
                        trailingContent = { Icon(HugeIcons.ArrowRight01, null) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.AssistantPrompt(id)) },
                        leadingContent = { Icon(HugeIcons.Message02, null) },
                        supportingContent = { Text(stringResource(R.string.assistant_detail_prompt_desc)) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_prompt)) },
                        trailingContent = { Icon(HugeIcons.ArrowRight01, null) },
                    )
                    item(
                        onClick = modelParameterEntry.first?.let { destination ->
                            { navController.navigate(destination) }
                        },
                        modifier = Modifier.alpha(if (modelParameterEntry.first != null) 1f else 0.38f),
                        leadingContent = { Icon(HugeIcons.Sparkles, null) },
                        supportingContent = { Text(stringResource(modelParameterEntry.third)) },
                        headlineContent = { Text(when (inferredFamily) {
                            ModelParameterFamily.MINIMAX -> "MiniMax 参数"
                            ModelParameterFamily.HUNYUAN -> "混元参数"
                            ModelParameterFamily.SUBQ -> "SubQ Savant 参数"
                            ModelParameterFamily.AGNES -> "Agnes 参数"
                            else -> stringResource(modelParameterEntry.second)
                        }) },
                        trailingContent = { Icon(HugeIcons.ArrowRight01, null) },
                    )
                    if (showGeminiToolsSettings(selectedModel)) {
                        item(
                            onClick = { navController.navigate(Screen.AssistantGeminiTools(id)) },
                            leadingContent = { Icon(HugeIcons.Wrench01, null) },
                            headlineContent = { Text("Gemini 内置工具") },
                            supportingContent = { Text("Google 搜索、图片搜索增强与 URL 上下文") },
                            trailingContent = { Icon(HugeIcons.ArrowRight01, null) },
                        )
                    }
                    item(
                        onClick = { navController.navigate(Screen.AssistantInjections(id)) },
                        leadingContent = { Icon(HugeIcons.Puzzle, null) },
                        supportingContent = { Text(stringResource(R.string.assistant_detail_extensions_desc)) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_extensions)) },
                        trailingContent = { Icon(HugeIcons.ArrowRight01, null) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.AssistantMemory(id)) },
                        leadingContent = { Icon(HugeIcons.Brain02, null) },
                        supportingContent = { Text(stringResource(R.string.assistant_detail_memory_desc)) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_memory)) },
                        trailingContent = { Icon(HugeIcons.ArrowRight01, null) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.AssistantRequest(id)) },
                        leadingContent = { Icon(HugeIcons.Code, null) },
                        supportingContent = { Text(stringResource(R.string.assistant_detail_request_desc)) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_request)) },
                        trailingContent = { Icon(HugeIcons.ArrowRight01, null) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.AssistantMcp(id)) },
                        leadingContent = { Icon(HugeIcons.Wrench01, null) },
                        supportingContent = { Text(stringResource(R.string.assistant_detail_mcp_desc)) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_mcp)) },
                        trailingContent = { Icon(HugeIcons.ArrowRight01, null) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.AssistantLocalTool(id)) },
                        leadingContent = { Icon(HugeIcons.BookOpen01, null) },
                        supportingContent = { Text(stringResource(R.string.assistant_detail_local_tools_desc)) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_local_tools)) },
                        trailingContent = { Icon(HugeIcons.ArrowRight01, null) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantHeader(
    assistant: Assistant,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        UIAvatar(
            value = assistant.avatar,
            name = assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) },
            onUpdate = null,
            modifier = Modifier
                .size(100.dp)
                .heroAnimation("assistant_${assistant.id}")
        )

        Text(
            text = assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) },
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (assistant.systemPrompt.isNotBlank()) {
            Text(
                text = assistant.systemPrompt.take(100) + if (assistant.systemPrompt.length > 100) "..." else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
