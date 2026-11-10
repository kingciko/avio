package com.azeyn.player.security

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure contract test placeholder; device Keystore encryption is covered by instrumentation tests. */
class SecretStoreTest {
    @Test fun secretStoreClassIsPresent() {
        assertEquals("SecretStore", SecretStore::class.java.simpleName)
    }
}
