package io.github.patschgoo.castapp.support

import java.security.MessageDigest

/**
 * Checks on a downloaded update before Android gets it (SEC-006, as AniBox for Android's UpdateCheck): its SHA-256
 * must equal the one in the release's "<apk name>.sha256" file, and it must be signed with this CastApp's key.
 * Pure, so the JVM tests cover it.
 */
object UpdateVerify {
    private val HEX64 = Regex("[0-9a-f]{64}")
    private val SPACES = Regex("\\s+")

    /**
     * The checksum for [file] in a `sha256sum` answer: "<hex>  <name>" lines (a "*" before the name and folders are
     * ignored); a lone "<hex>" line counts when no line names the file. Null when there is none.
     */
    fun checksumIn(text: String, file: String): String? {
        var lone: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim().trimStart('\uFEFF')
            if (line.isEmpty()) continue
            val parts = line.split(SPACES, 2)
            val sum = parts[0].lowercase()
            if (!HEX64.matches(sum)) continue
            val name = parts.getOrNull(1)?.trim()?.removePrefix("*")?.substringAfterLast('/')
            if (name.isNullOrEmpty()) lone = lone ?: sum else if (name.equals(file, ignoreCase = true)) return sum
        }
        return lone
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    /** True only when a published checksum exists and equals the download's. */
    fun matches(published: String?, actual: String): Boolean =
        published != null && HEX64.matches(published.lowercase()) && published.equals(actual, ignoreCase = true)

    enum class Key { SAME, OTHER, UNKNOWN }

    /**
     * The update's signing certificates ([apk], SHA-256 each) against the installed CastApp's ([installed]).
     * SAME: one is shared. OTHER: none is shared (Android couldn't install it over this app anyway). UNKNOWN: Android
     * didn't tell; then Android's installer decides, as it checks the key itself.
     */
    fun key(installed: Set<String>, apk: Set<String>): Key = when {
        installed.isEmpty() || apk.isEmpty() -> Key.UNKNOWN
        installed.any { it in apk } -> Key.SAME
        else -> Key.OTHER
    }
}
