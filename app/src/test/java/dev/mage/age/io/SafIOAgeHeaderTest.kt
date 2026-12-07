/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.io

import dev.mage.age.crypto.AgeCrypto
import dev.mage.age.crypto.Identities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafIOAgeHeaderTest {
    @Test
    fun binaryHeader_isAge() {
        assertTrue(SafIO.startsLikeAge("age-encryption.org/v1\n-> X25519 abc\n"))
    }

    @Test
    fun armoredHeader_isAge() {
        assertTrue(SafIO.startsLikeAge("-----BEGIN AGE ENCRYPTED FILE-----\nYWdl\n"))
    }

    @Test
    fun otherContent_isNotAge() {
        assertFalse(SafIO.startsLikeAge("%PDF-1.7\n"))
        assertFalse(SafIO.startsLikeAge("age-encryption.org/v2\n"))
        assertFalse(SafIO.startsLikeAge(""))
        assertFalse(SafIO.startsLikeAge("-----BEGIN PGP MESSAGE-----"))
    }

    @Test
    fun htmlWrappedArmor_isExtractedWithBreaksAndEntities() {
        val html =
            "<html><head><meta charset=\"UTF-8\"/></head><body>-----BEGIN AGE ENCRYPTED FILE-----<br>" +
                "YWdl<br>&amp;x<br>-----END AGE ENCRYPTED FILE-----<br></body></html>"
        assertEquals(
            "-----BEGIN AGE ENCRYPTED FILE-----\nYWdl\n&x\n-----END AGE ENCRYPTED FILE-----\n",
            SafIO.extractArmor(html),
        )
    }

    @Test
    fun textWithoutArmor_isNotExtracted() {
        assertNull(SafIO.extractArmor("<html><body>just a page</body></html>"))
        assertNull(SafIO.extractArmor("-----BEGIN AGE ENCRYPTED FILE----- but no end"))
    }

    @Test
    fun htmlWrappedArmor_decryptsToTheOriginalMessage() {
        val id = Identities.generate()
        val recipient = Identities.recipientOf(id)
        val armored = AgeCrypto.encryptBytes(listOf(recipient), "hello from html".toByteArray(), armor = true)
        val page = "<html><body>" + String(armored, Charsets.UTF_8).replace("\n", "<br>") + "</body></html>"
        val extracted = SafIO.extractArmor(page)!!.toByteArray(Charsets.UTF_8)
        assertEquals("hello from html", String(AgeCrypto.decryptBytes(listOf(id), extracted), Charsets.UTF_8))
    }

    private fun run(bytes: ByteArray): ByteArray = SafIO.ageInputFor(java.io.ByteArrayInputStream(bytes)).readBytes()

    @Test
    fun ageInput_passesBinaryAgeThrough() {
        val bytes = "age-encryption.org/v1\n-> X25519 abc\nbody".toByteArray()
        assertTrue(bytes.contentEquals(run(bytes)))
    }

    @Test
    fun ageInput_passesPlainTextThrough() {
        val bytes = "just some notes".toByteArray()
        assertTrue(bytes.contentEquals(run(bytes)))
    }

    @Test
    fun ageInput_unwrapsHtmlArmorOnly() {
        val html = "<html><body>-----BEGIN AGE ENCRYPTED FILE-----<br>YWdl<br>-----END AGE ENCRYPTED FILE-----</body></html>"
        assertEquals(
            "-----BEGIN AGE ENCRYPTED FILE-----\nYWdl\n-----END AGE ENCRYPTED FILE-----\n",
            String(run(html.toByteArray()), Charsets.ISO_8859_1),
        )
    }

    @Test
    fun ageInput_passesLargeFilesThroughIntact() {
        val bytes = ByteArray((4 shl 20) + 1000) { (it % 251).toByte() }
        assertTrue(bytes.contentEquals(run(bytes)))
    }

    @Test
    fun isAgeContent_detectsArmorInsideHtml() {
        assertTrue(
            SafIO.isAgeContent(
                java.io.ByteArrayInputStream(
                    "<p>-----BEGIN AGE ENCRYPTED FILE-----<br>YWdl<br>-----END AGE ENCRYPTED FILE-----</p>".toByteArray(),
                ),
            ),
        )
        assertFalse(SafIO.isAgeContent(java.io.ByteArrayInputStream("<p>plain</p>".toByteArray())))
    }
}
