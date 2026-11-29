package me.rerere.rikkahub.ui.components.message

import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.*
import org.junit.Test
import kotlin.uuid.Uuid

class InternalCitationPreviewTest {
    @Test fun messageCitationsResolveOnlyTheActualVisibleMessageId() {
        val visible = UIMessage.user("真实引用片段")
        val alternate = UIMessage.user("未选中的版本")
        val conversation = Conversation(assistantId = Uuid.random(),
            messageNodes = listOf(MessageNode(messages = listOf(visible, alternate), selectIndex = 0)))
        val preview = messageCitationPreview(conversation, "message:${visible.id}")!!
        assertEquals("真实引用片段", preview.excerpt)
        assertEquals(visible.id.toString(), preview.messageId)
        assertEquals(preview, messageCitationPreview(conversation, visible.id.toString()))
        assertNull(messageCitationPreview(conversation, alternate.id.toString()))
        assertNull(messageCitationPreview(conversation, Uuid.random().toString()))
        assertNull(messageCitationPreview(conversation, "1"))
        assertNull(messageCitationPreview(conversation, "https://example.org"))
    }

    @Test fun knowledgePreviewUsesTheSavedExcerptAndOriginalRoutingMetadata() {
        val citation = UIMessageAnnotation.KnowledgeCitation("chunk", "base", "doc", "文档", "file:///private.pdf",
            "保存的摘录", .9f, 8, 8, "第二章")
        val preview = knowledgeCitationPreview(citation)
        assertEquals("保存的摘录", preview.excerpt)
        assertEquals("第 8 页 · 第二章", preview.location)
        assertSame(citation, preview.knowledge)
        assertNull(preview.messageId)
        assertFalse(preview.excerpt.contains("file://"))
    }

    @Test fun aDeletedMessageCannotBeResolvedOrRedirectedToItsNeighbour() {
        val message = UIMessage.assistant("原消息")
        val other = UIMessage.assistant("其他消息")
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = listOf(MessageNode(messages = listOf(other))))
        assertNull(messageCitationPreview(conversation, message.id.toString()))
    }
}
