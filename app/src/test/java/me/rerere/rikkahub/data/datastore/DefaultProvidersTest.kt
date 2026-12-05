package me.rerere.rikkahub.data.datastore

import me.rerere.ai.provider.ProviderSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultProvidersTest {
    @Test fun `TokenHub is a separate disabled preset and new models have stable unique identifiers`() {
        val tokenhub = DEFAULT_PROVIDERS.filterIsInstance<ProviderSetting.OpenAI>().single { it.name == "腾讯 TokenHub" }
        assertFalse(tokenhub.enabled)
        assertTrue(tokenhub.builtIn)
        assertEquals("https://tokenhub-intl.tencentcloudmaas.com/v1", tokenhub.baseUrl)
        assertEquals(setOf("hy4", "hy4-flash", "hy3", "hy-mt3-pro", "hy-mt3-plus", "hy-mt3-lite"), tokenhub.models.map { it.modelId }.toSet())
        assertEquals("https://api.hunyuan.cloud.tencent.com/v1", DEFAULT_PROVIDERS.filterIsInstance<ProviderSetting.OpenAI>().single { it.name == "腾讯Hunyuan" }.baseUrl)
        val ids = DEFAULT_PROVIDERS.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        val modelIds = DEFAULT_PROVIDERS.flatMap { it.models }.map { it.id }
        assertEquals(modelIds.size, modelIds.distinct().size)
    }

    @Test
    fun `default providers should include vercel ai gateway with expected balance config`() {
        val vercelProviders = DEFAULT_PROVIDERS
            .filterIsInstance<ProviderSetting.OpenAI>()
            .filter { it.name == "Vercel AI Gateway" }

        assertEquals(1, vercelProviders.size)

        val provider = vercelProviders.single()
        assertEquals("https://ai-gateway.vercel.sh/v1", provider.baseUrl)
        assertFalse(provider.enabled)
        assertTrue(provider.builtIn)
        assertTrue(provider.balanceOption.enabled)
        assertEquals("/credits", provider.balanceOption.apiPath)
        assertEquals("balance", provider.balanceOption.resultPath)
    }
}
