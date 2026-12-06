package me.rerere.rikkahub

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.withCurrentCapabilityTools
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.CreativeTextToolSettings
import me.rerere.rikkahub.ui.context.*
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantLocalToolPage
import me.rerere.rikkahub.ui.theme.ColorMode
import me.rerere.rikkahub.ui.theme.RikkahubThemeContent
import org.junit.*
import org.junit.Assert.*
import org.koin.android.ext.android.get
import java.io.File
import kotlin.uuid.Uuid

/** Real settings page, persistent settings and native tools; no model requests. */
class AssistantToolsDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var host: ComponentActivity
    private lateinit var store: SettingsStore
    private lateinit var original: Settings
    private val fixture = Assistant(name = "Synthetic local tools QA", localTools = emptyList())
    private var dark by mutableStateOf(false)
    private var large by mutableStateOf(false)
    private var pageKey by mutableIntStateOf(0)

    @Before fun launch() = runBlocking {
        check(context.packageName.endsWith(".assistanttoolsqa"))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W -f 0x10008000 -n ${context.packageName}/androidx.activity.ComponentActivity"
        )).use { it.readBytes() }
        val deadline = android.os.SystemClock.elapsedRealtime() + 15000
        while (!::host.isInitialized && android.os.SystemClock.elapsedRealtime() < deadline) {
            instrumentation.runOnMainSync {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<ComponentActivity>()
                    .firstOrNull()?.let { host = it }
            }
            Thread.sleep(100)
        }
        check(::host.isInitialized)
        store = host.get()
        original = withTimeout(15000) { store.settingsFlow.first { !it.init } }
        store.update { it.copy(assistants = it.assistants + fixture) }
        withTimeout(15000) { store.settingsFlowRaw.first { settings -> settings.assistants.any { it.id == fixture.id } } }
        compose.runOnUiThread { host.setContent {
            val settings by store.settingsFlow.collectAsState()
            val density = LocalDensity.current
            val toaster = com.dokar.sonner.rememberToasterState()
            val nav = remember { Navigator(mutableListOf(Screen.AssistantLocalTool(fixture.id.toString()))) }
            CompositionLocalProvider(LocalSettings provides settings, LocalToaster provides toaster,
                LocalNavController provides nav,
                LocalDensity provides Density(density.density, if (large) 1.4f else 1f)) {
                RikkahubThemeContent(settings, if (dark) ColorMode.DARK else ColorMode.LIGHT) {
                    Surface(Modifier.fillMaxSize()) {
                        key(pageKey) { AssistantLocalToolPage(fixture.id.toString()) }
                    }
                }
            }
        } }
        compose.waitUntil(15000) { compose.onAllNodesWithTag("creative-tool-langgen").fetchSemanticsNodes().isNotEmpty() }
    }

    @After fun close() = runBlocking {
        if (::host.isInitialized) instrumentation.runOnMainSync { host.finish() }
        if (::store.isInitialized && ::original.isInitialized) store.update { it.copy(assistants = original.assistants) }
    }

    private suspend fun current() = withTimeout(10000) {
        store.settingsFlowRaw.first { settings -> settings.assistants.any { it.id == fixture.id } }
            .assistants.single { it.id == fixture.id }
    }
    private fun switch(id: String) = compose.onNodeWithTag("creative-tool-$id")
    private fun screenshot(name: String) {
        compose.waitForIdle()
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val out = File(context.filesDir, "assistant-tools").apply { mkdirs() }
        try { File(out, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        finally { bitmap.recycle() }
    }
    private suspend fun toggle(id: String, enabled: Boolean) {
        switch(id).performScrollTo().assertIsDisplayed()
        if ((id in current().creativeTextTools.enabledLibraries()) != enabled) switch(id).performClick()
        withTimeout(10000) { store.settingsFlowRaw.first { settings ->
            settings.assistants.singleOrNull { it.id == fixture.id }?.creativeTextTools?.enabledLibraries()
                ?.let { (id in it) == enabled } == true
        } }
        compose.waitUntil(10000) {
            store.settingsFlow.value.assistants.singleOrNull { it.id == fixture.id }
                ?.creativeTextTools?.enabledLibraries()?.let { (id in it) == enabled } == true &&
                switch(id).fetchSemanticsNode().config[SemanticsProperties.ToggleableState] ==
                if (enabled) ToggleableState.On else ToggleableState.Off
        }
        if (enabled) switch(id).assertIsOn() else switch(id).assertIsOff()
    }
    private fun manifest(assistant: Assistant, runtime: TextGenerationRuntime): List<Tool> =
        emptyList<Tool>().withRenderingTools(true, traceryEnabled = assistant.creativeTextTools.tracery)
            .withTextGenerationTool(true, assistant.creativeTextTools.enabledLibraries(), runtime::generate)
            .withSessionCapabilitiesTool(assistant)
    private suspend fun List<Tool>.query(name: String, input: JsonObject = buildJsonObject {}): JsonObject =
        Json.parseToJsonElement((single { it.name == name }.execute(input).single() as UIMessagePart.Text).text).jsonObject

    @Test fun actualSettingsSwitchesPersistAndDriveToolAvailabilityAcrossThemes() = runBlocking {
        val runtime = TextGenerationRuntime(context)
        for (night in listOf(false, true)) {
            compose.runOnUiThread { dark = night; large = night }
            compose.onNodeWithText("为同一世界生成可复用的虚构词汇、人物和地点名称。")
                .performScrollTo().assertIsDisplayed()
            screenshot(if (night) "settings-dark-large" else "settings-light")
            for (id in CREATIVE_TEXT_LIBRARY_IDS) toggle(id, false)
            assertFalse(manifest(current(), runtime).any { it.name == GENERATE_TEXT_TOOL_NAME })
            val disabled = manifest(current(), runtime).query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("section", "libraries") })
            assertTrue(disabled["libraries"]!!.jsonArray.all { !it.jsonObject["enabled"]!!.jsonPrimitive.boolean })
            for (id in CREATIVE_TEXT_LIBRARY_IDS) {
                toggle(id, true)
                val tools = manifest(current(), runtime)
                val contract = tools.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("tool", GENERATE_TEXT_TOOL_NAME); put("section", "usage") })["usage"]!!.jsonObject
                assertEquals(setOf(id), contract["libraries"]!!.jsonObject.keys)
                assertTrue(contract["libraries"]!!.jsonObject[id]!!.jsonObject["description"]!!.jsonPrimitive.content.isNotBlank())
                val persisted = withTimeout(10000) { store.settingsFlowRaw.first { settings ->
                    settings.assistants.any { it.id == fixture.id && it.creativeTextTools.enabledLibraries() == setOf(id) }
                } }
                assertEquals(setOf(id), persisted.assistants.single { it.id == fixture.id }.creativeTextTools.enabledLibraries())
                toggle(id, false)
            }
            CREATIVE_TEXT_LIBRARY_IDS.forEach { toggle(it, true) }
        }
        toggle("tracery", false)
        toggle("lexicon", false)
        val expected = current().creativeTextTools
        compose.runOnUiThread { pageKey++ }
        switch("lexicon").performScrollTo().assertIsOff()
        assertEquals(expected, current().creativeTextTools)
        assertEquals(original.assistants, store.settingsFlow.value.assistants.filterNot { it.id == fixture.id })
    }

    @Test fun nativeToolsExposeDescriptionsGenerateAndExpireCatalogsWithoutProviderCalls() = runBlocking {
        val runtime = TextGenerationRuntime(context)
        val tools = manifest(current(), runtime)
        assertEquals(4, tools.count { it.name in CAPABILITY_QUERY_TOOL_NAMES })
        val queries = buildList {
            for (name in CAPABILITY_QUERY_TOOL_NAMES) {
                val tool = tools.single { it.name == name }
                val args = buildJsonObject { put("section", if (name == ENTERTAINMENT_CAPABILITIES_TOOL_NAME) "libraries" else "tools") }
                val result = tools.query(name, args)
                if (name != ENTERTAINMENT_CAPABILITIES_TOOL_NAME) result["tools"]!!.jsonArray.forEach { assertTrue(it.jsonObject["description"]!!.jsonPrimitive.content.isNotBlank()) }
                add(UIMessagePart.Tool(name, name, args.toString(), tool.execute(args)))
            }
        }
        val contract = tools.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("tool", GENERATE_TEXT_TOOL_NAME); put("section", "usage") })["usage"]!!.jsonObject
        assertEquals(listOf("tool", "description", "libraries", "other"), contract.keys.toList())
        for (id in CREATIVE_TEXT_LIBRARY_IDS) {
            val arguments = buildJsonObject {
                put("engine", id); put("seed", "device.tools.1"); put("purpose", "人物姓名"); put("count", 2)
                if (id == "tracery") put("grammar", buildJsonObject { put("origin", "青岚来到森林。") })
            }
            val result = tools.query(GENERATE_TEXT_TOOL_NAME, arguments)
            assertEquals("ok", result["status"]!!.jsonPrimitive.content)
            assertEquals(2, result["items"]!!.jsonArray.size)
        }
        val onlyLanggen = fixture.copy(creativeTextTools = CreativeTextToolSettings(tracery = false, lexicon = false))
        val restricted = manifest(onlyLanggen, runtime)
        val rejected = restricted.query(GENERATE_TEXT_TOOL_NAME, buildJsonObject { put("engine", "tracery") })
        assertEquals("library_disabled", rejected["code"]!!.jsonPrimitive.content)
        val old = listOf(UIMessage.assistant("").copy(parts = queries))
        val current = old.withCurrentCapabilityTools(manifest(fixture.copy(creativeTextTools = CreativeTextToolSettings(false, false, false)), runtime)
            .filter { it.name in CURRENT_CAPABILITY_TOOL_NAMES })
        val refreshed = current.single().getTools().single { it.toolName == ENTERTAINMENT_CAPABILITIES_TOOL_NAME }
        val payload = Json.parseToJsonElement((refreshed.output.single() as UIMessagePart.Text).text).jsonObject
        assertEquals("query_again", payload["status"]!!.jsonPrimitive.content)
        assertFalse("creative_text" in payload)
        assertTrue(Json.parseToJsonElement((queries.single { it.toolName == ENTERTAINMENT_CAPABILITIES_TOOL_NAME }.output.single() as UIMessagePart.Text).text)
            .jsonObject["libraries"]!!.jsonArray.any { it.jsonObject["enabled"]!!.jsonPrimitive.boolean })
        File(context.filesDir, "assistant-tools").apply { mkdirs() }.resolve("contracts.json").writeText(contract.toString())
    }
}
