package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withContext

@Composable
internal fun CandidateDetails(block: CandidateBlock, onClickCitation: (String) -> Unit) {
    val markdown by produceState(cachedCandidateMarkdown(block.markdown), block.markdown) {
        value = withContext(RichTextParsingDispatcher) {
            prepareCandidateMarkdown(block.markdown).also(::preloadNativeMarkdownFragment)
        }
    }
    var expanded by rememberSaveable(block.title, block.purpose) { mutableStateOf(false) }
    val sender by rememberUpdatedState(LocalCandidateSender.current)
    val streaming by rememberUpdatedState(LocalRichTextStreaming.current)
    val parentUriHandler = LocalUriHandler.current
    val handler = remember(block.purpose, parentUriHandler) {
        object : UriHandler {
            override fun openUri(uri: String) {
                if (uri.startsWith(CANDIDATE_URI)) {
                    val value = candidateValue(uri) ?: return
                    if (!streaming) sender?.invoke(CandidateSelection(value, block.purpose))
                } else parentUriHandler.openUri(uri)
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (expanded) "收起候选" else "展开候选") {
            expanded = !expanded
        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (expanded) "▼ " else "▶ ")
            Text(block.title, fontWeight = FontWeight.Medium)
        }
        if (expanded && markdown != null) {
            CompositionLocalProvider(LocalUriHandler provides handler, LocalCandidateLinkScope provides true) {
                MarkdownBlock(markdown!!, Modifier.fillMaxWidth().padding(start = 16.dp), onClickCitation = onClickCitation)
            }
        }
    }
}
