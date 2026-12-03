package me.rerere.rikkahub.ui.components.message.tools

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.ai.tools.GENERATE_TEXT_TOOL_NAME
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock

internal object TextGenerationToolUI : ToolUIRenderer {
    override val toolName = GENERATE_TEXT_TOOL_NAME
    @Composable override fun title(context: ToolUIContext): String = "生成文字 · " +
        (context.content.getStringContent("engine") ?: context.arguments.getStringContent("engine").orEmpty())
    override fun hasSummary(context: ToolUIContext) = context.content != null
    @Composable override fun Summary(context: ToolUIContext) {
        if (context.content.getStringContent("status") == "ok") {
            context.content.getStringContent("markdown")?.let { MarkdownBlock(it, Modifier.fillMaxWidth()) }
        } else context.content.getStringContent("error")?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    @Composable override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        Column(Modifier.fillMaxHeight(.8f).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title(context), style = MaterialTheme.typography.titleMedium)
            Summary(context)
        }
    }
}
