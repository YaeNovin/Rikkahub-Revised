package me.rerere.search

data class SearchAccountNotice(val message: String, val consoleUrl: String? = null)

val ANYSEARCH_ACCOUNT_NOTICE = SearchAccountNotice(
    "免费额度与付费 credits 以 AnySearch 控制台为准，应用暂不提供自动余额查询。",
    "https://www.anysearch.com/console",
)

/** Unsupported does not mean zero. Never probe console/session APIs with a search credential. */
fun SearchServiceOptions.searchAccountNotice(): SearchAccountNotice? = when (this) {
    is SearchServiceOptions.AnySearchOptions -> ANYSEARCH_ACCOUNT_NOTICE
    is SearchServiceOptions.ExaOptions -> SearchAccountNotice(
        "搜索密钥暂不用于查询账户余额；Exa Team Management 用量接口需单独开通并使用服务账户密钥。", "https://dashboard.exa.ai")
    is SearchServiceOptions.JinaOptions -> SearchAccountNotice(
        "Jina 使用 Token 余额，应用暂不提供自动查询，请在官方控制台查看。", "https://jina.ai/reader/")
    is SearchServiceOptions.GrokOptions -> SearchAccountNotice(
        "xAI 的账户管理接口需要团队与管理密钥，不能使用搜索密钥代替。自定义代理的余额请到对应供应商查看。", "https://console.x.ai")
    is SearchServiceOptions.PerplexityOptions -> SearchAccountNotice(
        "暂不支持使用当前搜索密钥自动查询余额；组织用量统计不等同于 API 预付余额。", "https://www.perplexity.ai/settings/api")
    is SearchServiceOptions.BraveOptions -> SearchAccountNotice(
        "响应中的速率限制不等同于账户余额，请在 Brave 控制台查看订阅与用量。", "https://api-dashboard.search.brave.com")
    is SearchServiceOptions.VolcengineOptions -> SearchAccountNotice(
        "Custom / Global 搜索密钥不能直接作为火山账户账务凭据，余额请在对应服务控制台查看。", "https://console.volcengine.com")
    is SearchServiceOptions.ZhipuOptions -> SearchAccountNotice(
        "暂不支持自动查询余额，请在智谱控制台查看。", "https://bigmodel.cn")
    is SearchServiceOptions.MetasoOptions -> SearchAccountNotice(
        "暂不支持自动查询余额，请在秘塔搜索 API 控制台查看。", "https://metaso.cn")
    is SearchServiceOptions.SerperOptions -> SearchAccountNotice(
        "暂不支持自动查询余额，请在 Serper 控制台查看 credits。", "https://serper.dev")
    is SearchServiceOptions.TinyfishOptions -> SearchAccountNotice(
        "暂不支持自动查询余额；限速或搜索次数不换算为资金余额。", "https://www.tinyfish.ai")
    is SearchServiceOptions.OllamaOptions -> SearchAccountNotice(
        "订阅限额与账户资金余额不同，请在 Ollama 控制台查看。", "https://ollama.com/settings")
    is SearchServiceOptions.RikkaHubOptions -> SearchAccountNotice(
        "此搜索服务暂不支持自动查询余额。")
    else -> null
}
