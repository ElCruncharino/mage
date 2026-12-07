/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.qr

import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import dev.mage.age.crypto.Identities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MultipartQrTest {
    private val pqKey = Identities.encode(Identities.recipientOf(Identities.generate(postQuantum = true)))

    @Test
    fun postQuantumKey_roundTripsThroughFramesWithLoss() {
        assertTrue(MultipartQr.needsMultipart(pqKey))
        val encoder = MultipartQr.encoder(pqKey)
        val decoder = MultipartQr.Decoder()
        val rng = Random(7)
        var key: String? = null
        var sent = 0
        // Drop 40% of frames at random. The fountain code must still rebuild the key from the rest.
        while (key == null && sent < 1000) {
            val frame = encoder.nextPart()
            sent++
            if (rng.nextDouble() < 0.4) continue
            key = decoder.receive(frame)
        }
        assertEquals(pqKey, key)
    }

    @Test
    fun frames_areSmallEnoughToScanAtADistance() {
        val encoder = MultipartQr.encoder(pqKey)
        val hints = mapOf(EncodeHintType.MARGIN to 1)
        repeat(30) {
            val frame = encoder.nextPart().uppercase()
            val matrix = Encoder.encode(frame, ErrorCorrectionLevel.M, hints).matrix
            // A single code for the whole key is 134 modules wide. Frames must stay well under that.
            assertTrue("frame is ${matrix.width} modules wide", matrix.width <= 70)
        }
    }

    @Test
    fun shortKey_isNotAnimated() {
        val short = Identities.encode(Identities.recipientOf(Identities.generate()))
        assertFalse(MultipartQr.needsMultipart(short))
    }

    @Test
    fun nonFrame_isIgnored() {
        assertNull(MultipartQr.Decoder().receive("age1notaframe"))
    }

    @Test
    fun cborText_roundTripsAcrossHeadSizes() {
        for (n in listOf(0, 23, 24, 255, 256, 1959, 65535)) {
            val text = "a".repeat(n)
            assertEquals(text, MultipartQr.textFromCbor(MultipartQr.cborText(text)))
        }
    }

    @Test
    fun textFromCbor_rejectsMalformedBytes() {
        assertNull(MultipartQr.textFromCbor(byteArrayOf()))
        assertNull(MultipartQr.textFromCbor(byteArrayOf(0x78))) // length head cut short
        assertNull(MultipartQr.textFromCbor(byteArrayOf(0x79, 0x00))) // 2-byte length cut short
        assertNull(MultipartQr.textFromCbor(byteArrayOf(0x62, 0x61))) // says 2 bytes, has 1
        assertNull(MultipartQr.textFromCbor(byteArrayOf(0x01))) // not a text string
    }

    @Test
    fun bothFits_roundTripWithLoss() {
        for (fit in MultipartQr.Fit.entries) {
            val encoder = MultipartQr.encoder(pqKey, fit)
            val decoder = MultipartQr.Decoder()
            val rng = Random(11)
            var key: String? = null
            var sent = 0
            while (key == null && sent < 2000) {
                val frame = encoder.nextPart()
                sent++
                if (rng.nextDouble() < 0.3) continue
                key = decoder.receive(frame)
            }
            assertEquals("fit $fit", pqKey, key)
        }
    }
}
