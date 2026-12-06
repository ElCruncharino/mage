/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.qr

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Renders a string (an `age1...` recipient) as a QR-code [Bitmap], offline via ZXing. */
object QrEncoder {
    fun encode(
        text: String,
        sizePx: Int = 720,
    ): Bitmap {
        val hints =
            mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
        // Uppercase bech32 packs into a much smaller QR code. The scanner lowercases it again.
        val payload = if (text.startsWith("age1")) text.uppercase() else text
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val w = matrix.width
        val h = matrix.height
        // setPixels in row chunks is much faster than per-pixel setPixel for a full QR.
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val offset = y * w
            for (x in 0 until w) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        return createBitmap(w, h).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }
}
