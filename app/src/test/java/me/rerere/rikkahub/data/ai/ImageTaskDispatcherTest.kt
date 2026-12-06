package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.*
import me.rerere.rikkahub.data.db.entity.ChatImageToolTaskEntity
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ImageTaskDispatcherTest {
    private fun result(id: String) = ChatImageToolTaskEntity(id, "conversation", "message", "source", "call", "hash", "prompt", "prompt", "{}", status = "succeeded", createdAt = 0, updatedAt = 0)

    @Test fun `ending or cancelling text work does not cancel background images`() = runBlocking {
        val app = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val dispatcher = ImageTaskDispatcher(app)
            val release = CompletableDeferred<Unit>()
            val accepted = CompletableDeferred<Deferred<ChatImageToolTaskEntity>>()
            val text = launch {
                accepted.complete(dispatcher.submit("image", "conversation") { release.await(); result("image") })
                awaitCancellation()
            }
            val image = accepted.await()
            text.cancelAndJoin()
            assertTrue(dispatcher.isRunning("conversation")); assertTrue(image.isActive)
            release.complete(Unit)
            assertEquals("succeeded", withTimeout(5000) { image.await() }.status)
        } finally { app.cancel() }
    }

    @Test fun `multiple image tasks remain independently owned and bounded`() = runBlocking {
        val app = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val dispatcher = ImageTaskDispatcher(app)
            val active = AtomicInteger(); val peak = AtomicInteger()
            val release = CompletableDeferred<Unit>(); val twoStarted = CompletableDeferred<Unit>()
            suspend fun generate(id: String): ChatImageToolTaskEntity {
                val count = active.incrementAndGet(); peak.updateAndGet { maxOf(it, count) }
                if (count == 2) twoStarted.complete(Unit)
                try { release.await(); return result(id) } finally { active.decrementAndGet() }
            }
            val first = dispatcher.submit("first", "conversation") { generate("first") }
            assertSame(first, dispatcher.submit("first", "conversation") { error("Duplicate launch") })
            val second = dispatcher.submit("second", "conversation") { generate("second") }
            val third = dispatcher.submit("third", "conversation") { generate("third") }
            withTimeout(5000) { twoStarted.await() }
            assertEquals(2, active.get()); dispatcher.cancel("first")
            first.join(); assertTrue(dispatcher.isRunning("conversation"))
            release.complete(Unit); withTimeout(5000) { second.await(); third.await() }
            assertEquals(2, peak.get())
        } finally { app.cancel() }
    }

    @Test fun `cancelling a wait and an individual failed image cannot stop other application jobs`() = runBlocking {
        val appJob = SupervisorJob(); val app = CoroutineScope(appJob + Dispatchers.Default)
        try {
            val dispatcher = ImageTaskDispatcher(app)
            val release = CompletableDeferred<Unit>()
            val image = dispatcher.submit("image", "conversation") { release.await(); result("image") }
            val waiting = launch { dispatcher.await("image") }
            waiting.cancelAndJoin(); assertTrue(image.isActive)
            val failed = dispatcher.submit("failed", "other") { error("Fixture failure") }
            assertTrue(runCatching { failed.await() }.isFailure)
            assertTrue(appJob.isActive); assertTrue(image.isActive)
            release.complete(Unit); assertEquals("succeeded", image.await().status)
        } finally { app.cancel() }
    }
}
