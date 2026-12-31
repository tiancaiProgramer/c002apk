package com.example.c001apk.compose.util

import com.example.c001apk.compose.constant.Constants.APP_ID
import com.example.c001apk.compose.constant.Constants.CHANNEL
import com.example.c001apk.compose.constant.Constants.DARK_MODE
import com.example.c001apk.compose.constant.Constants.LOCALE
import com.example.c001apk.compose.constant.Constants.MODE
import com.example.c001apk.compose.constant.Constants.REQUEST_WITH
import com.example.c001apk.compose.util.CookieUtil.SESSID
import com.example.c001apk.compose.util.TokenDeviceUtils.getTokenV2
import com.example.c001apk.compose.util.TokenDeviceUtils.getTokenV3
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Created by bggRGjQaUbCoE on 2024/6/3
 */
object AddCookiesInterceptor : Interceptor {

    private const val USE_TOKEN_V3 = true

    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val builder: Request.Builder = request.newBuilder()
        val isFeedWrite = request.method == "POST" && request.url.host == "api.coolapk.com" &&
                request.url.encodedPath in setOf("/v6/feed/reply", "/v6/feed/createFeed")
        val deviceCode = if (isFeedWrite) {
            TokenDeviceUtils.withFirstComponent(CookieUtil.xAppDevice, CookieUtil.szlmId)
        } else CookieUtil.xAppDevice
        val token = if (USE_TOKEN_V3) deviceCode.getTokenV3() else deviceCode.getTokenV2()
        builder.apply {
            addHeader("User-Agent", CookieUtil.userAgent)
            addHeader("X-Requested-With", REQUEST_WITH)
            addHeader("X-Sdk-Int", CookieUtil.sdkInt)
            addHeader("X-Sdk-Locale", LOCALE)
            addHeader("X-App-Id", APP_ID)
            addHeader("X-App-Token", token)
            addHeader("X-App-Version", CookieUtil.versionName)
            addHeader("X-App-Code", CookieUtil.versionCode)
            addHeader("X-Api-Version", CookieUtil.apiVersion)
            addHeader("X-App-Device", deviceCode)
            addHeader("X-Dark-Mode", DARK_MODE)
            addHeader("X-App-Channel", CHANNEL)
            addHeader("X-App-Mode", MODE)
            addHeader("X-App-Supported", CookieUtil.versionCode)
            addHeader("Content-Type", "application/x-www-form-urlencoded")
            if (CookieUtil.isLogin)
                addHeader(
                    "Cookie",
                    "uid=${CookieUtil.uid}; username=${CookieUtil.username}; token=${CookieUtil.token}"
                )
            else addHeader("Cookie", SESSID)
        }
        return chain.proceed(CommentCaptcha.applyTo(CommentApiCompat.applyTo(builder.build())))
    }
}
