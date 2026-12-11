package me.rerere.rikkahub.ui.hooks

import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.*
import org.junit.Test

class ChatAudioDraftTest {
    @Test fun `audio without a caption is a sendable draft`() {
        val state = ChatInputState()
        state.messageContent = listOf(UIMessagePart.Audio("file:///synthetic.wav"))
        assertFalse(state.isEmpty())
        assertEquals(1, state.getContents().size)
    }

    @Test fun `blank text and empty attachment references are empty`() {
        val state = ChatInputState()
        state.setMessageText("   ")
        state.messageContent = listOf(UIMessagePart.Audio(""))
        assertTrue(state.isEmpty())
    }

    @Test fun `processing state is separate from text edits and clears independently`() {
        val state = ChatInputState()
        state.importingMedia = true
        state.setMessageText("Listen after the file is ready")
        assertTrue(state.importingMedia)
        assertFalse(state.isEmpty())
        state.importingMedia = false
        assertEquals("Listen after the file is ready", (state.getContents().single() as UIMessagePart.Text).text)
    }
}
