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
        assertEquals(ANYSEARCH_BUILTIN_ID, migrated.mcpServers.single().id)
        assertEquals("synthetic", migrated.mcpServers.single().anySearchApiKey())
        assertFalse(migrated.assistants[0].enableWebSearch)
        assertEquals(setOf(ANYSEARCH_BUILTIN_ID), migrated.assistants[0].mcpServers)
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
        assertEquals(existing.copy(id = ANYSEARCH_BUILTIN_ID), result.mcpServers[0])
        assertEquals("AnySearch1", result.mcpServers[1].commonOptions.name)
        assertFalse(result.mcpServers[1].commonOptions.enable)
        assertEquals(assistant.copy(mcpServers = setOf(ANYSEARCH_BUILTIN_ID)), result.assistants.single())
    }

    @Test fun `multiple keys and identity conflicts migrate deterministically without pooling bearer tokens`() {
        val legacy = SearchServiceOptions.AnySearchOptions(apiKey = "one, two\none")
        val existing = McpServerConfig.SseTransportServer(id = legacy.id, commonOptions = McpCommonOptions(name = "AnySearch"))
        val original = Settings(searchServices = listOf(legacy), mcpServers = listOf(existing))
        val result = original.withAnySearchMcp()
        assertEquals(result, original.withAnySearchMcp())
        assertEquals(3, result.mcpServers.map { it.id }.distinct().size)
        val anySearch = result.mcpServers.filter { it.isAnySearchMcp() }
        assertEquals(listOf("one", "two"), anySearch.map { it.anySearchApiKey() })
        assertEquals(listOf(true, false), anySearch.map { it.commonOptions.enable })
        assertEquals(existing, result.mcpServers[1])
    }

    @Test fun `orphan native flags cannot invoke another REST vendor after migration even when MCP is disabled`() {
        val model = Model(modelId = "gpt-6.1-sol", tools = setOf(BuiltInTools.Search))
        val provider = ProviderSetting.OpenAI(baseUrl = "https://relay.test/v1", models = listOf(model))
        val assistant = Assistant(chatModelId = model.id)
        val legacy = SearchServiceOptions.AnySearchOptions()
        val result = Settings(searchServices = listOf(legacy), providers = listOf(provider), assistants = listOf(assistant),
            assistantId = assistant.id).withAnySearchMcp()
        assertEquals(setOf(ANYSEARCH_BUILTIN_ID), result.assistants.single().mcpServers)
        assertFalse(result.isExternalSearchEnabled(model))
        val migratedModel = result.providers.single().models.single()
        assertFalse(BuiltInTools.Search in migratedModel.tools)
        val unbound = result.copy(assistants = result.assistants.map { it.copy(mcpServers = emptySet()) })
        assertFalse(unbound.isExternalSearchEnabled(migratedModel))
        assertFalse(result.copy(mcpServers = result.mcpServers.map { it.clone(commonOptions = it.commonOptions.copy(enable = false)) }).isExternalSearchEnabled(model))
        assertTrue(searchAvailability(result.assistants.single().copy(enableWebSearch = true), model, provider, result.mcpServers).external)
        assertTrue(searchAvailability(result.assistants.single(), model, ProviderSetting.OpenAI(useResponseApi = true), result.mcpServers).native)
    }

    @Test fun `fresh settings expose one disabled fixed server with optional anonymous authentication`() {
        val result = Settings(searchServices = emptyList()).withAnySearchMcp()
        val fixed = result.mcpServers.single()
        assertEquals(ANYSEARCH_BUILTIN_ID, fixed.id)
        assertTrue(fixed.isAnySearchMcp())
        assertFalse(fixed.commonOptions.enable)
        assertEquals("", fixed.anySearchApiKey())
        assertFalse(fixed.commonOptions.headers.any { it.first.equals("Authorization", true) })
        assertEquals(result, result.withAnySearchMcp())
        assertEquals(fixed, result.copy(mcpServers = emptyList()).withAnySearchMcp().mcpServers.single())
    }

    @Test fun `imports and web edits cannot redirect the built in endpoint or lose its key`() {
        val fixed = anySearchMcpServer(id = ANYSEARCH_BUILTIN_ID, apiKey = "synthetic-key")
            .copy(url = "https://example.test/mcp")
        val assistant = Assistant(mcpServers = setOf(ANYSEARCH_BUILTIN_ID))
        val result = Settings(mcpServers = listOf(fixed), assistants = listOf(assistant)).withAnySearchMcp()
        assertEquals(ANYSEARCH_MCP_URL, (result.mcpServers.single() as McpServerConfig.StreamableHTTPServer).url)
        assertEquals("synthetic-key", result.mcpServers.single().anySearchApiKey())
        assertEquals(assistant, result.assistants.single())
        assertEquals(result, result.withAnySearchMcp())
    }
}
