package me.rerere.rikkahub.ui.components.ai

import me.rerere.ai.provider.*
import org.junit.Assert.*
import org.junit.Test

class ModelListBalanceTest {
    @Test fun `chat and image model filters preserve enabled balance on every protocol`() {
        val models = listOf(Model(modelId = "chat", type = ModelType.CHAT), Model(modelId = "image", type = ModelType.IMAGE))
        val option = BalanceOption(enabled = true, queryType = BalanceQueryType.CUSTOM, apiPath = "/balance", resultPath = "amount")
        val providers = listOf<ProviderSetting>(ProviderSetting.OpenAI(models = models, balanceOption = option),
            ProviderSetting.Google(models = models, balanceOption = option), ProviderSetting.Claude(models = models, balanceOption = option))
        for (type in listOf(ModelType.CHAT, ModelType.IMAGE)) {
            val state = ModelListState(null, providers, type)
            assertEquals(3, state.filteredProviders.size)
            assertTrue(state.filteredProviders.all { it.balanceOption == option })
            val imagePageProviders = providers.map { provider -> provider.copyProvider(models = provider.models.filter { it.type == type }) }
            assertTrue(imagePageProviders.all { it.balanceOption == option })
        }
    }

    @Test fun `displayed model groups use saved balance settings for every protocol`() {
        val configured = listOf<ProviderSetting>(
            ProviderSetting.OpenAI(balanceOption = BalanceOption(enabled = true, apiPath = "/openai")),
            ProviderSetting.Google(balanceOption = BalanceOption(enabled = true, apiPath = "/google")),
            ProviderSetting.Claude(balanceOption = BalanceOption(enabled = true, apiPath = "/claude")),
        )
        for (saved in configured) {
            val experimentalGroup = saved.copyProvider(models = saved.models.toList())
                .copyProvider(balanceOption = BalanceOption())
            assertEquals(saved.balanceOption,
                resolveModelGroupBalanceProvider(experimentalGroup, configured).balanceOption)
        }
    }

    @Test fun `models with different protocol overrides receive separate balance groups`() {
        val parent = ProviderSetting.OpenAI(name = "Gateway", balanceOption = BalanceOption(enabled = true, apiPath = "/gateway"))
        val google = ProviderSetting.Google(name = "Gemini", balanceOption = BalanceOption(enabled = true, apiPath = "/gemini"))
        val claude = ProviderSetting.Claude(name = "Claude", balanceOption = BalanceOption(enabled = true, apiPath = "/claude"))
        val models = listOf(
            Model(modelId = "chat-parent", type = ModelType.CHAT),
            Model(modelId = "chat-google", type = ModelType.CHAT, providerOverwrite = google),
            Model(modelId = "chat-claude", type = ModelType.CHAT, providerOverwrite = claude),
        )

        val groups = groupModelsByProviderBalance(parent, models)

        assertEquals(3, groups.size)
        assertEquals(1, groups.single { it.balanceProvider == google }.models.size)
        assertEquals(google.balanceOption, groups.single { it.balanceProvider == google }.balanceProvider.balanceOption)
        assertEquals(claude.balanceOption, groups.single { it.balanceProvider == claude }.balanceProvider.balanceOption)
        assertTrue(groups.single { it.balanceProvider == google }.displayProvider.name.contains("Gemini"))
    }

    @Test fun `stale protocol override uses its configured provider balance settings`() {
        val configured = ProviderSetting.OpenAI(
            name = "Gateway",
            baseUrl = "https://example.com/v1",
            apiKey = "test-key",
            balanceOption = BalanceOption(enabled = true, apiPath = "/credits"),
        )
        val staleOverride = ProviderSetting.Google(
            name = "Gemini protocol",
            baseUrl = configured.baseUrl,
            apiKey = configured.apiKey,
            balanceOption = BalanceOption(),
        )
        val groups = groupModelsByProviderBalance(
            configured,
            listOf(Model(modelId = "gemini", type = ModelType.CHAT, providerOverwrite = staleOverride)),
            configuredProviders = listOf(configured),
        )

        assertEquals(1, groups.size)
        assertTrue(groups.single().balanceProvider.balanceOption.enabled)
        assertEquals(configured.balanceOption, groups.single().balanceProvider.balanceOption)
        assertTrue(groups.single().balanceProvider is ProviderSetting.Google)
    }
}
