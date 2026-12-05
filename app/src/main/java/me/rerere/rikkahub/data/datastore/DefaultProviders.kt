package me.rerere.rikkahub.data.datastore

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import me.rerere.ai.provider.BalanceOption
import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import kotlin.uuid.Uuid

val DEFAULT_AUTO_MODEL_ID = Uuid.parse("b7055fb4-39f9-4042-a88a-0d80ed76cf08")

val DEFAULT_PROVIDERS = listOf(
    ProviderSetting.OpenAI(
        id = Uuid.parse("a2bafe83-eaf8-47bf-a8c7-3dd82d89f637"),
        name = "MIMO", baseUrl = "https://api.xiaomimimo.com/v1", enabled = false, builtIn = true,
        models = listOf(
            Model(id = Uuid.parse("34d92cab-72d7-46ca-ae26-f37a1b6ded62"), modelId = "mimo-v2.6-pro", displayName = "MiMo V2.6 Pro",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO), abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000),
            Model(id = Uuid.parse("4ed6894f-3e44-4e8f-b272-1b212d012620"), modelId = "mimo-v2.6-flash", displayName = "MiMo V2.6 Flash",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO), abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000),
            Model(id = Uuid.parse("2311d1b5-2184-43e0-b8bb-a91d264d54a2"), modelId = "mimo-v2.6-pro-ultraspeed", displayName = "MiMo V2.6 Pro Ultraspeed",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO), abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000),
        ),
        description = { Text("小米 MiMo 官方服务。V2.6 支持多模态理解、工具调用、思考和 JSON 输出；V2.5 已于 2026 年 10 月 21 日退役。") },
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("8ea9ce7d-b9a4-4510-b536-ded739f7e102"),
        name = "可灵 AI",
        baseUrl = "https://api-singapore.klingai.com/v1",
        enabled = false,
        builtIn = true,
        models = listOf(Model(modelId = "kling-v1-6", displayName = "Kling 1.6",
            id = Uuid.parse("69c560f1-0df5-4e47-8e17-1d2e06de87b6"),
            type = me.rerere.ai.provider.ModelType.VIDEO,
            inputModalities = listOf(Modality.TEXT, Modality.IMAGE), outputModalities = listOf(Modality.VIDEO))),
        description = { MarkdownBlock("可灵官方视频生成服务。官网：[klingai.com](https://klingai.com)。API Key 填写为 AccessKey:SecretKey，应用会自动生成短期 JWT。当前接入文生与单图生视频，使用专业模式（pro）。") },
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("a8d2d463-e8c0-41f2-b89e-f5eb8e716cce"),
        name = "RikkaHub",
        baseUrl = "https://api.rikka-ai.com/v1",
        apiKey = "",
        enabled = true,
        builtIn = true,
        description = {
            Text(stringResource(R.string.rikkahub_provider_description))
        },
        models = listOf(
            Model(
                id = DEFAULT_AUTO_MODEL_ID,
                modelId = "auto",
                displayName = "Auto",
                inputModalities = listOf(Modality.TEXT),
                outputModalities = listOf(Modality.TEXT),
                abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            )
        )
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("1eeea727-9ee5-4cae-93e6-6fb01a4d051e"),
        name = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        apiKey = "",
        builtIn = true,
        models = listOf(
            Model(
                id = Uuid.parse("cc4018a3-0722-4a7b-acbe-b6ffb65bb271"),
                modelId = "gpt-6.1-sol",
                displayName = "GPT-6.1 Sol",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE),
                abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING),
                contextWindowTokens = 1_050_000,
            ),
            Model(
                id = Uuid.parse("fe99a23c-236a-47db-b5e6-92172db93312"),
                modelId = "gpt-6.2-astra", displayName = "GPT-6.2 Astra",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE),
                abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING),
                contextWindowTokens = 1_050_000,
            ),
            Model(
                id = Uuid.parse("5b350a0b-9cd9-44c6-9db2-c3662a48adb0"),
                modelId = "gpt-6.2-sol", displayName = "GPT-6.2 Sol",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE),
                abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING),
                contextWindowTokens = 1_050_000,
            ),
            Model(
                id = Uuid.parse("1751419b-a36b-497b-b5d5-69e2f9bb83b8"),
                modelId = "gpt-6.1-terra",
                displayName = "GPT-6.1 Terra",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE),
                abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING),
                contextWindowTokens = 1_050_000,
            ),
            Model(
                id = Uuid.parse("d1120270-d20d-46f0-9f75-706b49d396f7"),
                modelId = "gpt-6-sol",
                displayName = "GPT-6 Sol",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE),
                abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING),
                contextWindowTokens = 1_050_000,
            ),
        ),
    ),
    ProviderSetting.Google(
        id = Uuid.parse("6ab18148-c138-4394-a46f-1cd8c8ceaa6d"),
        name = "Gemini",
        apiKey = "",
        enabled = true,
        builtIn = true,
        models = listOf(Model(id = Uuid.parse("a836d654-ea40-4359-b724-e0e6838490ee"),
            modelId = "gemini-4-neon", displayName = "Gemini 4 Neon",
            inputModalities = listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO),
            abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_048_576),
            Model(id = Uuid.parse("7eaa74ee-d053-44c3-997f-150fe4d68408"), modelId = "gemini-3.6-flash", displayName = "Gemini 3.6 Flash",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO), abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_048_576),
            Model(id = Uuid.parse("9344e279-a7b0-48d4-b393-d56199bfa5f5"), modelId = "gemini-3.5-flash-lite", displayName = "Gemini 3.5 Flash Lite",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO), abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_048_576),
            Model(id = Uuid.parse("d9178070-21ae-43ac-9158-91446412656f"), modelId = "gemini-3.1-flash-lite", displayName = "Gemini 3.1 Flash Lite",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO), abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_048_576),
            Model(id = Uuid.parse("d0621faf-803f-4662-b915-23c4939fa341"), modelId = "gemini-nano-banana-2.1", displayName = "Gemini Nano Banana 2.1",
                type = me.rerere.ai.provider.ModelType.IMAGE, inputModalities = listOf(Modality.TEXT, Modality.IMAGE), outputModalities = listOf(Modality.TEXT, Modality.IMAGE), contextWindowTokens = 131_072)),
    ),
    ProviderSetting.Claude(
        id = Uuid.parse("6cf73964-7eb7-40c3-aa43-d04eecc0ee55"),
        name = "Anthropic Claude", baseUrl = "https://api.anthropic.com/v1", enabled = false, builtIn = true, apiVersion = "2026-10-21",
        models = listOf(Model(id = Uuid.parse("2a3c53a3-3583-4be1-929e-4c7a5d7048e6"),
            modelId = "claude-haiku-5-5", displayName = "Claude Haiku 5.5",
            inputModalities = listOf(Modality.TEXT, Modality.IMAGE),
            abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000),
            Model(id = Uuid.parse("b3d62d91-7e3b-4128-849a-4a0e5a99130e"), modelId = "claude-opus-5-5", displayName = "Claude Opus 5.5",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE), abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000),
            Model(id = Uuid.parse("4f1fa1c7-c4e5-4bb9-8466-61f1fe119f37"), modelId = "claude-sonnet-5-5", displayName = "Claude Sonnet 5.5",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE), abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000),
            Model(id = Uuid.parse("4aa21c16-43c7-491f-a2f3-630f2f5c9eb5"), modelId = "claude-fable-5-2", displayName = "Claude Fable 5.2",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE), abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000),
            Model(id = Uuid.parse("97f775e4-a0df-46d2-b03b-e2a95f66f9c6"), modelId = "claude-mythos-5-2", displayName = "Claude Mythos 5.2（需账户开通）",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE), abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000)),
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("1b1395ed-b702-4aeb-8bc1-b681c4456953"),
        name = "AiHubMix",
        baseUrl = "https://aihubmix.com/v1",
        apiKey = "",
        enabled = true,
        builtIn = true,
        models = listOf(Model(
            id = Uuid.parse("f82935bd-38f8-4905-a38c-377a68f72ab2"),
            modelId = "decision-model-preview",
            type = me.rerere.ai.provider.ModelType.DECISION,
            displayName = "Decision Model Preview（建议评估）",
            contextWindowTokens = 65_536,
        )),
        description = {
            Text(
                text = buildAnnotatedString {
                    append("提供 OpenAI、Claude、Google Gemini 等主流模型的高并发和稳定服务")
                    appendLine()
                    append("官网：")
                    withLink(LinkAnnotation.Url("https://aihubmix.com?aff=pG7r")) {
                        withStyle(SpanStyle(MaterialTheme.colorScheme.primary)) {
                            append("https://aihubmix.com")
                        }
                    }
                    appendLine()
                    append("充值: ")
                    withLink(LinkAnnotation.Url("https://console.aihubmix.com/topup")) {
                        withStyle(SpanStyle(MaterialTheme.colorScheme.primary)) {
                            append("https://console.aihubmix.com/topup")
                        }
                    }
                }
            )
        },
        shortDescription = {
            Text(
                text = "支持gpt, claude, gemini等200+模型"
            )
        },
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("56a94d29-c88b-41c5-8e09-38a7612d6cf8"),
        name = "硅基流动",
        baseUrl = "https://api.siliconflow.cn/v1",
        apiKey = "",
        builtIn = true,
        description = {
            MarkdownBlock(
                content = """
                    ${stringResource(R.string.silicon_flow_description)}
                    ${stringResource(R.string.silicon_flow_website)}
                """.trimIndent()
            )
        },
        balanceOption = BalanceOption(
            enabled = true,
            apiPath = "/user/info",
            resultPath = "data.totalBalance",
        ),
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("f099ad5b-ef03-446d-8e78-7e36787f780b"),
        name = "DeepSeek",
        baseUrl = "https://api.deepseek.com/v1",
        apiKey = "",
        builtIn = true,
        balanceOption = BalanceOption(
            enabled = true,
            apiPath = "/user/balance",
            resultPath = "balance_infos[0].total_balance"
        )
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("d6c4d8c6-3f62-4ca9-a6f3-7ade6b15ecc3"),
        name = "月之暗面",
        baseUrl = "https://api.moonshot.cn/v1",
        apiKey = "",
        enabled = true,
        builtIn = true,
        balanceOption = BalanceOption(
            enabled = true,
            apiPath = "/users/me/balance",
            resultPath = "data.available_balance"
        )
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("d5734028-d39b-4d41-9841-fd648d65440e"),
        name = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        apiKey = "",
        builtIn = true,
        balanceOption = BalanceOption(
            enabled = true,
            apiPath = "/credits",
            resultPath = "data.total_credits - data.total_usage",
        )
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("9c68d0bb-48c4-4e0a-8e2d-7a7e8d9f3f17"),
        name = "OrcaRouter",
        baseUrl = "https://api.orcarouter.ai/v1",
        apiKey = "",
        enabled = false,
        builtIn = true,
        description = {
            Text(
                text = buildAnnotatedString {
                    append(stringResource(R.string.orca_router_provider_description))
                    appendLine()
                    append(stringResource(R.string.orca_router_provider_website_label))
                    withLink(LinkAnnotation.Url("https://www.orcarouter.ai")) {
                        withStyle(SpanStyle(MaterialTheme.colorScheme.primary)) {
                            append("https://www.orcarouter.ai")
                        }
                    }
                    appendLine()
                    append(stringResource(R.string.orca_router_provider_docs_label))
                    withLink(LinkAnnotation.Url("https://docs.orcarouter.ai")) {
                        withStyle(SpanStyle(MaterialTheme.colorScheme.primary)) {
                            append("https://docs.orcarouter.ai")
                        }
                    }
                }
            )
        },
        shortDescription = {
            Text(stringResource(R.string.orca_router_provider_short_description))
        },
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("386e0f29-8228-4512-affe-8fd8add82d88"),
        name = "Vercel AI Gateway",
        baseUrl = "https://ai-gateway.vercel.sh/v1",
        apiKey = "",
        enabled = false,
        builtIn = true,
        balanceOption = BalanceOption(
            enabled = true,
            apiPath = "/credits",
            resultPath = "balance",
        )
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("da020a90-f7b3-4c29-b90e-c511a0630630"),
        name = "小马算力",
        baseUrl = "https://api.tokenpony.cn/v1",
        apiKey = "",
        enabled = false,
        builtIn = true,
        description = {
            MarkdownBlock(
                content = """
                    小马算力是一家提供国产模型的API网关服务，使用统一接口接入多种模型
                    官网: [tokenpony.cn](https://www.tokenpony.cn/79clb)
                """.trimIndent()
            )
        }
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("f76cae46-069a-4334-ab8e-224e4979e58c"),
        name = "阿里云百炼",
        baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        apiKey = "",
        enabled = false,
        builtIn = true,
        models = listOf(Model(
            id = Uuid.parse("e6fcb4ce-4380-46a6-9e85-6eed30c38354"),
            modelId = "decision-model-preview",
            type = me.rerere.ai.provider.ModelType.DECISION,
            displayName = "Decision Model Preview（建议评估）",
            contextWindowTokens = 65_536,
        ), Model(
            id = Uuid.parse("174fc7c6-13a4-4a53-a4ab-7f0bf0aa2a9a"),
            modelId = "qwen4-max", displayName = "Qwen4 Max",
            inputModalities = listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO),
            abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            contextWindowTokens = 1_000_000,
        )),
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("3dfd6f9b-f9d9-417f-80c1-ff8d77184191"),
        name = "火山引擎",
        baseUrl = "https://ark.cn-beijing.volces.com/api/v3",
        apiKey = "",
        enabled = false,
        builtIn = true
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("3bc40dc1-b11a-46fa-863b-6306971223be"),
        name = "智谱AI开放平台",
        baseUrl = "https://open.bigmodel.cn/api/paas/v4",
        apiKey = "",
        enabled = false,
        builtIn = true
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("f4f8870e-82d3-495b-9b64-d58e508b3b2c"),
        name = "阶跃星辰",
        baseUrl = "https://api.stepfun.com/v1",
        apiKey = "",
        enabled = false,
        builtIn = true
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("da93779f-3956-48cc-82ef-67bb482eaaf7"),
        name = "302.AI",
        baseUrl = "https://api.302.ai/v1",
        apiKey = "",
        enabled = false,
        builtIn = true,
        description = {
            Text(
                text = buildAnnotatedString {
                    append("企业级AI服务, 官网：")
                    withLink(LinkAnnotation.Url("https://302.ai/")) {
                        withStyle(SpanStyle(MaterialTheme.colorScheme.primary)) {
                            append("https://302.ai/")
                        }
                    }
                }
            )
        }
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("ef5d149b-8e34-404b-818c-6ec242e5c3c5"),
        name = "腾讯Hunyuan",
        baseUrl = "https://api.hunyuan.cloud.tencent.com/v1",
        apiKey = "",
        enabled = false,
        builtIn = true
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("c87ab176-857a-4724-8eb4-f067d1f0db9f"),
        name = "腾讯 TokenHub",
        baseUrl = "https://tokenhub-intl.tencentcloudmaas.com/v1",
        enabled = false,
        builtIn = true,
        models = listOf(
            Model(id = Uuid.parse("b9046231-a5cf-456b-8340-4762d9ab1151"), modelId = "hy4", displayName = "混元 Hy4",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE),
                abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000),
            Model(id = Uuid.parse("bce03948-2b43-483c-bd0c-a25d24960cb9"), modelId = "hy4-flash", displayName = "混元 Hy4 Flash",
                inputModalities = listOf(Modality.TEXT, Modality.IMAGE),
                abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000),
            Model(id = Uuid.parse("7abbc97b-5574-441f-84a9-4361dc60a966"), modelId = "hy3", displayName = "混元 Hy3",
                abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 256_000),
            Model(id = Uuid.parse("a11eac53-b8de-4147-8048-2f69a982ba47"), modelId = "hy-mt3-pro", displayName = "Hy-MT3-Pro", contextWindowTokens = 8_000),
            Model(id = Uuid.parse("c90d02f1-1afd-415c-a3d2-f2ade6cd6d7c"), modelId = "hy-mt3-plus", displayName = "Hy-MT3-Plus", contextWindowTokens = 8_000),
            Model(id = Uuid.parse("4fc24a4b-161b-4bed-be05-104f25f40a25"), modelId = "hy-mt3-lite", displayName = "Hy-MT3-Lite", contextWindowTokens = 8_000),
        ),
        description = { Text("腾讯 TokenHub 国际站。需在对应地域开通模型并创建 API Key；与旧混元服务分别配置，不迁移旧密钥。") },
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("ff3cde7e-0f65-43d7-8fb2-6475c99f5990"),
        name = "xAI",
        baseUrl = "https://api.x.ai/v1",
        apiKey = "",
        enabled = false,
        builtIn = true,
        useResponseApi = true,
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("aecf04fd-cb5c-4582-aed2-e8bf393923fd"),
        name = "随想AI网关",
        baseUrl = "https://sui-xiang.com/v1",
        apiKey = "",
        enabled = false,
        builtIn = true,
        description = {
            Text(
                text = buildAnnotatedString {
                    append("可靠高效的 API 中继服务，提供 Claude、Codex、Gemini 等中继服务。注重隐私·无数据倒卖·无模型掺水，充值额度 1:1，按量付费。多线路冗余、跨区域容灾、自动故障切换，长链路 SSE 不中断。\n")
                    append("官网：")
                    withLink(LinkAnnotation.Url("https://sui-xiang.com")) {
                        withStyle(SpanStyle(MaterialTheme.colorScheme.primary)) {
                            append("https://sui-xiang.com")
                        }
                    }
                }
            )
        },
        shortDescription = {
            Text(
                text = "Claude、Codex、Gemini 等中继服务，1:1 充值"
            )
        },
    ),
    ProviderSetting.Claude(
        id = Uuid.parse("b4deabea-20fb-4101-a74c-65679c7e4754"),
        name = "MiniMax",
        baseUrl = me.rerere.common.http.MiniMaxEndpoints.CHINA_ANTHROPIC_BASE_URL,
        apiKey = "",
        enabled = false,
        builtIn = true,
        models = listOf(Model(id = Uuid.parse("77c7ee37-6386-4c6d-a1b7-78ba2f827e50"), modelId = "MiniMax-M4", displayName = "MiniMax M4",
            inputModalities = listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO),
            abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING), contextWindowTokens = 1_000_000)),
    ),
    ProviderSetting.OpenAI(
        id = Uuid.parse("53027b08-1b58-43d5-90ed-29173203e3d8"),
        name = "AckAI",
        baseUrl = "https://ackai.fun/v1",
        apiKey = "",
        enabled = false,
        builtIn = true,
        description = {
            Text(
                text = buildAnnotatedString {
                    append(
                        "所有AI大模型全都可以用！无需翻墙！价格是官方5折！\n" +
                            "官网："
                    )
                    withLink(LinkAnnotation.Url("https://ackai.fun/register?aff=jxpP")) {
                        withStyle(SpanStyle(MaterialTheme.colorScheme.primary)) {
                            append("https://ackai.fun")
                        }
                    }
                }
            )
        }
    ),
)
