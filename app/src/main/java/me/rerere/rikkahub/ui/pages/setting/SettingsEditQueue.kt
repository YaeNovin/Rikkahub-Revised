package me.rerere.rikkahub.ui.pages.setting

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.datastore.Settings

/** Publish user intent immediately and persist edits in interaction order. */
internal class SettingsEditQueue(
    scope: CoroutineScope,
    private val saved: StateFlow<Settings>,
    private val persist: suspend ((Settings) -> Settings) -> Unit,
    private val onFailure: (Exception) -> Unit,
) {
    val state = MutableStateFlow(saved.value)
    private val queueScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private val edits = Channel<(Settings) -> Settings>(Channel.UNLIMITED)
    private var pending = 0

    init {
        queueScope.launch { saved.collect { if (pending == 0) state.value = it } }
        queueScope.launch {
            for (edit in edits) {
                try { persist(edit) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { onFailure(error) }
                finally {
                    pending--
                    if (pending == 0) state.value = saved.value
                }
            }
        }.invokeOnCompletion { edits.close() }
    }

    fun submit(transform: (Settings) -> Settings) {
        val before = state.value
        if (before.init) return
        val edited = transform(before)
        if (edited == before) return
        pending++
        state.value = edited
        if (edits.trySend(transform).isFailure) {
            pending--
            if (pending == 0) state.value = saved.value
        }
    }

    internal fun close() {
        edits.close()
        queueScope.cancel()
    }
}
