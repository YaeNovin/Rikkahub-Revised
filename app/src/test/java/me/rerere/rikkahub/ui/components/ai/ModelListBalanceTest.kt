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
}
