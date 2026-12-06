package me.rerere.rikkahub.data.ai

import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage

/** Only speech keeps automatic guidance. Other usage contracts are queried on demand.
 * Do not evaluate other callbacks here: some build large catalogs or read session state. */
internal fun automaticToolGuidance(tools: List<Tool>, model: Model, messages: List<UIMessage>): String =
    tools.filter { it.name == "text_to_speech" }
        .map { it.systemPrompt(model, messages) }
        .filter(String::isNotBlank)
        .joinToString("\n")
