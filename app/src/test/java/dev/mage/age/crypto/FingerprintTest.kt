/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FingerprintTest {
    @Test
    fun fingerprint_isSshStyleStableAndKeySpecific() {
        val key = Identities.encode(Identities.recipientOf(Identities.generate()))
        val fp = Recipients.fingerprint(key)
        assertTrue(fp, fp.matches(Regex("SHA256:[A-Za-z0-9+/]{43}")))
        assertEquals(fp, Recipients.fingerprint(key))
        assertNotEquals(fp, Recipients.fingerprint(key + "x"))
    }

    @Test
    fun matchesScan_acceptsTheSameKeyAndRejectsOthers() {
        val key = Identities.encode(Identities.recipientOf(Identities.generate(postQuantum = true)))
        val other = Identities.encode(Identities.recipientOf(Identities.generate()))
        assertTrue(Recipients.matchesScan(key, key))
        assertTrue(Recipients.matchesScan(key.uppercase(), key))
        assertFalse(Recipients.matchesScan(other, key))
        assertFalse(Recipients.matchesScan("not a key", key))
        assertFalse(Recipients.matchesScan("", key))
    }
}
