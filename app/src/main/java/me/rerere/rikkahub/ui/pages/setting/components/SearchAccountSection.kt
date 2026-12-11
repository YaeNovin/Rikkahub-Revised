package me.rerere.rikkahub.ui.pages.setting.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Refresh03
import me.rerere.rikkahub.ui.components.ui.Select
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.search.SearchAccountNotice
import me.rerere.search.SearchAccountResult
import me.rerere.search.SearchAccountService
import me.rerere.search.SearchServiceOptions
import me.rerere.search.searchAccountConnections
import me.rerere.search.searchAccountNotice
import me.rerere.search.searchAccountProvider
import org.koin.compose.koinInject

@Composable
internal fun SearchAccountSection(options: SearchServiceOptions) {
    val provider = options.searchAccountProvider()
    val notice = options.searchAccountNotice()
    if (provider == null && notice == null) return
    Card(colors = CardDefaults.cardColors(containerColor = CustomColors.listItemColors.containerColor)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("余额与额度", style = MaterialTheme.typography.titleMedium)
            if (provider == null) {
                SearchAccountNoticeContent(notice!!)
            } else {
                SearchAccountQueryContent(options)
            }
        }
    }
}

@Composable
internal fun SearchAccountNoticeContent(notice: SearchAccountNotice) {
    val uriHandler = LocalUriHandler.current
    Text(notice.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    notice.consoleUrl?.let { url ->
        TextButton(onClick = { uriHandler.openUri(url) }) { Text("前往官方控制台") }
    }
}

@Composable
private fun SearchAccountQueryContent(options: SearchServiceOptions) {
    val service = koinInject<SearchAccountService>()
    val connections = remember(options) { options.searchAccountConnections() }
    var selected by remember(options.id) { mutableIntStateOf(0) }
    val selectedIndex = selected.coerceIn(0, (connections.size - 1).coerceAtLeast(0))
    val connection = connections.getOrNull(selectedIndex)
    var result by remember(connection?.identity) { mutableStateOf<SearchAccountResult?>(null) }
    var loading by remember(connection?.identity) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current

    // Read the in-memory cache only. Composition, navigation and editing never cause a request.
    LaunchedEffect(connection?.identity) {
        result = connection?.let { service.cached(it) }
    }
    if (connections.size > 1) {
        Select(options = connections.indices.toList(), selectedOption = selectedIndex,
            onOptionSelected = { selected = it }, optionToString = { "密钥 ${it + 1}" })
        Text("按所选密钥查询，不随机切换或累加不同账户的余额。", style = MaterialTheme.typography.bodySmall)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (connection == null) "填写搜索 API 密钥后可查询" else "使用当前搜索密钥查询",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        IconButton(enabled = connection != null && !loading, onClick = {
            val target = connection ?: return@IconButton
            scope.launch {
                loading = true
                try { result = service.query(target, refresh = true) }
                finally { loading = false }
            }
        }) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(HugeIcons.Refresh03, contentDescription = "查询或刷新余额与额度")
        }
    }
    when (val current = result) {
        is SearchAccountResult.Success -> current.metrics.forEach { metric ->
            Text("${metric.label}：${metric.value}", style = MaterialTheme.typography.bodyMedium)
        }
        is SearchAccountResult.Failure -> Text(current.error.message, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
        null -> Unit
    }
    Text("仅点击查询时发送请求。成功结果缓存 5 分钟；刷新至少间隔 1 分钟，限流时遵循服务端等待时间。credits 不换算为资金余额。",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    options.searchAccountProvider()?.let { provider ->
        TextButton(onClick = { uriHandler.openUri(provider.consoleUrl) }) { Text("前往官方控制台") }
    }
}
