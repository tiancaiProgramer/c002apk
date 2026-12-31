package com.example.c001apk.compose.util

import com.example.c001apk.compose.util.Utils.getMD5
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenV3Test {
    @Test
    fun matchesUpstreamFixedTimeVectors() {
        val vectors =
            JsonParser.parseReader(javaClass.getResourceAsStream("/token_v3.json")!!.reader())
                .asJsonArray
        for (vector in vectors) {
            val item = vector.asJsonObject
            assertEquals(
                item["token"].asString,
                TokenV3.create(item["device"].asString, timestamp = item["timestamp"].asLong),
            )
        }
    }

    @Test
    fun timestampAndAppCodeChangeSignature() {
        val first = TokenV3.create("synthetic-test-device", timestamp = 1770000000)
        assertNotEquals(first, TokenV3.create("synthetic-test-device", timestamp = 1770000001))
        assertNotEquals(
            first,
            TokenV3.create("synthetic-test-device", appCode = 2604202, timestamp = 1770000000),
        )
    }

    @Test
    fun tokenWrapsBcryptResultWithV3AndYRevision() {
        val token = TokenV3.create("another-device", timestamp = 1767180000L)
        assertTrue(token.startsWith("v3"))
        val decoded = String(Base64Utils.decode(token.removePrefix("v3")), Charsets.UTF_8)
        assertTrue(decoded.startsWith("\$2y\$04\$"))
        assertEquals(60, decoded.length)
    }

    @Test
    fun pepperTableDecodesAllHundredEntries() {
        assertEquals(96, TokenV3.pepperAt(0).length)
        assertEquals("2c5c4edaa71ea8f302b69b84b7c5a22c", TokenV3.pepperAt(0).getMD5())
        assertEquals("10f66eee585918a00ef0196494a0679d", TokenV3.pepperAt(50).getMD5())
        assertEquals("acc53ab6b1ab1a0424063f6db2f297d9", TokenV3.pepperAt(81).getMD5())
        assertEquals("3778a27f782d828005c6c271c25e11c0", TokenV3.pepperAt(99).getMD5())
    }
}
