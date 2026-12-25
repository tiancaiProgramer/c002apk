package com.example.c001apk.compose.logic.repository

import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class ApiBodyTest {
    @Test fun distinguishesDenialFromEmptySuccess() {
        fun failure(response: Response<String>) =
            assertThrows(IOException::class.java) { response.requireApiBody() }.message!!
        val denied = failure(Response.error(567, "<html>private</html>".toResponseBody()))
        assertEquals("站点暂时限制了访问，请稍后重试（HTTP 567）", denied)
        assertFalse(denied.contains("private"))
        assertEquals("请求失败（HTTP 503）", failure(Response.error(503, "".toResponseBody())))
        assertEquals("服务器未返回内容（HTTP 204）", failure(Response.success<String>(204, null)))
        assertEquals("正常", Response.success("正常").requireApiBody())
    }
}
