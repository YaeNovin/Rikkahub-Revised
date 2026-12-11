package me.rerere.rikkahub.ui.components.ai

import androidx.compose.foundation.clickable
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.balanceCacheIdentity
import me.rerere.ai.provider.providerStatusCode
import kotlinx.coroutines.CancellationException
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.MoneyBag02
import me.rerere.rikkahub.service.formatUserFacingError
import me.rerere.rikkahub.utils.SimpleCache
import me.rerere.rikkahub.utils.toDp
import org.koin.compose.koinInject
import java.util.concurrent.TimeUnit

private val cache = SimpleCache.builder<String, String>()
    .expireAfterWrite(2, TimeUnit.MINUTES)
    .build()

@Composable
fun ProviderBalanceText(
    providerSetting: ProviderSetting,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
) {
    if (!providerSetting.balanceOption.enabled) {
        return
    }

    val providerManager = koinInject<ProviderManager>()
    val context = LocalContext.current

    val identity = providerSetting.balanceCacheIdentity()
    var refresh by remember(identity) { mutableIntStateOf(0) }
    var lastGood by remember(identity) { mutableStateOf<String?>(null) }
    var loading by remember(identity) { mutableStateOf(false) }
    val value = produceState(initialValue = "~", key1 = identity, key2 = refresh) {
        loading = true
        value = lastGood ?: "~"
        // Check cache first
        val cachedBalance = cache.getIfPresent(identity)
        if (cachedBalance != null && refresh == 0) {
            value = cachedBalance
            lastGood = cachedBalance
        } else {
            // Fetch balance from API
            runCatching {
                val balance = providerManager.getBalance(providerSetting)
                // Cache the result
                cache.put(identity, balance)
                lastGood = balance
                value = balance
            }.onFailure {
                if (it is CancellationException) throw it
                // Don't cache error messages
                val status = it.providerStatusCode()
                value = if (lastGood != null && (status == null || status == 429 || status >= 500)) "$lastGood（刷新失败）"
                    else context.formatUserFacingError(it)
            }
        }
        loading = false
    }

    Row(
        modifier = modifier.clickable(enabled = !loading, onClickLabel = "刷新余额") { refresh++ },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = HugeIcons.MoneyBag02,
            contentDescription = null,
            modifier = Modifier.size(style.fontSize.toDp()),
            tint = color.takeOrElse { LocalContentColor.current }
        )
        Text(
            text = value.value,
            modifier = Modifier.weight(1f),
            style = style,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            color = color
        )
    }
}
