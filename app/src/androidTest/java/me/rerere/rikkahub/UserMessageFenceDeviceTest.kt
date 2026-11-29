package me.rerere.rikkahub

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.ui.components.message.MessagePartsBlock
import me.rerere.rikkahub.ui.components.message.LocalMessageCitationContext
import me.rerere.rikkahub.ui.components.message.MessageCitationContext
import me.rerere.rikkahub.ui.components.message.messageCitationPreview
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import org.junit.*
import org.junit.Assert.*
import java.io.File
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/** Sends only into an isolated local UI fixture; no provider or personal conversation is used. */
class UserMessageFenceDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var host: ComponentActivity
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private var dark by mutableStateOf(false)
    private var draft by mutableStateOf("")
    private var sent by mutableStateOf("")
    private var sentCount = 0

    @Before fun launch() {
        check(instrumentation.targetContext.packageName.endsWith(".citationqa"))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W --user 0 -f 0x10008000 -n ${instrumentation.targetContext.packageName}/androidx.activity.ComponentActivity"
        )).use { it.readBytes() }
        val deadline = android.os.SystemClock.elapsedRealtime() + 15000
        while (!::host.isInitialized && android.os.SystemClock.elapsedRealtime() < deadline) {
            instrumentation.runOnMainSync {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .filterIsInstance<ComponentActivity>().firstOrNull()?.let { host = it }
            }
            Thread.sleep(100)
        }
        check(::host.isInitialized)
        compose.runOnUiThread { host.setContent {
            val navigator = remember { Navigator(mutableListOf()) }
            val toaster = com.dokar.sonner.rememberToasterState()
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                CompositionLocalProvider(LocalSettings provides Settings(displaySetting = DisplaySetting(codeBlockAutoCollapse = false)),
                    LocalDarkMode provides dark, LocalNavController provides navigator, LocalToaster provides toaster) {
                    Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
                        Text("离线发送渲染测试", style = MaterialTheme.typography.titleSmall)
                        Button(onClick = { sent = draft; draft = "" }, modifier = Modifier.testTag("fixture-send")) { Text("发送测试消息") }
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                            if (sent.isNotEmpty()) MessagePartsBlock(assistant = null, role = MessageRole.USER,
                                model = null, hazeState = null, parts = listOf(UIMessagePart.Text(sent)),
                                annotations = emptyList(), loading = false)
                        }
                    } }
                }
            }
        } }
    }

    @After fun close() { if (::host.isInitialized) instrumentation.runOnMainSync { host.finish() } }

    private fun send(source: String) {
        val marker = "ui-turn-${++sentCount}"
        compose.runOnIdle { draft = "$marker\n\n$source" }
        compose.onNodeWithTag("fixture-send").performClick()
        compose.waitUntil(10000) {
            compose.onAllNodesWithText(marker, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun capture(name: String) {
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "user-fence-qa").apply { mkdirs() }
        try { directory.resolve("$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        finally { bitmap.recycle() }
    }

    @Test fun sentMultilingualTextAndHalfWidthSymbolsNeverCreatePlaintextPanels() {
        val seed = kotlin.random.Random(20261129)
        for (theme in listOf(false, true)) for (html in listOf(false, true)) {
            compose.runOnIdle { dark = theme }
            val suffix = if (html) "\n\n<b>格式化片段</b>" else ""
            val source = "fence-check-${seed.nextInt(10000)}\nreturn to Tokyo (東京);\nclass discussion: API -> UI;\nList<String> Demo<T>;\n" +
                "Français: déjà vu; Español: ¿qué tal?\n日本語: こんにちは (test);\n    continuation (A) [B] {C};$suffix"
            send(source)
            compose.onAllNodesWithTag("highlight-code-block", useUnmergedTree = true).assertCountEquals(0)
            compose.onAllNodesWithText("plaintext", useUnmergedTree = true).assertCountEquals(0)
            compose.onNodeWithText("return to Tokyo", substring = true).assertExists()
            compose.onNodeWithText("List<String>", substring = true).assertExists()
            capture("multilingual-${if (theme) "dark" else "light"}-${if (html) "html" else "native"}")
        }
    }

    @Test fun onlyExplicitStandardFencesCreateCodePanelsAfterSending() {
        for (theme in listOf(false, true)) for (fence in listOf("```", "~~~")) {
            compose.runOnIdle { dark = theme }
            send("fence-check\n\n${fence}plaintext\nEnglish (A);\n$fence")
            compose.waitUntil(10000) { compose.onAllNodesWithTag("highlight-code-block", useUnmergedTree = true).fetchSemanticsNodes().size == 1 }
            compose.onNodeWithTag("highlight-code-block", useUnmergedTree = true).assertIsDisplayed()
            capture("explicit-${if (theme) "dark" else "light"}-${if (fence == "```") "backticks" else "tildes"}")
            send("fence-check\n\n    return to ordinary English (A);\n    next item (B);")
            compose.waitUntil(10000) { compose.onAllNodesWithTag("highlight-code-block", useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
        }
    }

    @Test fun realMessagePartsCitationWaitsForTheBubbleActionBeforeScrolling() {
        val original = UIMessage.user("旧消息引用片段，含 English (A);")
        val reply = UIMessage.assistant("引用[citation:message:${original.id}]")
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = listOf(
            MessageNode(messages = listOf(original)), MessageNode(messages = listOf(reply))))
        var observed: LazyListState? = null
        var jumped = false
        compose.runOnUiThread { host.setContent {
            val state = rememberLazyListState(initialFirstVisibleItemIndex = 1)
            val scope = rememberCoroutineScope()
            val navigator = remember { Navigator(mutableListOf()) }
            SideEffect { observed = state }
            val references = remember { MessageCitationContext(
                resolve = { id -> messageCitationPreview(conversation, id) },
                jump = { id ->
                    val index = conversation.messageNodes.indexOfFirst { it.currentMessage.id.toString() == id }
                    assertEquals(0, index); jumped = true; scope.launch { state.scrollToItem(index) }
                }) }
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(LocalSettings provides Settings(), LocalDarkMode provides true,
                    LocalNavController provides navigator, LocalMessageCitationContext provides references) {
                    Surface { LazyColumn(state = state, modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
                        itemsIndexed(conversation.messageNodes) { index, node ->
                            Column(Modifier.height(1000.dp).then(if (index == 0) Modifier.testTag("original-message") else Modifier)) {
                                MessagePartsBlock(null, node.role, null, null, node.currentMessage.parts, emptyList(), false)
                            }
                        }
                    } }
                }
            }
        } }
        compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("引用 1").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("引用 1").performClick()
        compose.onNodeWithTag("reference-bubble").assertIsDisplayed()
        compose.runOnIdle { assertFalse(jumped); assertEquals(1, observed!!.firstVisibleItemIndex) }
        capture("message-reference-bubble")
        compose.onNodeWithTag("reference-open-message").performClick()
        compose.waitUntil(10000) { jumped && observed?.firstVisibleItemIndex == 0 }
        compose.onNodeWithTag("original-message").assertIsDisplayed()
        capture("message-reference-jumped")
    }

    @Test fun realKnowledgeBadgeShowsExcerptBeforeOpeningTheExistingSourceSheet() {
        val citation = UIMessageAnnotation.KnowledgeCitation("fixture-missing-chunk", "fixture-missing-base", "fixture-missing-doc",
            "引用文档", "file:///fixture.pdf", "本条消息保存的引用摘录。", .9f, 3, 3, "测试章节")
        compose.runOnUiThread { host.setContent {
            val navigator = remember { Navigator(mutableListOf()) }
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(LocalSettings provides Settings(), LocalDarkMode provides true, LocalNavController provides navigator) {
                    Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
                        MessagePartsBlock(null, MessageRole.ASSISTANT, null, null,
                            listOf(UIMessagePart.Text("依据来源[citation:knowledge:${citation.chunkId}]")), listOf(citation), false)
                    } }
                }
            }
        } }
        compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("引用 1").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("引用 1").performClick()
        compose.onNodeWithTag("reference-bubble").assertIsDisplayed()
        compose.onAllNodesWithTag("knowledge-citation-source").assertCountEquals(0)
        capture("knowledge-reference-bubble")
        compose.onNodeWithTag("reference-open-knowledge").performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithTag("knowledge-citation-source").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("knowledge-citation-source").assertTextEquals(citation.excerpt)
        capture("knowledge-reference-deleted-source-fallback")
        compose.onNodeWithText("关闭").performClick()
    }
}
