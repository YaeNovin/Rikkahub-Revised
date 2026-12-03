package me.rerere.rikkahub.data.datastore

import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import me.rerere.ai.provider.*
import me.rerere.rikkahub.data.ai.mcp.*
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.search.SearchServiceOptions
import org.junit.Assert.*
import org.junit.Test

class AnySearchMcpMigrationTest {
    @Test fun `selected legacy service moves credentials and enabled assistants to MCP once`() {
        val legacy = SearchServiceOptions.AnySearchOptions(apiKey = "synthetic", zone = "cn", language = "zh-CN")
        val on = Assistant(enableWebSearch = true)
        val off = Assistant(enableWebSearch = false)
        val original = Settings(searchServices = listOf(legacy), assistants = listOf(on, off))
        val migrated = JsonInstant.decodeFromString<Settings>(JsonInstant.encodeToString(original)).withAnySearchMcp()
        assertEquals(listOf(SearchServiceOptions.DEFAULT), migrated.searchServices)
        assertEquals(0, migrated.searchServiceSelected)
        assertEquals(legacy.id, migrated.mcpServers.single().id)
        assertEquals("synthetic", migrated.mcpServers.single().anySearchApiKey())
        assertFalse(migrated.assistants[0].enableWebSearch)
        assertEquals(setOf(legacy.id), migrated.assistants[0].mcpServers)
        assertEquals(off, migrated.assistants[1])
        assertEquals(migrated, migrated.withAnySearchMcp())
        assertEquals(migrated.mcpServers, original.withAnySearchMcp().mcpServers)
        assertEquals(migrated.assistants, original.withAnySearchMcp().assistants)
    }

    @Test fun `nonselected search and existing MCP state are preserved`() {
        val bing = SearchServiceOptions.BingLocalOptions()
        val legacy = SearchServiceOptions.AnySearchOptions()
        val existing = anySearchMcpServer(name = "AnySearch", apiKey = "existing")
        val assistant = Assistant(enableWebSearch = true, mcpServers = setOf(existing.id))
        val original = Settings(searchServices = listOf(legacy, bing), searchServiceSelected = 1,
            mcpServers = listOf(existing), assistants = listOf(assistant))
        val result = original.withAnySearchMcp()
        assertEquals(listOf(bing), result.searchServices)
        assertEquals(existing, result.mcpServers[0])
        assertEquals("AnySearch1", result.mcpServers[1].commonOptions.name)
        assertFalse(result.mcpServers[1].commonOptions.enable)
        assertEquals(assistant, result.assistants.single())
    }

    @Test fun `multiple keys and identity conflicts migrate deterministically without pooling bearer tokens`() {
        val legacy = SearchServiceOptions.AnySearchOptions(apiKey = "one, two\none")
        val existing = McpServerConfig.SseTransportServer(id = legacy.id, commonOptions = McpCommonOptions(name = "AnySearch"))
        val original = Settings(searchServices = listOf(legacy), mcpServers = listOf(existing))
        val result = original.withAnySearchMcp()
        assertEquals(result, original.withAnySearchMcp())
        assertEquals(3, result.mcpServers.map { it.id }.distinct().size)
        assertEquals(listOf("one", "two"), result.mcpServers.drop(1).map { it.anySearchApiKey() })
        assertEquals(listOf(true, false), result.mcpServers.drop(1).map { it.commonOptions.enable })
    }

    @Test fun `orphan native flags cannot invoke another REST vendor after migration even when MCP is disabled`() {
        val model = Model(modelId = "gpt-6.1-sol", tools = setOf(BuiltInTools.Search))
        val provider = ProviderSetting.OpenAI(baseUrl = "https://relay.test/v1", models = listOf(model))
        val assistant = Assistant(chatModelId = model.id)
        val legacy = SearchServiceOptions.AnySearchOptions()
        val result = Settings(searchServices = listOf(legacy), providers = listOf(provider), assistants = listOf(assistant),
            assistantId = assistant.id).withAnySearchMcp()
        assertEquals(setOf(legacy.id), result.assistants.single().mcpServers)
        assertFalse(result.isExternalSearchEnabled(model))
        val migratedModel = result.providers.single().models.single()
        assertFalse(BuiltInTools.Search in migratedModel.tools)
        val unbound = result.copy(assistants = result.assistants.map { it.copy(mcpServers = emptySet()) })
        assertFalse(unbound.isExternalSearchEnabled(migratedModel))
        assertFalse(result.copy(mcpServers = result.mcpServers.map { it.clone(commonOptions = it.commonOptions.copy(enable = false)) }).isExternalSearchEnabled(model))
        assertTrue(searchAvailability(result.assistants.single().copy(enableWebSearch = true), model, provider, result.mcpServers).external)
        assertTrue(searchAvailability(result.assistants.single(), model, ProviderSetting.OpenAI(useResponseApi = true), result.mcpServers).native)
    }
}
