package com.example.c001apk.compose.logic.datastore

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolVersionTest {
    private val current = CoolapkProtocolVersion()

    @Test
    fun bundledDefaultsUpgradeWithoutReplacingExistingAccountOrId() = runBlocking {
        for (legacy in listOf(
            CoolapkProtocolVersion("16.7.0", "2610291", "16"),
            CoolapkProtocolVersion("16.1.3", "2604022", "16"),
            CoolapkProtocolVersion("13.4.1", "2312121", "13"),
        )) {
            val old = UserPreferencesCompat.default().copy(
                versionName = legacy.name,
                versionCode = legacy.code,
                apiVersion = legacy.api,
                szlmId = "existing-device-id",
                uid = "account",
                token = "secret",
                userAgent = "test +CoolMarket/${legacy.name}-${legacy.code}-universal",
            )
            val migrated =
                UserPreferencesSerializer().readFrom(old.toProto().toByteArray().inputStream())
            assertEquals(current, migrated.protocolVersion())
            assertEquals(old.szlmId, migrated.szlmId)
            assertEquals(old.uid, migrated.uid)
            assertEquals(old.token, migrated.token)
            assertEquals("test +CoolMarket/16.7.5-2612081-universal", migrated.userAgent)
            assertEquals(migrated, migrated.upgradeDefaultProtocol())
        }
        val custom = UserPreferencesCompat.default().copy(
            versionName = "16.6.4",
            versionCode = "2609291",
            apiVersion = "16",
            userAgent = "test +CoolMarket/16.6.4-2609291-universal",
        )
        assertEquals(custom, custom.upgradeDefaultProtocol())
    }

    @Test
    fun explicitlySelectedLegacyVersionIsNotMigratedBack() = runBlocking {
        for (version in listOf(
            CoolapkProtocolVersion("16.7.0", "2610291", "16"),
            CoolapkProtocolVersion("16.1.3", "2604022", "16"),
            CoolapkProtocolVersion("13.4.1", "2312121", "13"),
        )) {
            val selected = UserPreferencesCompat.default().withProtocolVersion(version)
            assertTrue(selected.protocolVersionCustomized)
            val restored =
                UserPreferencesSerializer().readFrom(selected.toProto().toByteArray().inputStream())
            assertEquals(selected, restored)
        }
    }
}
