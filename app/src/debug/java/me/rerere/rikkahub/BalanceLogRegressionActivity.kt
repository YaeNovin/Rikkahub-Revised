package me.rerere.rikkahub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.rerere.common.android.BalanceLogContext
import me.rerere.common.android.LogEntry
import me.rerere.rikkahub.ui.pages.log.*

/** Uses production index, grouping and rows without reading or writing real log storage. */
class BalanceLogRegressionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val now = System.currentTimeMillis()
        val entries = listOf(
            LogEntry.RequestLog(timestamp = now, tag = "HTTP", method = "GET", url = "https://console.fixture/first-balance", responseCode = 200,
                balance = BalanceLogContext("https://relay.fixture/v1", "Google group")),
            LogEntry.RequestLog(timestamp = now, tag = "HTTP", method = "GET", url = "https://console.fixture/second-balance", responseCode = 200,
                balance = BalanceLogContext("https://relay.fixture/v1beta", "Claude group")),
            LogEntry.RequestLog(timestamp = now, tag = "HTTP", method = "GET", url = "https://api.github.com/repos/fixture/example", responseCode = 200),
            LogEntry.RequestLog(timestamp = now, tag = "HTTP", method = "GET", url = "https://search.fixture/query", responseCode = 200),
        )
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var provider by remember { mutableStateOf<String?>(null) }
                val index = remember(provider) { buildDiagnosticIndex(entries, provider, DiagnosticFilter(), DiagnosticFilter(), now) }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                        TextButton(onClick = { provider = if (isBalanceProviderKey(provider)) BALANCE_REQUESTS_KEY else null }) { Text("返回") }
                        Text(if (provider == null) "请求日志" else "余额查询")
                        LazyColumn(Modifier.weight(1f)) {
                            when {
                                provider == null -> diagnosticProviderGroups(index.providers) { provider = it }
                                provider == BALANCE_REQUESTS_KEY -> diagnosticProviderGroups(index.balanceProviders) { provider = it }
                                else -> items(index.requests) { RequestDiagnosticRow(it) {} }
                            }
                        }
                    }
                }
            }
        }
    }
}
