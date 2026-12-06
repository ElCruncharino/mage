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
        // Uppercase packs into the smaller alphanumeric QR mode. Keys are lowercased on scan, and
        // UR frames are case-insensitive.
        val payload = if (text.startsWith("age1") || MultipartQr.isFrame(text)) text.uppercase() else text
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0, hints)
        // Whole pixels per module. A fractional scale blurs module edges, and scanners then fail.
        val scale = maxOf(1, sizePx / matrix.width)
        val code = matrix.width * scale
        // Always sizePx square, code centred on white, so animated frames keep one size on screen.
        val origin = (sizePx - code) / 2
        val pixels =
            IntArray(sizePx * sizePx) { i ->
                val x = i % sizePx - origin
                val y = i / sizePx - origin
                val dark = x in 0 until code && y in 0 until code && matrix.get(x / scale, y / scale)
                if (dark) Color.BLACK else Color.WHITE
            }
        return createBitmap(sizePx, sizePx).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }
}
