/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.crypto

import kage.Recipient
import kage.crypto.mlkem.MlKem768X25519Recipient
import kage.crypto.ssh.SshKey
import kage.crypto.x25519.X25519Recipient

// Post-quantum recipients (age1pq…) can't be mixed with any other recipient on a file; the Encrypt
// screen enforces that. Passphrase (scrypt) recipients are handled separately in [Passphrase].
object Recipients {
    enum class Kind { AGE, PQ, SSH, TAG }

    fun parse(text: String): Recipient {
        val t = text.trim()
        return when (kindOf(t)) {
            Kind.AGE -> X25519Recipient.decode(t)

            Kind.PQ -> MlKem768X25519Recipient.decode(t)

            Kind.SSH -> SshKey.parseRecipient(t)

            Kind.TAG -> throw IllegalArgumentException("Hardware-key recipients (age1tag…) aren't supported yet")

            null -> throw IllegalArgumentException(
                "Not an age, post-quantum age, or SSH (ssh-ed25519 / ssh-rsa) public key",
            )
        }
    }

    fun canonical(text: String): String {
        val t = text.trim()
        return when (kindOf(t)) {
            Kind.AGE -> {
                X25519Recipient.decode(t).encodeToString()
            }

            Kind.PQ -> {
                MlKem768X25519Recipient.decode(t).encodeToString()
            }

            Kind.TAG -> {
                throw IllegalArgumentException("Hardware-key recipients (age1tag…) aren't supported yet")
            }

            Kind.SSH -> {
                SshKey.parseRecipient(t)
                t
                    .split(WHITESPACE)
                    .filter { it.isNotEmpty() }
                    .take(2)
                    .joinToString(" ")
            }

            null -> {
                throw IllegalArgumentException("Not a recognized public key")
            }
        }
    }

    fun kindOf(text: String): Kind? {
        val t = text.trim()
        return when {
            t.startsWith("age1pq") -> Kind.PQ
            t.startsWith("age1tag") -> Kind.TAG
            t.startsWith("age1") -> Kind.AGE
            t.startsWith("ssh-ed25519 ") || t.startsWith("ssh-rsa ") -> Kind.SSH
            else -> null
        }
    }

    fun looksLikeRecipient(text: String): Boolean = kindOf(text) != null

    // QR codes carry age keys in uppercase; the rest of the app expects lowercase.
    fun fromScan(text: String): String {
        val t = text.trim()
        return if (t.startsWith("AGE1", ignoreCase = true)) t.lowercase() else t
    }

    /** Fingerprint in the same shape as `ssh-keygen -l`: SHA256 of the key text, base64, no padding. */
    fun fingerprint(key: String): String {
        val digest =
            java.security.MessageDigest
                .getInstance("SHA-256")
                .digest(key.toByteArray())
        return "SHA256:" +
            java.util.Base64
                .getEncoder()
                .withoutPadding()
                .encodeToString(digest)
    }

    /** True if [scanned] is a key whose fingerprint equals [key]'s. Anything that isn't a key is a mismatch. */
    fun matchesScan(
        scanned: String,
        key: String,
    ): Boolean = runCatching { fingerprint(canonical(fromScan(scanned))) == fingerprint(key) }.getOrDefault(false)

    private val WHITESPACE = Regex("\\s+")
}
