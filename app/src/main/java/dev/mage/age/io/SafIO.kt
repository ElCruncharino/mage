/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.io

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.mage.age.crypto.AgeCrypto
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Storage Access Framework helpers: open input/output streams on `content://` URIs and read display
 * metadata. Streaming is used throughout (the crypto facade copies stream-to-stream) so even large
 * files never sit fully in memory.
 */
object SafIO {
    /** Open an [InputStream] for reading [uri]. Caller closes it (use `.use { }`). */
    fun openInput(
        context: Context,
        uri: Uri,
    ): InputStream =
        context.contentResolver.openInputStream(uri)
            ?: error("Unable to open the selected file for reading")

    /** Open an [OutputStream] for writing [uri]. Caller closes it (use `.use { }`). */
    fun openOutput(
        context: Context,
        uri: Uri,
    ): OutputStream =
        context.contentResolver.openOutputStream(uri)
            ?: error("Unable to open the selected location for writing")

    /** The human-facing file name for [uri], or null if it cannot be resolved. */
    fun displayName(
        context: Context,
        uri: Uri,
    ): String? {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment
    }

    /**
     * The size of [uri] in bytes, or null if genuinely unknown. Tries the `OpenableColumns.SIZE`
     * metadata column first, then falls back to the file descriptor's length — the column is absent
     * for many content providers, and callers use this for an OOM guard, so a too-eager null would
     * silently disable that guard.
     */
    fun sizeBytes(
        context: Context,
        uri: Uri,
    ): Long? {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) return cursor.getLong(idx)
                }
            }
        // Fallback: the descriptor length. AssetFileDescriptor.UNKNOWN_LENGTH (-1) means still unknown.
        runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                val len = afd.length
                if (len >= 0) return len
            }
        }
        return null
    }

    /** age's conventional file extension. Both binary and ASCII-armored age files use it. */
    const val AGE_EXTENSION = ".age"

    /**
     * True if [name] is an age file by its extension (case-insensitive). Used to gate decryption to
     * `.age` files: the Storage Access Framework can only filter the system picker by MIME type, and
     * age files have no registered MIME type, so name-based validation after selection is the only
     * reliable way to restrict input to age files.
     */
    fun isAgeName(name: String?): Boolean = name?.endsWith(AGE_EXTENSION, ignoreCase = true) == true

    /** The first line of a binary age file, which every age v1 file starts with. */
    private const val BINARY_HEADER = "age-encryption.org/v1\n"

    /** How much of a file is read to look for an age header or a wrapped armored block. */
    private const val SCAN_LIMIT = 4 shl 20

    /** True if [head] (the first bytes of a file, as text) begins an age header. Pure, so it can be tested. */
    fun startsLikeAge(head: String): Boolean = head.startsWith(BINARY_HEADER) || head.startsWith(AgeCrypto.ARMOR_HEADER)

    /**
     * The armored age block inside [text] when the text is an HTML page (or any text) that carries
     * one, e.g. an age message saved from a browser with `<br>` line breaks. Null if there is none.
     * Pure, so it can be tested.
     */
    fun extractArmor(text: String): String? {
        val begin = text.indexOf(AgeCrypto.ARMOR_HEADER)
        if (begin < 0) return null
        val endMarker = "-----END AGE ENCRYPTED FILE-----"
        val end = text.indexOf(endMarker, begin)
        if (end < 0) return null
        val block =
            text
                .substring(begin, end + endMarker.length)
                .replace(Regex("(?i)<br\\s*/?>"), "\n")
                .replace(Regex("<[^>]*>"), "")
                .replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&amp;", "&")
        return block
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n") + "\n"
    }

    private fun readText(
        input: InputStream,
        limit: Int,
    ): String {
        val buf = ByteArray(limit)
        var got = 0
        while (got < limit) {
            val n = input.read(buf, got, limit - got)
            if (n < 0) break
            got += n
        }
        return String(buf, 0, got, Charsets.ISO_8859_1)
    }

    /** True if [uri] is an age file by name or by content, whatever its extension. Call off the main thread. */
    fun isAgeFile(
        context: Context,
        uri: Uri,
    ): Boolean = isAgeName(displayName(context, uri)) || hasAgeContent(context, uri)

    private fun hasAgeContent(
        context: Context,
        uri: Uri,
    ): Boolean = runCatching { openInput(context, uri).use { isAgeContent(it) } }.getOrDefault(false)

    /** True if the first [SCAN_LIMIT] bytes of [input] are age content: binary, armored, or wrapped in other text. */
    fun isAgeContent(input: InputStream): Boolean {
        val text = readText(input, SCAN_LIMIT)
        return startsLikeAge(text) || extractArmor(text) != null
    }

    /**
     * Opens [uri] for decryption. If the file is an armored age block wrapped in other text (such as
     * an HTML page), the stream yields just that block. Anything else is passed through unchanged.
     * Decrypt paths only: encryption must read its input as-is.
     */
    fun openAgeInput(
        context: Context,
        uri: Uri,
    ): InputStream = ageInputFor(openInput(context, uri))

    /**
     * Wraps [input] so that decryption sees age data: the input itself when it is age data, or only
     * the armored block when that block sits inside other text. Rewinds the input so nothing is lost.
     */
    fun ageInputFor(input: InputStream): InputStream {
        val buffered = BufferedInputStream(input)
        buffered.mark(SCAN_LIMIT)
        val text = readText(buffered, SCAN_LIMIT)
        buffered.reset()
        val armor = if (startsLikeAge(text)) null else extractArmor(text)
        if (armor == null) return buffered
        buffered.close()
        return ByteArrayInputStream(armor.toByteArray(Charsets.ISO_8859_1))
    }

    /**
     * Suggested output name for an encrypt/decrypt result:
     *  - encrypting `report.pdf`  -> `report.pdf.age`
     *  - decrypting `report.pdf.age` -> `report.pdf`
     *  - decrypting a name without `.age` -> `<name>.decrypted`
     */
    fun suggestEncryptedName(sourceName: String?): String = (sourceName?.takeIf { it.isNotBlank() } ?: "mage-output") + ".age"

    fun suggestDecryptedName(sourceName: String?): String {
        val name = sourceName?.takeIf { it.isNotBlank() } ?: "mage-output.age"
        return if (name.endsWith(".age", ignoreCase = true)) {
            name.dropLast(4)
        } else {
            "$name.decrypted"
        }
    }
}
