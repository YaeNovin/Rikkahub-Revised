package me.rerere.rikkahub.ui.components.richtext

/** Guard lives with the conversation VM, so recomposition cannot reset a tap burst. */
internal class CandidateSendGate(private val clock: () -> Long) {
    private var acceptedAt: Long? = null

    @Synchronized
    fun send(selection: CandidateSelection, available: Boolean, sendText: (String) -> Unit): Boolean {
        if (!available) return false
        val text = selection.message() ?: return false
        val now = clock()
        if (acceptedAt?.let { now - it in 0 until 800 } == true) return false
        acceptedAt = now
        sendText(text)
        return true
    }
}
