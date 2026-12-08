package me.rerere.rikkahub.ui.pages.setting.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import me.rerere.ai.provider.*
import me.rerere.common.http.isJsonExprValid
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.rikkahub.ui.components.ui.Select
import org.koin.compose.koinInject

@Composable
fun SettingProviderBalanceOption(
    provider: ProviderSetting,
    balanceOption: BalanceOption,
    modifier: Modifier = Modifier,
    onEdit: (BalanceOption) -> Unit,
) {
    var expand by remember { mutableStateOf(false) }
    val manager = koinInject<ProviderManager>()
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var result by remember(provider.balanceCacheIdentity()) { mutableStateOf<String?>(null) }
    var failed by remember(provider.balanceCacheIdentity()) { mutableStateOf(false) }
    var gateway by remember(provider.balanceCacheIdentity()) { mutableStateOf(provider.gatewayType) }
    LaunchedEffect(provider.balanceCacheIdentity()) {
        if (balanceOption.queryType == BalanceQueryType.AUTO) gateway = manager.gateways.resolve(provider)
    }
    val fixed = balanceOption.queryType == BalanceQueryType.AUTO && gateway in setOf(GatewayType.SUB2API, GatewayType.NEWAPI, GatewayType.ONEAPI)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("余额与额度查询", modifier = Modifier.weight(1f))
            IconButton(onClick = { expand = !expand }) {
                Icon(if (expand) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01, if (expand) "收起余额设置" else "展开余额设置")
            }
            Checkbox(checked = balanceOption.enabled, onCheckedChange = { onEdit(balanceOption.copy(enabled = it)) })
        }
        AnimatedVisibility(expand) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Select(options = BalanceQueryType.entries, selectedOption = balanceOption.queryType,
                    onOptionSelected = { onEdit(balanceOption.copy(queryType = it)) }, optionToString = { it.balanceLabel() })
                Text("查询方式独立于聊天协议。自动模式识别官方地址和网关；自定义模式始终使用下方请求。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (fixed) Text(when (gateway) {
                    GatewayType.NEWAPI -> "NewAPI 使用 /api/usage/token/ 查询密钥额度；旧版接口不存在时回退 Billing。查询账户余额请选择账户令牌模板。"
                    GatewayType.ONEAPI -> "OneAPI 使用 /dashboard/billing/subscription 与 /dashboard/billing/usage 计算站点展示额度。作用域和单位以站点配置为准。"
                    else -> "Sub2API 使用固定余额接口 /v1/usage，自动区分钱包、密钥额度及订阅窗口。"
                }, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = balanceOption.baseUrl, onValueChange = { onEdit(balanceOption.copy(baseUrl = it.trim())) },
                    label = { Text("查询 Base URL（可选）") }, supportingText = { Text("留空复用供应商地址；不同域名的控制台请在此填写其地址。") }, modifier = Modifier.fillMaxWidth())
                if (balanceOption.queryType == BalanceQueryType.NEWAPI_ACCOUNT) {
                    OutlinedTextField(value = balanceOption.accessToken, onValueChange = { onEdit(balanceOption.copy(accessToken = it.trim())) },
                        visualTransformation = PasswordVisualTransformation(), label = { Text("账户访问令牌") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = balanceOption.userId, onValueChange = { onEdit(balanceOption.copy(userId = it.trim())) },
                        label = { Text("用户 ID") }, modifier = Modifier.fillMaxWidth())
                    Text("此模板查询 /api/user/self，使用控制台的访问令牌；不会将其用于聊天。未确认站点换算规则时显示原始 quota。", style = MaterialTheme.typography.bodySmall)
                } else {
                    OutlinedTextField(value = balanceOption.apiKey, onValueChange = { onEdit(balanceOption.copy(apiKey = it.trim())) },
                        visualTransformation = PasswordVisualTransformation(), label = { Text("查询 API Key（可选）") },
                        supportingText = { Text("留空使用供应商的当前密钥。") }, modifier = Modifier.fillMaxWidth())
                }
                if (!fixed && balanceOption.queryType in setOf(BalanceQueryType.AUTO, BalanceQueryType.CUSTOM)) {
                    if (balanceOption.queryType == BalanceQueryType.CUSTOM) {
                        OutlinedTextField(value = balanceOption.accessToken, onValueChange = { onEdit(balanceOption.copy(accessToken = it.trim())) },
                            visualTransformation = PasswordVisualTransformation(), label = { Text("附加访问令牌（可选）") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = balanceOption.userId, onValueChange = { onEdit(balanceOption.copy(userId = it.trim())) },
                            label = { Text("查询用户 ID（可选）") }, modifier = Modifier.fillMaxWidth())
                    }
                    Select(options = listOf("GET", "POST"), selectedOption = balanceOption.method,
                        onOptionSelected = { onEdit(balanceOption.copy(method = it)) }, optionToString = { it })
                    OutlinedTextField(value = balanceOption.apiPath, onValueChange = { onEdit(balanceOption.copy(apiPath = it.trim())) },
                        label = { Text("余额接口路径或同源 URL") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = balanceOption.resultPath, onValueChange = { onEdit(balanceOption.copy(resultPath = it)) },
                        isError = !isJsonExprValid(balanceOption.resultPath), label = { Text("JSON 提取表达式") },
                        supportingText = { Text("例如 data.balance 或 data.total_credits - data.total_usage") }, modifier = Modifier.fillMaxWidth())
                    BalanceHeaders(balanceOption, onEdit)
                    if (balanceOption.method == "POST") OutlinedTextField(value = balanceOption.requestBody,
                        onValueChange = { onEdit(balanceOption.copy(requestBody = it)) }, label = { Text("POST JSON") },
                        isError = runCatching { Json.parseToJsonElement(balanceOption.requestBody) }.isFailure,
                        minLines = 3, modifier = Modifier.fillMaxWidth())
                    Text("请求头和 JSON 字符串支持 {{apiKey}}、{{baseUrl}}、{{accessToken}}、{{userId}}。请求不跟随重定向。", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(value = balanceOption.unit, onValueChange = { onEdit(balanceOption.copy(unit = it.take(24))) },
                    label = { Text("自定义显示单位（可选）") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = balanceOption.timeoutSeconds.toString(),
                    onValueChange = { text -> text.toIntOrNull()?.let { onEdit(balanceOption.copy(timeoutSeconds = it.coerceIn(3, 60))) } },
                    label = { Text("请求超时（3–60 秒）") }, modifier = Modifier.fillMaxWidth())
                Button(enabled = !testing, onClick = {
                    scope.launch {
                        testing = true
                        try {
                            result = manager.getBalance(provider.copyProvider(balanceOption = balanceOption)); failed = false
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (error: Exception) {
                            failed = true
                            // Parser/network errors can contain request URLs or reflected data. Show bounded categories only.
                            result = when (error.providerStatusCode()) {
                                401, 403 -> "查询鉴权失败，请检查查询凭据与权限。"
                                429 -> "站点限流，请稍后重试。"
                                404, 405 -> "该查询接口不存在，请检查模板和路径。"
                                else -> "查询未成功，请检查地址、请求格式、提取表达式或网络；站点需提供可访问的余额接口。"
                            }
                        } finally { testing = false }
                    }
                }) { Text(if (testing) "正在查询…" else "测试余额查询") }
                result?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
}

@Composable
private fun BalanceHeaders(option: BalanceOption, onEdit: (BalanceOption) -> Unit) {
    var draft by remember(option.headers) { mutableStateOf(JsonObject(option.headers.filter { it.enabled }.associate { it.name to JsonPrimitive(it.value) }).toString()) }
    val parsed = runCatching { Json.parseToJsonElement(draft).jsonObject.also { value -> require(value.values.all { it is JsonPrimitive && it.isString }) } }.getOrNull()
    OutlinedTextField(value = draft, onValueChange = { text ->
        draft = text
        runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()?.takeIf { value -> value.values.all { it is JsonPrimitive && it.isString } }?.let { value ->
            onEdit(option.copy(headers = value.map { CustomHeader(it.key, it.value.jsonPrimitive.content) }))
        }
    }, label = { Text("自定义请求头 JSON") }, isError = parsed == null,
        visualTransformation = PasswordVisualTransformation(), supportingText = { Text("例如 {\"x-api-key\":\"{{apiKey}}\"}；默认使用 Bearer 认证，空值可移除默认头。") },
        minLines = 2, modifier = Modifier.fillMaxWidth())
}

private fun BalanceQueryType.balanceLabel(): String = when (this) {
    BalanceQueryType.AUTO -> "自动识别 / 原有配置"
    BalanceQueryType.CUSTOM -> "自定义请求"
    BalanceQueryType.NEWAPI_ACCOUNT -> "NewAPI / OneAPI 账户令牌"
    BalanceQueryType.DEEPSEEK -> "DeepSeek 钱包"
    BalanceQueryType.SILICONFLOW -> "SiliconFlow 钱包"
    BalanceQueryType.OPENROUTER -> "OpenRouter 账户余额"
    BalanceQueryType.MOONSHOT -> "Moonshot 按量余额"
    BalanceQueryType.STEPFUN -> "StepFun 账户余额"
    BalanceQueryType.NOVITA -> "Novita AI 账户余额"
    BalanceQueryType.MIMO -> "MiMo 按量余额"
}
