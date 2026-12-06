/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.io

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Parcelable
import dev.mage.age.crypto.Recipients

/** Where the app should open, and with what payload, given the launching intent. */
data class LaunchTarget(
    val destination: Destination,
    val fileUris: List<Uri> = emptyList(),
    val sharedText: String? = null,
    // A public key from an app link, offered in the add-recipient dialog. Never saved without Save.
    val importRecipient: String? = null,
) {
    enum class Destination { HOME, ENCRYPT, DECRYPT }
}

/**
 * Maps an incoming [Intent] to a [LaunchTarget]:
 *  - share-sheet aliases `.ShareEncrypt` / `.ShareDecrypt` (ACTION_SEND / SEND_MULTIPLE)
 *  - text-selection toolbar aliases `.ProcessTextEncrypt` / `.ProcessTextDecrypt` (ACTION_PROCESS_TEXT)
 *  - opening a `.age` file (ACTION_VIEW) -> decrypt
 *  - launcher shortcuts carrying the `START_DEST` extra
 *  - plain launch -> home
 */
object IntentRouter {
    const val EXTRA_START_DEST = "dev.mage.age.START_DEST"
    private const val APP_LINK_HOST = "elcruncharino.github.io"
    private const val APP_LINK_PATH = "/mage/mage-link"

    /** The key page that the app handles, and the default page links are built on. */
    const val DEFAULT_LINK_BASE = "https://$APP_LINK_HOST$APP_LINK_PATH/"

    /** The link that carries [key] in its fragment. The key never reaches the server. */
    fun linkFor(
        key: String,
        base: String = DEFAULT_LINK_BASE,
    ): String = "${base.trimEnd('/')}/#$key"

    /** True for an https URL with a host and no query or fragment. Used to validate a custom link page. */
    fun isHttpsBase(text: String): Boolean =
        runCatching {
            val uri = java.net.URI(text.trim())
            uri.scheme == "https" && uri.host != null && uri.rawQuery == null && uri.rawFragment == null
        }.getOrDefault(false)

    /**
     * The key from a pasted https link (any host), read locally with no network call. The key is
     * still checked by [keyFromFragment]. Returns null for anything that isn't such a link.
     */
    fun keyFromLink(text: String): String? {
        val t = text.trim()
        if (!t.startsWith("https://", ignoreCase = true)) return null
        return keyFromFragment(runCatching { java.net.URI(t).rawFragment }.getOrNull())
    }

    /** True for links to the key page this app handles (see the intent filter in the manifest). */
    fun isAppLink(
        host: String?,
        path: String?,
    ): Boolean = host == APP_LINK_HOST && path?.let { it == APP_LINK_PATH || it.startsWith("$APP_LINK_PATH/") } == true

    fun route(intent: Intent?): LaunchTarget {
        if (intent == null) return LaunchTarget(LaunchTarget.Destination.HOME)

        val className = intent.component?.className
        val viaDecryptAlias = className?.endsWith("ShareDecrypt") == true
        val viaEncryptAlias = className?.endsWith("ShareEncrypt") == true

        return when (intent.action) {
            Intent.ACTION_PROCESS_TEXT -> {
                // Selection toolbar hands over plain CharSequence, not EXTRA_TEXT.
                val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                val dest =
                    if (className?.endsWith("ProcessTextDecrypt") == true) {
                        LaunchTarget.Destination.DECRYPT
                    } else {
                        LaunchTarget.Destination.ENCRYPT
                    }
                LaunchTarget(dest, sharedText = text)
            }

            Intent.ACTION_SEND -> {
                val uri = intent.parcelable<Uri>(Intent.EXTRA_STREAM)
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val dest =
                    if (viaDecryptAlias) {
                        LaunchTarget.Destination.DECRYPT
                    } else {
                        LaunchTarget.Destination.ENCRYPT
                    }
                LaunchTarget(dest, listOfNotNull(uri), text)
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = intent.parcelableList<Uri>(Intent.EXTRA_STREAM)
                val dest =
                    if (viaDecryptAlias) {
                        LaunchTarget.Destination.DECRYPT
                    } else {
                        LaunchTarget.Destination.ENCRYPT
                    }
                LaunchTarget(dest, uris)
            }

            Intent.ACTION_VIEW -> {
                val uri = intent.data
                if (isAppLink(uri?.host, uri?.path)) {
                    LaunchTarget(LaunchTarget.Destination.HOME, importRecipient = keyFromFragment(uri?.fragment))
                } else {
                    // Opening a file directly (e.g. a .age from a file manager) -> decrypt it.
                    LaunchTarget(LaunchTarget.Destination.DECRYPT, listOfNotNull(uri))
                }
            }

            else -> {
                val dest =
                    when (intent.getStringExtra(EXTRA_START_DEST)) {
                        "encrypt" -> {
                            LaunchTarget.Destination.ENCRYPT
                        }

                        "decrypt" -> {
                            LaunchTarget.Destination.DECRYPT
                        }

                        else -> {
                            if (viaEncryptAlias) {
                                LaunchTarget.Destination.ENCRYPT
                            } else if (viaDecryptAlias) {
                                LaunchTarget.Destination.DECRYPT
                            } else {
                                LaunchTarget.Destination.HOME
                            }
                        }
                    }
                LaunchTarget(dest)
            }
        }
    }

    /**
     * The public key carried in an app link's fragment (`https://elcruncharino.github.io/mage/mage-link/#age1...`),
     * or null unless it parses as a valid age or post-quantum recipient. SSH keys, private keys, and
     * malformed keys are all ignored.
     */
    fun keyFromFragment(fragment: String?): String? {
        val text = Recipients.fromScan(fragment.orEmpty())
        val publicKey = Recipients.kindOf(text) in setOf(Recipients.Kind.AGE, Recipients.Kind.PQ)
        return text.takeIf { publicKey && runCatching { Recipients.canonical(text) }.isSuccess }
    }

    private inline fun <reified T : Parcelable> Intent.parcelable(key: String): T? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(key, T::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(key)
        }

    private inline fun <reified T : Parcelable> Intent.parcelableList(key: String): List<T> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableArrayListExtra(key, T::class.java) ?: emptyList()
        } else {
            @Suppress("DEPRECATION")
            getParcelableArrayListExtra(key) ?: emptyList()
        }
}
