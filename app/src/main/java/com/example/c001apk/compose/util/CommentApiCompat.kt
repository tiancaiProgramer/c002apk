package com.example.c001apk.compose.util

import com.example.c001apk.compose.util.TokenDeviceUtils.getTokenV3
import okhttp3.Request

/** Legacy comment profiles were retired server-side; retain newer configured profiles. */
internal object CommentApiCompat {
    private const val VERSION_NAME = "16.7.5"
    private const val VERSION_CODE = "2612081"
    private val clientSuffix = Regex("(?<=\\+CoolMarket/)[^\\s]+")

    fun applyTo(request: Request): Request {
        if (request.method != "GET" ||
            request.url.host !in setOf("api.coolapk.com", "api2.coolapk.com") ||
            request.url.encodedPath != "/v6/feed/replyList") return request
        val configuredCode = request.header("X-App-Code")?.toLongOrNull() ?: return request
        if (configuredCode >= VERSION_CODE.toLong()) return request

        val rewritten = request.newBuilder()
            .header("X-App-Version", VERSION_NAME)
            .header("X-App-Code", VERSION_CODE)
            .header("X-App-Supported", VERSION_CODE)
            .header("X-Api-Version", "16")
            .apply {
                request.header("User-Agent")?.let { agent ->
                    header("User-Agent", clientSuffix.replace(agent,
                        "$VERSION_NAME-$VERSION_CODE-universal"))
                }
            }.build()
        val token = rewritten.header("X-App-Token").orEmpty()
        val device = rewritten.header("X-App-Device").orEmpty()
        if (!token.startsWith("v3") || device.isEmpty()) return rewritten
        return rewritten.newBuilder()
            .header("X-App-Token", device.getTokenV3(VERSION_CODE))
            .build()
    }
}
