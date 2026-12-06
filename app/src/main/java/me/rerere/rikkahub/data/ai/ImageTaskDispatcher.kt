package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import me.rerere.rikkahub.data.db.entity.ChatImageToolTaskEntity
import java.util.concurrent.ConcurrentHashMap

/** Application-owned work survives completion/cancellation of a text response.
 * Paid work is claimed in the database before it is submitted here. */
internal class ImageTaskDispatcher(private val scope: CoroutineScope) {
    private val taskScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private data class Active(val owner: String, val result: Deferred<ChatImageToolTaskEntity>)
    private val active = ConcurrentHashMap<String, Active>()
    private val mutation = Mutex()
    private val permits = Semaphore(2)

    fun isRunning(owner: String) = active.values.any { it.owner == owner && !it.result.isCompleted }

    suspend fun submit(id: String, owner: String, execute: suspend () -> ChatImageToolTaskEntity): Deferred<ChatImageToolTaskEntity> = mutation.withLock {
        active[id]?.let { return@withLock it.result }
        val work = taskScope.async(Dispatchers.IO, start = CoroutineStart.LAZY) { permits.withPermit { execute() } }
        val entry = Active(owner, work)
        active[id] = entry
        work.invokeOnCompletion { active.remove(id, entry) }
        work.start()
        work
    }

    suspend fun await(id: String): ChatImageToolTaskEntity? = active[id]?.result?.await()
    fun cancel(id: String) { active[id]?.result?.cancel() }
}
