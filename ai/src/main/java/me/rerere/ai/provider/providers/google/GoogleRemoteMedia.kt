package me.rerere.ai.provider.providers.google

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.common.http.awaitAndUse
import okhttp3.Authenticator
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.toByteString
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

private const val REMOTE_IMAGE_BUDGET = 20L * 1024 * 1024
private const val MAX_IMAGE_REDIRECTS = 5

/** GenerateContent inlineData needs bytes, never a remote URL. Keep downloads request-local. */
internal suspend fun prepareGoogleRemoteImages(client: OkHttpClient, messages: List<UIMessage>): List<UIMessage> = withContext(Dispatchers.IO) {
    val downloads = mutableMapOf<String, String>()
    var remaining = REMOTE_IMAGE_BUDGET
    val dnsCache = ConcurrentHashMap<String, List<InetAddress>>()
    val publicDns = Dns { hostname ->
        dnsCache[hostname] ?: run {
            val addresses = Dns.SYSTEM.lookup(hostname)
            require(addresses.isNotEmpty() && addresses.all(::isPublicInternetAddress)) {
                "远程图片地址指向本地或保留网络，已拒绝读取。"
            }
            dnsCache.putIfAbsent(hostname, addresses) ?: addresses
        }
    }
    val mediaClient = client.newBuilder()
        .authenticator(Authenticator.NONE)
        .proxyAuthenticator(Authenticator.NONE)
        .followRedirects(false)
        .followSslRedirects(false)
        .dns(publicDns)
        .build()

    suspend fun download(url: HttpUrl): String {
        requireSafeRemoteImageUrl(url)
        var currentUrl = url
        repeat(MAX_IMAGE_REDIRECTS + 1) { redirectCount ->
            var redirect: HttpUrl? = null
            val data = mediaClient.newCall(Request.Builder().url(currentUrl).get().build()).awaitAndUse { response ->
                if (response.isRedirect) {
                    require(redirectCount < MAX_IMAGE_REDIRECTS) { "远程图片重定向次数过多。" }
                    val location = response.header("Location")
                        ?: error("远程图片重定向缺少目标地址。")
                    redirect = currentUrl.resolve(location)
                        ?: error("远程图片重定向地址无效。")
                    requireSafeRemoteImageUrl(checkNotNull(redirect))
                    null
                } else {
                    require(response.isSuccessful) { "远程图片下载失败（HTTP ${response.code}），请重新选择附件。" }
                    val body = requireNotNull(response.body) { "远程图片为空。" }
                    require(body.contentLength() <= remaining) { "远程图片总大小超过 20 MiB。" }
                    val source = body.source()
                    source.request(remaining + 1)
                    val bytes = source.buffer.readByteArray()
                    require(bytes.isNotEmpty() && bytes.size <= remaining) { "远程图片为空或总大小超过 20 MiB。" }
                    val mime = body.contentType()?.let { "${it.type}/${it.subtype}" }
                    require(mime in setOf("image/png", "image/jpeg", "image/gif", "image/webp", "image/heic", "image/heif")) {
                        "远程图片的 Content-Type 不受支持，请下载后作为本地图片发送。"
                    }
                    remaining -= bytes.size
                    "data:$mime;base64,${bytes.toByteString().base64()}"
                }
            }
            if (data != null) return data
            currentUrl = checkNotNull(redirect)
        }
        error("远程图片下载失败。")
    }

    suspend fun part(value: UIMessagePart): UIMessagePart = when (value) {
        is UIMessagePart.Image -> if (value.url.startsWith("https://", ignoreCase = true) || value.url.startsWith("http://", ignoreCase = true)) {
            val url = value.url.toHttpUrlOrNull() ?: error("远程图片地址无效。")
            val data = downloads[url.toString()] ?: download(url).also { downloads[url.toString()] = it }
            value.copy(url = data)
        } else value
        is UIMessagePart.Tool -> value.copy(output = value.output.map { output -> part(output) })
        else -> value
    }
    messages.map { message -> message.copy(parts = message.parts.map { part(it) }) }
}

private fun requireSafeRemoteImageUrl(url: HttpUrl) {
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty()) {
        "远程图片只允许使用不含凭据的 HTTPS 地址。"
    }
    val host = url.host.lowercase()
    require(host != "localhost" && !host.endsWith(".localhost") && !host.endsWith(".local") && !host.endsWith(".internal")) {
        "远程图片地址指向本地网络，已拒绝读取。"
    }
    if (host.contains(':') || host.matches(Regex("\\d{1,3}(?:\\.\\d{1,3}){3}"))) {
        val address = runCatching { InetAddress.getByName(host) }.getOrNull()
            ?: error("远程图片地址无效。")
        require(isPublicInternetAddress(address)) { "远程图片地址指向本地或保留网络，已拒绝读取。" }
    }
}

internal fun isPublicInternetAddress(address: InetAddress): Boolean {
    if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
        address.isSiteLocalAddress || address.isMulticastAddress
    ) return false

    val bytes = address.address.map { it.toInt() and 0xff }
    if (address is Inet4Address) {
        val first = bytes[0]
        val second = bytes[1]
        val third = bytes[2]
        return when {
            first == 0 || first == 10 || first == 127 || first >= 224 -> false
            first == 100 && second in 64..127 -> false
            first == 169 && second == 254 -> false
            first == 172 && second in 16..31 -> false
            first == 192 && second == 0 && third == 0 -> false
            first == 192 && second == 0 && third == 2 -> false
            first == 192 && second == 168 -> false
            first == 198 && second in 18..19 -> false
            first == 198 && second == 51 && third == 100 -> false
            first == 203 && second == 0 && third == 113 -> false
            else -> true
        }
    }

    // Only IPv6 global-unicast space (2000::/3) is accepted. This excludes ULA,
    // link-local, multicast, mapped private IPv4, and well-known NAT64 prefixes.
    return bytes.size == 16 && (bytes[0] and 0xe0) == 0x20
}
