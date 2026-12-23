package me.rerere.rikkahub

import android.content.res.Configuration
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.openai.ChatCompletionsAPI
import me.rerere.ai.ui.*
import me.rerere.ai.util.KeyRoulette
import me.rerere.rikkahub.data.ai.toolExecutionError
import me.rerere.rikkahub.data.ai.tools.searchImageParts
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.render.*
import me.rerere.rikkahub.ui.components.richtext.*
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.search.SearchResult
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.*
import org.junit.Assert.*
import java.util.Locale

/** Device-only rendering and wire-format checks; all network responses are fixtures. */
class PendingFeaturesDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private lateinit var host: ComponentActivity

    @Before fun launch() {
        check(instrumentation.targetContext.packageName in setOf(
            "me.rerere.rikkahub.revised.fontfoundationqa",
            "me.rerere.rikkahub.revised.debug",
        )) { "Use an isolated font QA or standalone Debug package" }
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W -f 0x10008000 -n ${instrumentation.targetContext.packageName}/androidx.activity.ComponentActivity"
        )).use { it.readBytes() }
        val deadline = android.os.SystemClock.elapsedRealtime() + 15000
        while (!::host.isInitialized && android.os.SystemClock.elapsedRealtime() < deadline) {
            instrumentation.runOnMainSync {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .filterIsInstance<ComponentActivity>().firstOrNull()?.let { host = it }
            }
            if (!::host.isInitialized) Thread.sleep(100)
        }
        check(::host.isInitialized)
        LocalFontStyles.publishVerified(LocalFontRegistry.verifyAssets { instrumentation.targetContext.assets.open(it) })
    }

    @After fun close() { if (::host.isInitialized) instrumentation.runOnMainSync { host.finish() } }

    @Test fun regionalFacesFollowLocaleSelectionAndCanBeDisabled() {
        val sample = "汉字正文。日本語の文章。"
        var settings by mutableStateOf(Settings())
        var language by mutableStateOf("zh-CN")
        compose.runOnUiThread { host.setContent {
            val config = Configuration(LocalConfiguration.current).apply {
                setLocales(LocaleList(Locale.forLanguageTag(language)))
            }
            CompositionLocalProvider(LocalSettings provides settings, LocalConfiguration provides config) {
                MaterialTheme { Surface { LinkText(AnnotatedString(sample), Modifier.testTag("regional")) } }
            }
        } }
        fun resolved(): List<String> {
            compose.waitForIdle()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithTag("regional").assertTextEquals(sample).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single().layoutInput.text.getStringAnnotations(RESOLVED_LOCAL_FONT_TAG, 0, sample.length).map { it.item }
        }
        assertTrue("Upgrades must keep system fonts by default", resolved().isEmpty())
        compose.runOnIdle { settings = settings.copy(displaySetting = settings.displaySetting.copy(
            regionalFontZhHans = LocalFontStyle.WENKAI_GB.id,
            regionalFontZhHant = LocalFontStyle.WENKAI_TC.id,
            regionalFontJapanese = LocalFontStyle.KLEE_ONE.id)) }
        assertEquals(listOf(LocalFontStyle.WENKAI_GB.id, LocalFontStyle.KLEE_ONE.id), resolved())
        compose.runOnIdle {
            language = "zh-TW"
            settings = settings.copy(displaySetting = settings.displaySetting.copy(regionalFontJapanese = LocalFontStyle.HINA_MINCHO.id))
        }
        assertEquals(listOf(LocalFontStyle.WENKAI_TC.id, LocalFontStyle.HINA_MINCHO.id), resolved())
        compose.runOnIdle { settings = settings.copy(displaySetting = settings.displaySetting.copy(
            regionalFontZhHans = "", regionalFontZhHant = "", regionalFontJapanese = "")) }
        assertTrue(resolved().isEmpty())
    }

    @Test fun fencedLocalFontProseRendersAsTextAndOrdinaryCodeRemainsCode() {
        val source = "```html\n普通正文，<span data-font=\"caveat\">A handwritten note</span>，普通正文。\n```"
        assertFalse(unwrapLocalFontOnlyFences(source).contains("```"))
        val ordinary = "```html\n<div>HTML example</div>\n```"
        assertEquals(ordinary, unwrapLocalFontOnlyFences(ordinary))
        compose.runOnUiThread { host.setContent {
            CompositionLocalProvider(LocalSettings provides Settings()) {
                MaterialTheme { Surface { Column { MarkdownBlock(source) } } }
            }
        } }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("A handwritten note", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("A handwritten note", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("data-font", substring = true).assertCountEquals(0)
    }

    @Test fun searchImagesReachVisionRequestAndToolErrorsRemainRecoverableJson() = runBlocking {
        val images = SearchResult(items = emptyList(), images = listOf("https://images.example.com/a.png")).searchImageParts()
        assertEquals(1, images.size)
        var request: JsonObject? = null
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            request = Json.parseToJsonElement(Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()).jsonObject
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body("""{"id":"fixture","choices":[{"index":0,"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}""".toResponseBody("application/json".toMediaType())).build()
        }.build()
        ChatCompletionsAPI(client, KeyRoulette.default()).generateText(
            ProviderSetting.OpenAI(baseUrl = "https://api.subq.ai/v1"),
            listOf(UIMessage(role = MessageRole.USER, parts = images)),
            TextGenerationParams(Model(modelId = "subq-savant-1.4").withDetectedCapabilities(),
                temperature = .2f, topP = .3f, reasoningLevel = ReasoningLevel.LOW))
        val body = requireNotNull(request)
        val content = body["messages"]!!.jsonArray.first().jsonObject["content"]!!.jsonArray
        assertEquals("image_url", content.first().jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(images.single().url, content.first().jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        assertEquals("low", body["reasoning_effort"]!!.jsonPrimitive.content)
        assertFalse(body.containsKey("temperature")); assertFalse(body.containsKey("top_p"))
        val error = Json.parseToJsonElement(toolExecutionError("search_web", IllegalStateException("HTTP 429"))).jsonObject
        assertEquals("rate_limited", error["code"]!!.jsonPrimitive.content)
        assertTrue(error["retryable"]!!.jsonPrimitive.boolean)
        assertFalse(error.toString().contains("stackTrace"))
    }

    @Test fun newModelMediaGatesRespectModelAndProtocol() {
        val official = ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1", useResponseApi = true)
        val astra = Model(modelId = "gpt-6.3-astra").withDetectedCapabilities()
        assertTrue(resolveMediaInputSupport(astra, official).audio)
        assertFalse(resolveMediaInputSupport(astra, official.copy(useResponseApi = false)).audio)
        val subq = Model(modelId = "subq-savant-1.4").withDetectedCapabilities()
        assertFalse(resolveMediaInputSupport(subq, official).audio)
        assertEquals(ModelParameterFamily.SUBQ, subq.resolveParameterFamily(ProviderSetting.OpenAI(baseUrl = "https://api.subq.ai/v1")))
    }
}
