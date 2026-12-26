package com.koryei.antenna

import com.koryei.antenna.data.Vault
import javax.crypto.AEADBadTagException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class VaultTest {
    private val vault = Vault { ByteArray(32) { it.toByte() } }

    @Test
    fun sealedTextOpensOnlyInItsOwnPlace() {
        val sealed = vault.seal("Northwind News", "a/recent/1")
        assertEquals("Northwind News", vault.open(sealed, "a/recent/1"))
        assertFalse(sealed.decodeToString().contains("Northwind"))
        assertThrows(AEADBadTagException::class.java) { vault.open(sealed, "a/recent/2") }
    }

    @Test
    fun anotherKeyCannotOpenIt() {
        val sealed = vault.seal("Northwind News", "place")
        val other = Vault { ByteArray(32) }
        assertThrows(AEADBadTagException::class.java) { other.open(sealed, "place") }
    }

    @Test
    fun idsAreStableAndHideTheName() {
        assertEquals(vault.id("vod:42"), vault.id("vod:42"))
        assertNotEquals(vault.id("vod:42"), vault.id("vod:43"))
        assertFalse(vault.id("vod:42").contains("vod"))
    }
}
