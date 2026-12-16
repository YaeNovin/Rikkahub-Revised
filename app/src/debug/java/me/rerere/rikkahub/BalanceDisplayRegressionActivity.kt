package me.rerere.rikkahub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.rerere.ai.provider.*
import me.rerere.common.android.BalanceLogContext
import me.rerere.rikkahub.ui.components.ai.ModelProviderHeader
import me.rerere.rikkahub.ui.components.ai.groupModelsByProviderBalance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody

/** Fixed data and an isolated DI scope. No credentials, saved settings or external requests. */
class BalanceDisplayRegressionActivity : ComponentActivity() {
    private lateinit var scope: org.koin.core.KoinApplication
    private lateinit var client: OkHttpClient
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val image = intent.getBooleanExtra("image", false)
        val type = if (image) ModelType.IMAGE else ModelType.CHAT
        val model = Model(modelId = if (image) "gemini-nano-banana-3" else "gemini-4-hydrogen", type = type)
        val option = BalanceOption(enabled = true, queryType = BalanceQueryType.CUSTOM, apiPath = "/balance", resultPath = "amount", unit = "USD")
        val longName = "非常长的供应商名称及独立模型分组用于验证余额不会被挤出可见范围"
        val providers = listOf<ProviderSetting>(
            ProviderSetting.OpenAI(name = "OpenAI · $longName", models = listOf(model), baseUrl = "https://fixture.invalid/v1", balanceOption = option),
            ProviderSetting.Google(name = "Google · $longName", models = listOf(model), baseUrl = "https://fixture.invalid/v1beta", balanceOption = option),
            ProviderSetting.Claude(name = "Claude · $longName", models = listOf(model), baseUrl = "https://fixture.invalid/v1", balanceOption = option),
        )
        val gateway = ProviderSetting.OpenAI(name = "Gateway", baseUrl = "https://fixture.invalid/v1",
            apiKey = "fixture-key", balanceOption = option)
        val overrides = listOf<ProviderSetting>(
            ProviderSetting.Google(name = "Gemini experimental", baseUrl = gateway.baseUrl, apiKey = gateway.apiKey),
            ProviderSetting.Claude(name = "Claude experimental", baseUrl = gateway.baseUrl, apiKey = gateway.apiKey),
        )
        val groups = groupModelsByProviderBalance(gateway, overrides.mapIndexed { index, provider ->
            Model(modelId = "override-$index", type = type, providerOverwrite = provider)
        }, listOf(gateway))
        check(groups.all { it.balanceProvider.balanceOption.enabled })
        client = OkHttpClient.Builder().addInterceptor { chain ->
            check(chain.request().url.host == "fixture.invalid")
            check(chain.request().tag(BalanceLogContext::class.java) != null)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body("""{"amount":75}""".toResponseBody("application/json".toMediaType())).build()
        }.build()
        scope = koinApplication { modules(module { single { ProviderManager(client, this@BalanceDisplayRegressionActivity) } }) }
        setContent {
            KoinIsolatedContext(scope) {
                MaterialTheme(colorScheme = if (intent.getBooleanExtra("dark", false)) darkColorScheme() else lightColorScheme()) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(if (image) "图片模型余额夹具" else "聊天模型余额夹具")
                            Column(Modifier.fillMaxWidth()) {
                                providers.forEachIndexed { index, provider -> ModelProviderHeader(provider,
                                    modifier = Modifier.semantics { contentDescription = "balance-row-$index" }) }
                                groups.forEachIndexed { index, group -> ModelProviderHeader(group.displayProvider,
                                    balanceProvider = group.balanceProvider,
                                    modifier = Modifier.semantics { contentDescription = "override-row-$index" }) }
                            }
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() {
        super.onDestroy()
        if (::scope.isInitialized) scope.close()
        if (::client.isInitialized) { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }
}
