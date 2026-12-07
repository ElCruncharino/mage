/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.store

import android.content.Context
import androidx.core.content.edit

/** Light/dark preference. SYSTEM defers to the OS setting. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Small key/value app preferences. */
class SettingsStore(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("mage.settings", Context.MODE_PRIVATE)

    /** Whether the identity vault is locked behind biometric/device-credential auth. */
    var biometricLock: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_LOCK, true)
        set(value) = prefs.edit { putBoolean(KEY_BIOMETRIC_LOCK, value) }

    // How animated QR codes are sized: last choice on the QR sheet, default Far (reads further away).
    var qrFit: String
        get() = prefs.getString(KEY_QR_FIT, "FAR") ?: "FAR"
        set(value) = prefs.edit { putString(KEY_QR_FIT, value) }

    /** Default state of the "ASCII armor" toggle for new encrypts. */
    var defaultArmor: Boolean
        get() = prefs.getBoolean(KEY_DEFAULT_ARMOR, false)
        set(value) = prefs.edit { putBoolean(KEY_DEFAULT_ARMOR, value) }

    /** Show a Link button on each recipient. Off by default: a link carries the whole public key. */
    var shareKeyLinks: Boolean
        get() = prefs.getBoolean(KEY_SHARE_KEY_LINKS, false)
        set(value) = prefs.edit { putBoolean(KEY_SHARE_KEY_LINKS, value) }

    /** Whether this fingerprint has been checked against the other person's phone. */
    fun isVerified(fingerprint: String): Boolean = prefs.getStringSet(KEY_VERIFIED, emptySet()).orEmpty().contains(fingerprint)

    /** Marks a fingerprint as checked, or clears the mark. A changed key has a new fingerprint, so it starts unverified. */
    fun setVerified(
        fingerprint: String,
        verified: Boolean,
    ) {
        val set = prefs.getStringSet(KEY_VERIFIED, emptySet()).orEmpty().toMutableSet()
        if (verified) set.add(fingerprint) else set.remove(fingerprint)
        prefs.edit { putStringSet(KEY_VERIFIED, set) }
    }

    /** True once initial vault setup has run. */
    var initialized: Boolean
        get() = prefs.getBoolean(KEY_INITIALIZED, false)
        set(value) = prefs.edit { putBoolean(KEY_INITIALIZED, value) }

    /** Light/dark/system appearance choice. */
    var themeMode: ThemeMode
        get() =
            runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, null) ?: "") }
                .getOrDefault(ThemeMode.SYSTEM)
        set(value) = prefs.edit { putString(KEY_THEME_MODE, value.name) }

    /** Use the OS Material You wallpaper palette on Android 12+ (when no accent seed is set). */
    var dynamicColor: Boolean
        get() = prefs.getBoolean(KEY_DYNAMIC_COLOR, true)
        set(value) = prefs.edit { putBoolean(KEY_DYNAMIC_COLOR, value) }

    /** Draw the soft accent gradient behind every screen. Off leaves a flat surface colour. */
    var backgroundGradient: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND_GRADIENT, true)
        set(value) = prefs.edit { putBoolean(KEY_BACKGROUND_GRADIENT, value) }

    /** A user-picked accent seed colour (ARGB), or null to fall back to dynamic/brand colours. */
    var accentSeed: Int?
        get() = if (prefs.contains(KEY_ACCENT_SEED)) prefs.getInt(KEY_ACCENT_SEED, 0) else null
        set(value) {
            prefs.edit {
                if (value == null) remove(KEY_ACCENT_SEED) else putInt(KEY_ACCENT_SEED, value)
            }
        }

    companion object {
        private const val KEY_BIOMETRIC_LOCK = "biometric_lock"
        private const val KEY_DEFAULT_ARMOR = "default_armor"
        private const val KEY_QR_FIT = "qr_fit"
        private const val KEY_SHARE_KEY_LINKS = "share_key_links"
        private const val KEY_VERIFIED = "verified_fingerprints"
        private const val KEY_INITIALIZED = "initialized"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_ACCENT_SEED = "accent_seed"
        private const val KEY_BACKGROUND_GRADIENT = "background_gradient"
    }
}
