package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.db.entity.ChatImageToolTaskEntity
import me.rerere.rikkahub.data.model.ImageGenerationRequestState
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.*
import org.junit.Test
import kotlin.uuid.Uuid

class ImageTaskCompletionTest {
    private val conversation = Uuid.random()
    private val user = UIMessage.user("生成一张灯塔的图片，并介绍水彩画法")
    private val response = UIMessage.assistant("图片还在生成，先介绍画法。")
    private val call = UIMessagePart.Tool("generate", CHAT_IMAGE_TOOL_NAME, """{"prompt":"watercolor lighthouse"}""",
        metadata = buildJsonObject { put("thoughtSignature", "opaque") })
    private val request = ChatImageToolRequest("model", "provider", "Image model", "Provider", "hash", ImageGenerationRequestState())
    private fun task(status: String = "running", allowBackground: Boolean = false) = ChatImageToolTaskEntity(
        imageToolTaskId(conversation.toString(), response.id.toString(), call.toolCallId),
        conversation.toString(), response.id.toString(), user.id.toString(), call.toolCallId,
        imageToolHash(call.input), user.toText(), "watercolor lighthouse",
        JsonInstant.encodeToString(request.copy(allowBackgroundCompletion = allowBackground)),
        status = status, imagesJson = if (status == "succeeded") """["file:///saved.png"]""" else "[]",
        createdAt = 1000, updatedAt = 2000,
    )
    private fun messages(observed: ChatImageToolTaskEntity = task()) = listOf(user,
        response.copy(parts = response.parts + call.copy(output = imageTaskResult(observed))))
    private fun status(output: List<UIMessagePart>) = JsonInstant.parseToJsonElement(
        (output.first() as UIMessagePart.Text).text).jsonObject

    @Test fun `finishing text waits for running images then delivers the real terminal result once`() = runBlocking {
        val running = task()
        val release = CompletableDeferred<Unit>()
        val waiting = CompletableDeferred<Unit>()
        var reads = 0
        var waits = 0
        var current = running
        val guard = ImageTurnCompletionGuard({ reads++; current }) { id, owner ->
            assertEquals(running.id, id); assertEquals(conversation, owner)
            waits++; release.await(); current = task("succeeded"); imageTaskResult(current)
        }
        val update = async(start = CoroutineStart.UNDISPATCHED) {
            guard.beforeFinish(conversation, messages()) { waiting.complete(Unit) }
        }
        waiting.await()
        assertFalse(update.isCompleted)
        release.complete(Unit)
        val final = withTimeout(5000) { update.await() }!!
        assertEquals("succeeded", status(final.output)["status"]!!.jsonPrimitive.content)
        val updated = messages().withImageCompletion(final)
        assertNull(guard.beforeFinish(conversation, updated) { error("Already observed") })
        assertEquals(1, waits); assertEquals(2, reads)
    }

    @Test fun `only explicit background permission bypasses the completion gate`() = runBlocking {
        val allowed = task(allowBackground = true)
        val guard = ImageTurnCompletionGuard({ allowed }) { _, _ -> error("Must not wait") }
        assertNull(guard.beforeFinish(conversation, messages(allowed)) { error("Must not wait") })
        assertTrue(status(imageTaskResult(allowed))["allow_background_completion"]!!.jsonPrimitive.boolean)
        assertFalse(request.allowBackgroundCompletion)
    }

    @Test fun `completed failed stopped and unknown tasks refresh stale running status without resubmission`() = runBlocking {
        for (state in listOf("succeeded", "partial", "failed", "cancelled", "unknown", "expired")) {
            val saved = task(state)
            val guard = ImageTurnCompletionGuard({ saved }) { _, _ -> imageTaskResult(saved) }
            val update = guard.beforeFinish(conversation, messages()) { error("Already terminal") }!!
            assertEquals(state, status(update.output)["status"]!!.jsonPrimitive.content)
            assertTrue(status(update.output)["is_terminal"]!!.jsonPrimitive.boolean)
            assertNull(guard.beforeFinish(conversation, messages(saved)) { error("Must not wait") })
        }
    }

    @Test fun `terminal progress query counts as observed and prevents a redundant continuation`() = runBlocking {
        val saved = task("succeeded")
        val queried = messages() + UIMessage.assistant("").copy(parts = listOf(UIMessagePart.Tool(
            "status", IMAGE_STATUS_TOOL_NAME, """{"task_id":"${saved.id}"}""", output = imageTaskResult(saved))))
        val guard = ImageTurnCompletionGuard({ saved }) { _, _ -> error("Already observed") }
        assertNull(guard.beforeFinish(conversation, queried) { error("Must not wait") })
    }

    @Test fun `old turns missing tasks and unexecuted approvals do not hold unrelated responses`() = runBlocking {
        var reads = 0
        val guard = ImageTurnCompletionGuard({ reads++; task() }) { _, _ -> error("Wrong turn") }
        assertNull(guard.beforeFinish(conversation, messages() + UIMessage.user("另一个问题")) { error("Wrong turn") })
        assertNull(guard.beforeFinish(conversation, listOf(user, response.copy(parts = listOf(call)))) { error("Pending") })
        assertEquals(0, reads)
        val missing = ImageTurnCompletionGuard({ null }) { _, _ -> error("Deleted task") }
        assertNull(missing.beforeFinish(conversation, messages()) { error("Deleted task") })
        val pending = ImageTurnCompletionGuard({ task("approved") }) { _, _ -> error("Not started") }
        assertNull(pending.beforeFinish(conversation, messages()) { error("Not started") })
    }

    @Test fun `altered call or foreign owner cannot receive or wait for image results`() = runBlocking {
        val guard = ImageTurnCompletionGuard({ task() }) { _, _ -> error("Unauthorized") }
        val changed = messages().map { message -> message.copy(parts = message.parts.map { part ->
            if (part is UIMessagePart.Tool) part.copy(input = """{"prompt":"changed"}""") else part
        }) }
        assertTrue(runCatching { guard.beforeFinish(conversation, changed) {} }.isFailure)
        assertTrue(runCatching { guard.beforeFinish(Uuid.random(), messages()) {} }.isFailure)
    }

    @Test fun `refresh keeps text call ids provider metadata and message count intact`() {
        val old = messages()
        val update = ImageCompletionUpdate(task().id, imageTaskResult(task("succeeded")))
        val refreshed = old.withImageCompletion(update)
        assertEquals(old.size, refreshed.size)
        assertEquals(old.first(), refreshed.first())
        assertEquals(old.last().toText(), refreshed.last().toText())
        val tool = refreshed.last().getTools().single()
        assertEquals(call.toolCallId, tool.toolCallId); assertEquals(call.metadata, tool.metadata)
        assertTrue(tool.output.any { it is UIMessagePart.Image })
        assertEquals("running", status(old.last().getTools().single().output)["status"]!!.jsonPrimitive.content)
    }

    @Test fun `bounded observation times out locally and the image task can still finish`() = runBlocking {
        val observed = MutableStateFlow<ChatImageToolTaskEntity?>(task())
        assertFalse(waitForImageTaskCompletion(observed, 20))
        assertEquals("running", observed.value!!.status)
        observed.value = task("succeeded")
        assertTrue(waitForImageTaskCompletion(observed, 1000))
        assertEquals("succeeded", observed.value!!.status)
    }

    @Test fun `waiting observes saved completion and cancelling a waiter does not cancel image work`() = runBlocking {
        val observed = MutableStateFlow<ChatImageToolTaskEntity?>(task("queued"))
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { waitForImageTaskCompletion(observed, null) }
        assertFalse(waiting.isCompleted)
        observed.value = task("running")
        waiting.cancelAndJoin()
        assertEquals("running", observed.value!!.status)
        val next = async(start = CoroutineStart.UNDISPATCHED) { waitForImageTaskCompletion(observed, null) }
        observed.value = task("unknown")
        assertTrue(withTimeout(5000) { next.await() })
    }

    @Test fun `status exposes elapsed time partial image count and completion without implying image vision`() {
        val running = task().copy(imagesJson = """["file:///partial.png"]""")
        val payload = status(imageTaskResult(running, now = 4500))
        assertEquals(3, payload["elapsed_seconds"]!!.jsonPrimitive.int)
        assertEquals(1, payload["image_count"]!!.jsonPrimitive.int)
        assertFalse(payload["is_terminal"]!!.jsonPrimitive.boolean)
        assertEquals(0, status(imageTaskResult(running, now = 0))["elapsed_seconds"]!!.jsonPrimitive.int)
        assertTrue(status(imageTaskResult(task("succeeded")))["instruction"]!!.jsonPrimitive.content.contains("after inspecting"))
    }
}
