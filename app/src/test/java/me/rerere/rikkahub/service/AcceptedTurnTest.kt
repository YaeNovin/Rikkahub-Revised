package me.rerere.rikkahub.service

import kotlinx.coroutines.*
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

class AcceptedTurnTest {
    @Test fun `cancelled queued approval cannot hide an unfinished writer from the next approval`() = runBlocking {
        val dispatcher = QueuedDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val id = Uuid.random()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {})
        val cleanup = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        try {
            val first = session.enqueueApproval {
                try { awaitCancellation() }
                finally { withContext(NonCancellable) { cleanup.await(); events += "first saved" } }
            }
            dispatcher.drain()
            val queued = session.enqueueApproval { fail("Stopped queued approval must not execute") }
            session.cancelGeneration()
            dispatcher.drain()
            assertTrue(queued.isCompleted)
            assertFalse(first.isCompleted)
            val next = session.enqueueApproval { events += "next saved" }
            dispatcher.drain()
            assertFalse("A cancelled queue head must not bypass writer cleanup", next.isCompleted)
            assertTrue(events.isEmpty())
            cleanup.complete(Unit)
            dispatcher.drain()
            assertEquals(listOf("first saved", "next saved"), events)
            assertTrue(next.isCompleted)
        } finally {
            cleanup.complete(Unit)
            dispatcher.drain()
            scope.cancel()
            dispatcher.drain()
        }
    }

    private class QueuedDispatcher : CoroutineDispatcher() {
        private val tasks = ConcurrentLinkedQueue<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { tasks.add(block) }
        fun drain() { while (true) (tasks.poll() ?: return).run() }
    }

    @Test fun `consecutive approvals wait for suspended persistence and never cancel an earlier decision`() = runBlocking {
        scenario { session ->
            val started = CompletableDeferred<Unit>()
            val disk = CompletableDeferred<Unit>()
            val events = mutableListOf<String>()
            val first = session.enqueueApproval {
                started.complete(Unit)
                disk.await()
                events += "first saved"
            }
            started.await()
            val second = session.enqueueApproval { events += "second saved" }
            assertFalse(first.isCancelled)
            assertFalse(second.isCompleted)
            disk.complete(Unit)
            second.join()
            assertEquals(listOf("first saved", "second saved"), events)
        }
    }

    @Test fun `one stop cancels queued approvals and waits for writer cleanup before the next send`() = runBlocking {
        scenario { session ->
            val started = CompletableDeferred<Unit>()
            val cleanup = CompletableDeferred<Unit>()
            val saved = CompletableDeferred<Unit>()
            val committed = CompletableDeferred<Unit>()
            val first = session.enqueueApproval {
                try { started.complete(Unit); awaitCancellation() }
                finally { withContext(NonCancellable) { cleanup.await(); saved.complete(Unit) } }
            }
            started.await()
            val second = session.enqueueApproval { fail("Stopped queued approval must not execute") }
            session.cancelGeneration()
            assertNull(session.generationJob.value)
            assertTrue(first.isCancelled)
            assertTrue(second.isCancelled)
            assertFalse(saved.isCompleted)
            val next = session.launchAcceptedTurn({
                check(saved.isCompleted) { "The next commit overtook writer cleanup" }
                committed.complete(Unit)
            }, {}, { committed.completeExceptionally(it) })
            cleanup.complete(Unit)
            committed.await()
            next.join()
            assertTrue(first.isCompleted)
            assertTrue(second.isCompleted)
        }
    }

    @Test fun `native search override prevents duplicate external search but compatible relays keep their route`() {
        val model = me.rerere.ai.provider.Model(modelId = "gemini-3.8-flash")
        val assistant = me.rerere.rikkahub.data.model.Assistant(enableWebSearch = true,
            geminiOptions = me.rerere.ai.provider.GeminiGenerationOptions(search = me.rerere.ai.provider.GeminiSearchOptions(enabled = true)))
        assertFalse(shouldUseExternalWebSearch(assistant, model, nativeGoogle = true))
        assertTrue(shouldUseExternalWebSearch(assistant, model, nativeGoogle = false))
        assertTrue(shouldUseExternalWebSearch(assistant.copy(geminiOptions = assistant.geminiOptions.copy(
            search = assistant.geminiOptions.search.copy(enabled = false))), model.copy(tools = setOf(me.rerere.ai.provider.BuiltInTools.Search)), nativeGoogle = true))
    }

    @Test fun `accepted input is visible while the previous generation still owns the durable snapshot`() = runBlocking {
        scenario { session ->
            val oldAnswer = UIMessage.assistant("old answer")
            session.state.value = session.state.value.copy(messageNodes = listOf(MessageNode.of(oldAnswer)))
            val input = UIMessage.user("new input")
            session.acceptUserMessage(input)
            val display = session.state.value.withPendingUserMessages(session.pendingUserMessages.value)
            assertEquals(listOf(oldAnswer.id, input.id), display.currentMessages.map { it.id })
            assertEquals(listOf(oldAnswer.id), session.state.value.currentMessages.map { it.id })
            session.state.value = display
            assertEquals(2, session.state.value.withPendingUserMessages(session.pendingUserMessages.value).messageNodes.size)
            session.finishUserMessageCommit(input.id)
            assertTrue(session.pendingUserMessages.value.isEmpty())
            assertEquals(display, session.state.value.withPendingUserMessages(session.pendingUserMessages.value))
        }
    }

    private suspend fun scenario(block: suspend (ConversationSession) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val id = Uuid.random()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {})
        try { withTimeout(5000) { block(session) } } finally { scope.cancel() }
    }

    @Test fun `stop during slow initialization still commits accepted user input once`() = runBlocking {
        scenario { session ->
            val ready = CompletableDeferred<Unit>()
            val load = CompletableDeferred<Unit>()
            val saved = CompletableDeferred<Unit>()
            val answers = AtomicInteger()
            val job = session.launchAcceptedTurn(commit = {
                ready.complete(Unit)
                load.await()
                session.state.value = session.state.value.copy(messageNodes = listOf(MessageNode.of(UIMessage.user("accepted"))))
                saved.complete(Unit)
            }, generate = { answers.incrementAndGet() }, onError = { throw AssertionError(it) })
            ready.await()
            session.cancelGeneration()
            assertNull(session.generationJob.value)
            job.join()
            assertTrue(session.isInUse)
            load.complete(Unit)
            saved.await()
            assertEquals("accepted", session.state.value.currentMessages.single().toText())
            assertEquals(0, answers.get())
        }
    }

    @Test fun `user message is visible during a slow disk commit and survives stop`() = runBlocking {
        scenario { session ->
            val visible = CompletableDeferred<Unit>()
            val disk = CompletableDeferred<Unit>()
            val saved = CompletableDeferred<Unit>()
            val job = session.launchAcceptedTurn(commit = {
                session.state.value = session.state.value.copy(messageNodes = listOf(MessageNode.of(UIMessage.user("visible before disk"))))
                visible.complete(Unit)
                disk.await()
                saved.complete(Unit)
            }, generate = { fail("A stopped answer must not start") }, onError = { throw AssertionError(it) })
            visible.await()
            assertEquals("visible before disk", session.state.value.currentMessages.single().toText())
            session.cancelGeneration()
            job.join()
            disk.complete(Unit)
            saved.await()
            assertEquals(1, session.state.value.messageNodes.size)
        }
    }

    @Test fun `one stop acknowledges immediately while old generation finalizes and next send waits`() = runBlocking {
        scenario { session ->
            val started = CompletableDeferred<Unit>()
            val cleanup = CompletableDeferred<Unit>()
            val ended = CompletableDeferred<Unit>()
            val next = CompletableDeferred<Unit>()
            val first = session.launchAcceptedTurn({}, {
                try { started.complete(Unit); awaitCancellation() }
                finally { withContext(NonCancellable) { cleanup.await(); ended.complete(Unit) } }
            }, { throw AssertionError(it) })
            started.await()
            session.cancelGeneration()
            assertNull(session.generationJob.value)
            assertFalse(first.isCompleted)
            repeat(4) { session.cancelGeneration() }
            val second = session.launchAcceptedTurn({
                assertTrue(ended.isCompleted)
                next.complete(Unit)
            }, {}, { throw AssertionError(it) })
            assertSame(second, session.generationJob.value)
            assertFalse(next.isCompleted)
            cleanup.complete(Unit)
            next.await()
            second.join()
        }
    }

    @Test fun `rapid stopped sends commit in acceptance order without duplicates`() = runBlocking {
        scenario { session ->
            val gate = CompletableDeferred<Unit>()
            val complete = CompletableDeferred<Unit>()
            val accepted = mutableListOf<Int>()
            repeat(30) { index ->
                session.launchAcceptedTurn({
                    gate.await()
                    accepted.add(index)
                    if (index == 29) complete.complete(Unit)
                }, {}, { throw AssertionError(it) })
                session.cancelGeneration()
            }
            gate.complete(Unit)
            complete.await()
            assertEquals((0..29).toList(), accepted)
        }
    }
}
