/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.io

import dev.mage.age.crypto.Identities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentRouterTest {
    private val classic = Identities.encode(Identities.recipientOf(Identities.generate()))
    private val pq = Identities.encode(Identities.recipientOf(Identities.generate(postQuantum = true)))

    @Test
    fun keyFromFragment_acceptsClassicAndPostQuantumKeys() {
        assertEquals(classic, IntentRouter.keyFromFragment(classic))
        assertEquals(pq, IntentRouter.keyFromFragment(pq))
    }

    @Test
    fun keyFromFragment_lowercasesUppercaseScan() {
        assertEquals(pq, IntentRouter.keyFromFragment(pq.uppercase()))
    }

    @Test
    fun keyFromFragment_rejectsEverythingElse() {
        assertNull(IntentRouter.keyFromFragment(null))
        assertNull(IntentRouter.keyFromFragment(""))
        assertNull(IntentRouter.keyFromFragment("AGE-SECRET-KEY-1QQQQ")) // a private key must never be accepted
        assertNull(IntentRouter.keyFromFragment("ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIDUMMY"))
        assertNull(IntentRouter.keyFromFragment("https://example.com"))
        assertNull(IntentRouter.keyFromFragment("age1notarealkeyatall"))
        assertNull(IntentRouter.keyFromFragment(classic.dropLast(1) + "q")) // one character off: bad checksum
    }

    @Test
    fun linkFor_roundTripsThroughTheRouter() {
        for (key in listOf(classic, pq)) {
            val link = java.net.URI(IntentRouter.linkFor(key))
            assertTrue(IntentRouter.isAppLink(link.host, link.path))
            assertEquals(key, IntentRouter.keyFromFragment(link.fragment))
        }
    }

    @Test
    fun keyFromLink_readsAPastedLinkFromAnyHttpsHost() {
        assertEquals(pq, IntentRouter.keyFromLink("https://example.com/page/#$pq"))
        assertEquals(classic, IntentRouter.keyFromLink("  https://relay.example/#$classic  "))
        assertNull(IntentRouter.keyFromLink("http://example.com/#$pq")) // not https
        assertNull(IntentRouter.keyFromLink(pq)) // a bare key is not a link
        assertNull(IntentRouter.keyFromLink("https://example.com/#AGE-SECRET-KEY-1QQQQ"))
        assertNull(IntentRouter.keyFromLink("https://example.com/"))
    }

    @Test
    fun customLinkBase_isBuiltOnAndValidated() {
        assertEquals("https://relay.example/k/#$pq", IntentRouter.linkFor(pq, "https://relay.example/k"))
        assertTrue(IntentRouter.isHttpsBase("https://relay.example/k/"))
        assertFalse(IntentRouter.isHttpsBase("http://relay.example/k/"))
        assertFalse(IntentRouter.isHttpsBase("https://relay.example/k?x=1"))
        assertFalse(IntentRouter.isHttpsBase("https://relay.example/k#frag"))
        assertFalse(IntentRouter.isHttpsBase("not a url"))
    }

    @Test
    fun isAppLink_matchesOnlyTheKeyPage() {
        assertTrue(IntentRouter.isAppLink("elcruncharino.github.io", "/mage/mage-link/"))
        assertTrue(IntentRouter.isAppLink("elcruncharino.github.io", "/mage/mage-link"))
        assertFalse(IntentRouter.isAppLink("elcruncharino.github.io", "/other/"))
        assertFalse(IntentRouter.isAppLink("elcruncharino.github.io", "/mage/mage-linkx"))
        assertFalse(IntentRouter.isAppLink("example.com", "/mage/mage-link/"))
        assertFalse(IntentRouter.isAppLink(null, null))
    }
}
