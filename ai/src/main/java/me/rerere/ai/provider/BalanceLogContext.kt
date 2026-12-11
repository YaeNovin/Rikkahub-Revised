package me.rerere.ai.provider

import me.rerere.common.android.BalanceLogContext
import me.rerere.common.android.normalizeBalanceLogBaseUrl

internal fun ProviderSetting.balanceLogContext() = BalanceLogContext(
    baseUrl = normalizeBalanceLogBaseUrl(gatewayBaseUrl()), provider = name,
)
