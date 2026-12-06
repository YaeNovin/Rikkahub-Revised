package me.rerere.rikkahub.data.ai

import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.context.estimateRequestCategories
import me.rerere.rikkahub.data.ai.tools.INSPECT_GENERATED_IMAGE_TOOL_NAME
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.RandomAccessFile

/** Characterization for the attachment audit, including documented gaps in the current policy.
 * Sparse files exercise real file-size lookup, not image decoding or provider transmission. */
class RequestMediaHistoryAuditTest {
    @get:Rule val temporary = TemporaryFolder()
    private val mib = 1024L * 1024

    private fun image(name: String, bytes: Long = 10 * mib): UIMessagePart.Image {
        val file = temporary.newFile(name)
        RandomAccessFile(file, "rw").use { it.setLength(bytes) }
        return UIMessagePart.Image(file.toPath().toUri().toString())
    }

    private fun user(vararg parts: UIMessagePart) = UIMessage(role = MessageRole.USER, parts = parts.toList())
    private fun List<UIMessage>.topImages() = flatMap { it.parts }.filterIsInstance<UIMessagePart.Image>()

    @Test fun `ten known local 10 MiB historical images are omitted and original attachments survive`() {
        val history = (1..10).flatMap { index ->
            listOf(user(image("old-$index.jpg")), UIMessage.assistant("Image $index was analyzed"))
        } + UIMessage.user("Compare the earlier pictures")
        val outgoing = history.compactHistoricalMediaForRequest()
        assertEquals(10, history.topImages().size)
        assertEquals(0, outgoing.topImages().size)
        assertEquals(10, outgoing.flatMap { it.parts }.filterIsInstance<UIMessagePart.Text>()
            .count { it.text.contains("Earlier large image attachment omitted") })
        assertSame(history.last(), outgoing.last())
    }

    @Test fun `current 10 MiB attachments remain across every tool step until another real user message`() {
        val first = image("current-a.jpg")
        val second = image("current-b.jpg")
        val request = listOf(user(image("earlier.jpg")), UIMessage.assistant("Earlier analysis"),
            user(UIMessagePart.Text("Compare these"), first, second))
        for (step in 0..3) {
            val tools = List(step) { UIMessage.assistant("Tool step $it") }
            assertEquals(listOf(first, second), (request + tools).compactHistoricalMediaForRequest().topImages())
        }
        assertEquals(0, (request + UIMessage.user("Next question")).compactHistoricalMediaForRequest().topImages().size)
    }

    @Test fun `twelve 7 MiB history images survive because there is no aggregate byte or count limit`() {
        val history = (1..12).map { user(image("small-$it.jpg", 7 * mib)) } + UIMessage.user("Next")
        val outgoing = history.compactHistoricalMediaForRequest()
        assertEquals(12, outgoing.topImages().size)
        assertEquals(84 * mib, outgoing.topImages().size * 7 * mib)
    }

    @Test fun `retention uses the stored upload length rather than the pre-import source length`() {
        image("source-10-mib.jpg", 10 * mib)
        // Represents the resulting upload file; this test does not measure Android JPEG compression.
        val stored = image("stored-after-optimization.jpg", 2 * mib)
        val history = listOf(user(stored), UIMessage.user("Next"))
        assertEquals(listOf(stored), history.compactHistoricalMediaForRequest().topImages())
    }

    @Test fun `ordinary tool and explicit inspection results retain nested historical 10 MiB images`() {
        val ordinary = UIMessagePart.Tool("tool", "workspace_image", "{}", listOf(image("tool.jpg")))
        val inspect = UIMessagePart.Tool("inspect", INSPECT_GENERATED_IMAGE_TOOL_NAME, "{}", listOf(image("inspected.jpg")))
        val history = listOf(UIMessage.user("Read images"), UIMessage.assistant("").copy(parts = listOf(ordinary, inspect)),
            UIMessage.user("Next"))
        val outgoing = history.compactHistoricalMediaForRequest().imageToolContextFor(
            Model(inputModalities = listOf(Modality.TEXT, Modality.IMAGE)), inspectionAvailable = true)
        assertEquals(2, outgoing.flatMap(UIMessage::getTools).flatMap { it.output }.filterIsInstance<UIMessagePart.Image>().size)
        assertTrue(outgoing.topImages().isEmpty())
    }

    @Test fun `unknown remote and content image lengths are retained until a resolver reports their size`() {
        val remote = UIMessagePart.Image("https://example.invalid/ten-mib.jpg")
        val content = UIMessagePart.Image("content://synthetic.provider/ten-mib.jpg")
        val history = listOf(user(remote, content), UIMessage.user("Next"))
        assertEquals(2, history.compactHistoricalMediaForRequest().topImages().size)
        val known = history.compactHistoricalMediaForRequest { 10 * mib }
        assertEquals(0, known.topImages().size)
    }

    @Test fun `a synthetic trailing USER injection makes the actual current image historical`() {
        val current = user(image("current.jpg"))
        assertEquals(1, listOf(current).compactHistoricalMediaForRequest().topImages().size)
        val injected = listOf(current, UIMessage.user("Synthetic prompt injection"))
        assertEquals(0, injected.compactHistoricalMediaForRequest().topImages().size)
    }

    @Test fun `10 MiB historical data image is omitted from its encoded length without decoding`() {
        val bytes = 10 * mib
        val length = ((bytes + 2) / 3 * 4).toInt()
        val data = UIMessagePart.Image("data:image/jpeg;base64," + "A".repeat(length - 2) + "==")
        val history = listOf(user(data), UIMessage.user("Next"))
        assertEquals(0, history.compactHistoricalMediaForRequest().topImages().size)
        assertSame(data, history.first().parts.single())
        assertEquals(13_981_016, length)
    }

    @Test fun `assistant-only selected history retains large images when no USER boundary is present`() {
        val selected = listOf(UIMessage.assistant("").copy(parts = listOf(image("assistant.jpg"))))
        assertEquals(1, selected.compactHistoricalMediaForRequest().topImages().size)
    }

    @Test fun `same image repeated in current user message is not deduplicated`() {
        val current = image("same.jpg")
        assertEquals(2, listOf(user(current, current)).compactHistoricalMediaForRequest().topImages().size)
    }

    @Test fun `local image token estimate depends on count rather than compressed bytes or pixel dimensions`() {
        val images = listOf(user(image("tiny.jpg", 1024), image("large.jpg"), image("larger.jpg", 20 * mib)))
        assertEquals(3072, estimateRequestCategories(images)["IMAGE"])
        val old = (images + UIMessage.user("Next")).compactHistoricalMediaForRequest()
        assertEquals(1024, estimateRequestCategories(old)["IMAGE"])
    }
}
