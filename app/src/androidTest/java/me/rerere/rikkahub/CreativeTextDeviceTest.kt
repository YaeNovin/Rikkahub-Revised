package me.rerere.rikkahub

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.ui.components.richtext.*
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import org.junit.*
import org.junit.Assert.*
import org.koin.android.ext.android.get
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** Production native JS and native Markdown, synthetic inputs, isolated package. */
class CreativeTextDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var host: ComponentActivity
    private var source by mutableStateOf("")
    private var dark by mutableStateOf(false)
    private var large by mutableStateOf(false)
    private var streaming by mutableStateOf(false)
    private var available = true
    private var clock = 1000L
    private val gate = CandidateSendGate { clock }
    private val selected = CopyOnWriteArrayList<String>()
    private val uris = CopyOnWriteArrayList<String>()
    private var onSend: (String) -> Unit = {}
    private val draft = ChatInputState()

    @Before fun launch() {
        check(context.packageName.endsWith(".creativetextqa") || context.packageName.endsWith(".assistanttoolsqa"))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W -f 0x10008000 -n ${context.packageName}/androidx.activity.ComponentActivity"
        )).use { it.readBytes() }
        val deadline = android.os.SystemClock.elapsedRealtime() + 15000
        while (!::host.isInitialized && android.os.SystemClock.elapsedRealtime() < deadline) {
            instrumentation.runOnMainSync {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<ComponentActivity>().firstOrNull()?.let { host = it }
            }
            Thread.sleep(100)
        }
        check(::host.isInitialized)
        draft.setMessageText("保留草稿 + # []")
        draft.messageContent = listOf(UIMessagePart.Text("fixture-attachment-metadata"))
        compose.runOnUiThread { host.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalSettings provides Settings(), LocalDarkMode provides dark,
                LocalRichTextStreaming provides streaming,
                LocalDensity provides Density(density.density, if (large) 1.4f else 1f),
                LocalCandidateSender provides { selection -> gate.send(selection, available) { text -> selected.add(text); onSend(text) } },
                LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) { uris.add(uri) } },
            ) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp).verticalScroll(rememberScrollState()).testTag("prose")) {
                        MarkdownBlock(source, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp))
                    } }
                }
            }
        } }
    }
    @After fun close() { if (::host.isInitialized) instrumentation.runOnMainSync { host.finish() } }

    private fun request(engine: String, extra: String = "") = parseTextGenerationRequest(Json.parseToJsonElement(
        """{"engine":"$engine","seed":"世界.设备.1","purpose":"人物姓名","count":2$extra}"""))
    private fun screenshot(name: String) {
        compose.waitForIdle()
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val directory = File(context.filesDir, "creative-text").apply { mkdirs() }
        try { File(directory,"$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) } }
        finally { bitmap.recycle() }
    }
    private fun tapWord(word: String) {
        compose.waitUntil(15000) { compose.onAllNodesWithText(word, substring = true).fetchSemanticsNodes().isNotEmpty() }
        val node = compose.onAllNodesWithText(word, substring = true).onFirst()
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        val index = layout.layoutInput.text.text.indexOf(word)
        val rectangle = layout.getBoundingBox(index)
        node.performTouchInput { click(Offset(rectangle.center.x, rectangle.center.y)) }
        compose.waitForIdle()
    }

    @Test fun bundledNativeEnginesAndLexiconWorldScopeWorkOffline() = runBlocking {
        val runtime = TextGenerationRuntime(context)
        val results = mutableListOf<JsonObject>()
        for (culture in listOf("dwarvish","elvish","orcish","halfling","draconic")) {
            val input = request("lexicon", ",\"kind\":\"full\",\"culture\":\"$culture\"")
            val output = runtime.generate(input)
            assertEquals(output, runtime.generate(input))
            output["items"]!!.jsonArray.forEach { item ->
                val value=item.jsonObject
                assertEquals(value["given"]!!.jsonObject["language"],value["surname"]!!.jsonObject["language"])
                assertTrue(value["parts"]!!.jsonArray.isNotEmpty())
            }
            results += output
        }
        val words = runtime.generate(request("lexicon", ",\"kind\":\"word\",\"meanings\":[\"river\",\"stone\"]"))
        val others = runtime.generate(request("lexicon", ",\"kind\":\"word\",\"meanings\":[\"river\",\"stone\"],\"entity_ids\":[\"other:1\",\"other:2\"],\"glosses\":{\"river\":\"河\",\"stone\":\"石\"}"))
        assertEquals(words["items"]!!.jsonArray.map { it.jsonObject["text"] },others["items"]!!.jsonArray.map { it.jsonObject["text"] })
        assertEquals("河",others["items"]!!.jsonArray[0].jsonObject["meaning"]!!.jsonPrimitive.content)
        assertTrue(runtime.generate(request("langgen"))["items"]!!.jsonArray.isNotEmpty())
        assertTrue(runtime.generate(request("tracery", ",\"grammar\":{\"origin\":\"#[hero:#名字#]故事#\",\"名字\":[\"青岚\",\"星禾\"],\"故事\":\"#hero#来到森林，#hero#带来诗。\"}"))["items"]!!.jsonArray.isNotEmpty())
        File(context.filesDir,"creative-text").mkdirs()
        File(context.filesDir,"creative-text/native-results.json").writeText(JsonArray(results).toString())
    }

    @Test fun candidateTouchSendsOncePersistsAndPreservesDraftAcrossThemes() = runBlocking {
        val runtime = TextGenerationRuntime(context)
        val result = runtime.generate(request("lexicon"))
        val words = result["items"]!!.jsonArray.map { it.jsonObject["text"]!!.jsonPrimitive.content }
        val id = Uuid.random()
        val service = host.get<ChatService>()
        val repository = host.get<ConversationRepository>()
        service.initializeConversation(id, updateSelection = false)
        service.addConversationReference(id)
        onSend = { text -> service.sendMessage(id,listOf(UIMessagePart.Text(text)),answer = false) }
        try {
            compose.runOnUiThread { source = creativeTextMarkdown("人物姓名",words) }
            compose.waitUntil(15000) { compose.onAllNodesWithText("生成候选").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("生成候选").performClick()
            compose.waitUntil(15000) { compose.onAllNodesWithText(words[0],substring = true).fetchSemanticsNodes().isNotEmpty() }
            for (night in listOf(false,true)) {
                compose.runOnUiThread { dark=night; large=night }
                compose.waitForIdle(); screenshot(if(night) "dark-large" else "light")
            }
            tapWord(words[0]); tapWord(words[0])
            assertEquals(1,selected.size)
            val expected="已选择「${words[0]}」作为人物姓名。"
            assertEquals(expected,selected.single())
            withTimeout(10000) {
                while (repository.getConversationById(id)?.currentMessages?.count { it.toText()==expected } != 1) delay(25)
            }
            assertEquals("保留草稿 + # []",draft.textContent.text.toString())
            assertEquals(listOf(UIMessagePart.Text("fixture-attachment-metadata")),draft.messageContent)
            compose.onNodeWithText("生成候选").performClick()
            compose.onAllNodesWithText(words[0],substring = true).assertCountEquals(0)
            compose.onNodeWithText("生成候选").performClick()
            compose.onNodeWithTag("prose").performTouchInput { swipeUp(); swipeDown() }
            assertEquals(1,selected.size)
        } finally {
            service.removeConversationReference(id)
            repository.getConversationById(id)?.let { repository.deleteConversation(it) }
        }
    }

    @Test fun streamingBusyAndOrdinaryLinksNeverSendCandidates() {
        compose.runOnUiThread { source = creativeTextMarkdown("名字",listOf("青岚")); streaming=true }
        compose.waitUntil(15000) { compose.onAllNodesWithText("生成候选").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("生成候选").performClick(); tapWord("青岚")
        assertTrue(selected.isEmpty())
        compose.runOnUiThread { streaming=false; available=false }
        tapWord("青岚"); assertTrue(selected.isEmpty())
        compose.runOnUiThread { source="[普通标记](#rk-candidate)" }
        tapWord("普通标记")
        assertEquals(listOf("#rk-candidate"),uris.toList()); assertTrue(selected.isEmpty())
    }
}
