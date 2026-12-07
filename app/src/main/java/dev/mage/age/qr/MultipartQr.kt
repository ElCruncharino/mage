/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.qr

import com.sparrowwallet.hummingbird.ResultType
import com.sparrowwallet.hummingbird.UR
import com.sparrowwallet.hummingbird.URDecoder
import com.sparrowwallet.hummingbird.UREncoder

/**
 * Animated multi-part QR (UR / MUR, BCR-2020-005 and BCR-2024-001) for keys too long for one code.
 * Fountain coding comes from Hummingbird (Sparrow Wallet, Apache-2.0), a Java port of Blockchain
 * Commons' bc-ur.
 *
 * The payload is the key text as a CBOR text string under the UR type "age". That type is not in the
 * BCR-2020-006 registry, so other UR readers won't interpret it. Only Mage reads it.
 */
object MultipartQr {
    /** Longer keys go out as an animated sequence. Ceiling: one code this long scans poorly at distance. */
    const val SINGLE_QR_MAX = 400

    private const val TYPE = "age"

    private const val MIN_FRAGMENT_BYTES = 10

    /**
     * How the sender sizes its frames. The receiver reads either, since each frame states its own size.
     * [CLOSE] sends fewer, denser frames, fast when the phone is held near the screen. [FAR] sends more,
     * sparser frames, which still read from further away. Sizes from a simulated camera sweep.
     */
    enum class Fit(
        val fragmentBytes: Int,
    ) {
        CLOSE(400),
        FAR(50),
        ;

        companion object {
            /** The fit with this name, or [FAR] for a missing or unknown name. */
            fun fromName(name: String?): Fit = entries.firstOrNull { it.name == name } ?: FAR
        }
    }

    fun needsMultipart(text: String): Boolean = text.length > SINGLE_QR_MAX

    fun isFrame(scanned: String): Boolean = scanned.startsWith("ur:", ignoreCase = true)

    /** Endless frame source for [text]. Call nextPart() for each frame to display. */
    fun encoder(
        text: String,
        fit: Fit = Fit.FAR,
    ): UREncoder = UREncoder(UR(TYPE, cborText(text)), fit.fragmentBytes, MIN_FRAGMENT_BYTES, 0L)

    /** Collects scanned frames until the whole key is rebuilt. Keep one per scan session. */
    class Decoder {
        private val decoder = URDecoder()

        val received: Int get() = decoder.receivedPartIndexes.size

        val expected: Int get() = runCatching { decoder.expectedPartCount }.getOrDefault(0)

        /** Frames read so far, including mixed parts that complete the key without adding a new source part. */
        val frames: Int get() = decoder.processedPartsCount

        /** Feeds one scanned frame. Returns the full key once complete, otherwise null. */
        fun receive(frame: String): String? {
            if (!isFrame(frame)) return null
            decoder.receivePart(frame)
            val result = decoder.result ?: return null
            if (result.type != ResultType.SUCCESS) return null
            return textFromCbor(result.ur.cborBytes)
        }
    }

    // CBOR text string (major type 3): the 1-, 2- or 3-byte head used for keys up to 65535 bytes.
    internal fun cborText(text: String): ByteArray {
        val bytes = text.toByteArray(Charsets.UTF_8)
        require(bytes.size < 65536) { "key too long for a UR frame" }
        val head =
            when {
                bytes.size < 24 -> byteArrayOf((0x60 or bytes.size).toByte())
                bytes.size < 256 -> byteArrayOf(0x78, bytes.size.toByte())
                else -> byteArrayOf(0x79, (bytes.size shr 8).toByte(), bytes.size.toByte())
            }
        return head + bytes
    }

    internal fun textFromCbor(b: ByteArray): String? {
        val h = b.firstOrNull()?.toInt()?.and(0xff) ?: return null
        val start =
            if (h in 0x60..0x77) {
                1
            } else if (h == 0x78) {
                2
            } else if (h == 0x79) {
                3
            } else {
                return null
            }
        if (b.size < start) return null
        val len =
            when (h) {
                0x78 -> b[1].toInt() and 0xff
                0x79 -> ((b[1].toInt() and 0xff) shl 8) or (b[2].toInt() and 0xff)
                else -> h - 0x60
            }
        if (b.size != start + len) return null
        return String(b, start, len, Charsets.UTF_8)
    }
}
