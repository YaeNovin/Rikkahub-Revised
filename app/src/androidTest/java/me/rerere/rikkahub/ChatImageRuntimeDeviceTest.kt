package me.rerere.rikkahub

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.openai.OpenAIProvider
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.*
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.entity.ChatImageToolTaskEntity
import me.rerere.rikkahub.data.db.entity.ConversationEntity
import me.rerere.rikkahub.data.model.Assistant
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

/** Android Room/Job integration with synthetic tasks; no provider requests or user data. */
class ChatImageRuntimeDeviceTest {
    private fun database(): AppDatabase {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".assistanttoolsqa"))
        return Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }
    private fun task(id: String) = ChatImageToolTaskEntity(id, "chat", "message-$id", "user-$id",
        "call-$id", "hash", "synthetic prompt", "synthetic prompt", "{}", status = "queued", createdAt = 0, updatedAt = 0)

    @Test fun roomProgressCompletesAfterTextWaitIsCancelled() = runBlocking {
        val db = database()
        val app = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            db.conversationDao().insert(ConversationEntity("chat", "assistant", "Synthetic", "[]", 0, 0, "[]", false))
            val dao = db.chatImageToolTaskDao()
            assertTrue(dao.insert(task("background")) > 0)
            val dispatcher = ImageTaskDispatcher(app)
            val release = CompletableDeferred<Unit>()
            val work = dispatcher.submit("background", "chat") {
                check(dao.transition("background", listOf("queued"), "running", null, 1) == 1)
                release.await()
                check(dao.saveImages("background", "[\"file:///synthetic.png\"]", 2) == 1)
                check(dao.transition("background", listOf("running"), "succeeded", null, 3) == 1)
                requireNotNull(dao.get("background"))
            }
            withTimeout(10000) { dao.observe("background").first { it?.status == "running" } }
            assertFalse(waitForImageTaskCompletion(dao.observe("background"), 100))
            val waiting = launch(start = CoroutineStart.UNDISPATCHED) {
                waitForImageTaskCompletion(dao.observe("background"), null)
            }
            waiting.cancelAndJoin()
            assertTrue(work.isActive)
            release.complete(Unit)
            assertTrue(withTimeout(10000) { waitForImageTaskCompletion(dao.observe("background"), null) })
            assertEquals("succeeded", work.await().status)
            assertTrue(dao.get("background")!!.imagesJson.contains("synthetic.png"))
        } finally { app.cancel(); db.close() }
    }

    @Test fun interruptedQueuedAndRunningTasksRecoverWithoutResubmission() = runBlocking {
        val db = database()
        try {
            db.conversationDao().insert(ConversationEntity("chat", "assistant", "Synthetic", "[]", 0, 0, "[]", false))
            val dao = db.chatImageToolTaskDao()
            for (id in listOf("queued", "running")) assertTrue(dao.insert(task(id)) > 0)
            assertEquals(1, dao.transition("running", listOf("queued"), "running", null, 1))
            dao.recoverInterrupted(2)
            for (id in listOf("queued", "running")) {
                assertEquals("unknown", dao.get(id)!!.status)
                assertTrue(waitForImageTaskCompletion(dao.observe(id), 1000))
                assertEquals(0, dao.transition(id, listOf("queued", "approved"), "running", null, 3))
            }
        } finally { db.close() }
    }

    @Test fun actualAdapterOpensOnlyRequestedImageParameters() = runBlocking {
        val client = OkHttpClient()
        try {
            val image = Model(modelId = "gpt-image-2.6", type = ModelType.IMAGE)
            val provider = ProviderSetting.OpenAI(models = listOf(image))
            val adapter = OpenAIProvider(client)
            val tools = emptyList<Tool>().withChatImageTools(
                Settings(providers = listOf(provider), imageGenerationModelId = image.id),
                Assistant(enableImageGenerationTool = true),
                Model(abilities = listOf(ModelAbility.TOOL)), true,
                constraintsFor = { setting, model -> adapter.imageGenerationConstraints(setting, model) },
                inspect = { error("No remote image inspection in device fixture") })
            val generate = tools.single { it.name == CHAT_IMAGE_TOOL_NAME }
            fun fields() = (generate.parameters() as InputSchema.Obj).properties
            assertFalse("size" in fields())
            tools.single { it.name == IMAGE_PARAMETERS_TOOL_NAME }.execute(buildJsonObject { put("parameter", "size") })
            val sizes = fields().getValue("size").jsonObject.getValue("enum").jsonArray.map { it.jsonPrimitive.content }
            assertTrue("1536x1024" in sizes)
            assertFalse("1200x1200" in sizes)
            assertFalse("quality" in fields())
            val status = tools.single { it.name == IMAGE_STATUS_TOOL_NAME }
            assertTrue(runCatching { status.execute(buildJsonObject {
                put("task_id", "synthetic"); put("wait_for_completion", true); put("wait_timeout_seconds", 61)
            }) }.isFailure)
        } finally { client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown() }
    }
}
