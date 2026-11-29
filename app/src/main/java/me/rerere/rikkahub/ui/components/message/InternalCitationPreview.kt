package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.ui.components.richtext.ReferenceBubble
import kotlin.uuid.Uuid

internal data class InternalCitationPreview(
    val title: String,
    val excerpt: String,
    val location: String = "",
    val knowledge: UIMessageAnnotation.KnowledgeCitation? = null,
    val messageId: String? = null,
)

internal class MessageCitationContext(
    val resolve: (String) -> InternalCitationPreview?,
    val jump: (String) -> Unit,
)

internal val LocalMessageCitationContext = staticCompositionLocalOf<MessageCitationContext?> { null }

internal fun messageCitationPreview(conversation: Conversation, citationId: String): InternalCitationPreview? {
    val rawId = citationId.removePrefix("message:")
    val id = runCatching { Uuid.parse(rawId) }.getOrNull() ?: return null
    val index = conversation.messageNodes.indexOfFirst { it.messages.getOrNull(it.selectIndex)?.id == id }
    if (index < 0) return null
    val message = conversation.messageNodes[index].currentMessage
    return InternalCitationPreview("已有消息片段", message.toText().take(2400), "第 ${index + 1} 条消息 · ${message.role}",
        messageId = message.id.toString())
}

internal fun knowledgeCitationPreview(citation: UIMessageAnnotation.KnowledgeCitation) = InternalCitationPreview(
    title = citation.title.ifBlank { "知识库引用" }, excerpt = citation.excerpt.take(2400),
    location = knowledgeCitationLocation(citation), knowledge = citation,
)

@Composable
internal fun InternalCitationBubble(
    preview: InternalCitationPreview,
    anchor: Rect,
    onDismiss: () -> Unit,
    onKnowledge: (UIMessageAnnotation.KnowledgeCitation) -> Unit,
    onMessage: ((String) -> Unit)?,
) {
    ReferenceBubble(anchor, preview.title, onDismiss) {
        if (preview.location.isNotBlank()) Text(preview.location, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary)
        SelectionContainer {
            Text(preview.excerpt.ifBlank { "此引用没有保存摘录。" }, style = MaterialTheme.typography.bodyMedium)
        }
        preview.knowledge?.let { citation ->
            TextButton(onClick = { onDismiss(); onKnowledge(citation) }, modifier = Modifier.testTag("reference-open-knowledge")) {
                Text("查看知识库片段")
            }
        }
        if (preview.messageId != null && onMessage != null) {
            TextButton(onClick = { onDismiss(); onMessage(preview.messageId) }, modifier = Modifier.testTag("reference-open-message")) {
                Text("跳转到原消息")
            }
        }
    }
}
