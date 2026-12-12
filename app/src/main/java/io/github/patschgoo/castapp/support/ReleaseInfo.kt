package io.github.patschgoo.castapp.support

import org.json.JSONObject

/** The parts of a GitHub release that the update check needs. */
data class ReleaseInfo(
    val tag: String,
    val name: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String?,
    val apkSize: Long,
    val prerelease: Boolean,
    /** 4.14.1 (SEC-006): the release's "<apk name>.sha256" file, or null when it has none (then nothing is installed). */
    val sha256Url: String? = null,
    /** The APK asset's name, the name the .sha256 file lists. */
    val apkName: String = APK_NAME,
) {
    /** The version without a leading "v". */
    val version: String get() = tag.removePrefix("v").removePrefix("V")

    companion object {
        /** The fixed name every release also carries (Downloader link, CastApp 4.8.0 and older), and the cache file name. */
        const val APK_NAME = "CastApp.apk"

        /** The phone APK with the version in its name, e.g. "CastApp-4.8.1.apk" (not the watch's "CastApp-wear-…"). */
        private val VERSIONED = Regex("""CastApp-v?\d[^/]*\.apk""", RegexOption.IGNORE_CASE)

        /**
         * Which asset is the phone app: "CastApp-<tag's version>.apk" first, then any "CastApp-<version>.apk",
         * then the fixed "CastApp.apk". Returns the index in [names], or -1.
         */
        fun pickApk(names: List<String>, version: String): Int {
            names.indexOfFirst { it.equals("CastApp-$version.apk", ignoreCase = true) }.let { if (it >= 0) return it }
            names.indexOfFirst { VERSIONED.matches(it) }.let { if (it >= 0) return it }
            return names.indexOfFirst { it.equals(APK_NAME, ignoreCase = true) }
        }

        private val COMPARE_LINE = Regex("""(?im)^\s*\**\s*full changelog\s*\**\s*:.*$""")
        private val HEADING = Regex("""(?m)^[ \t]{0,3}#{1,6}[ \t]+""")
        private val BULLET = Regex("""(?m)^([ \t]*)[-*+][ \t]+""")
        private val LINK = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""")

        /**
         * Release notes as plain text for a dialog: GitHub's "**Full Changelog**: …compare…" line goes,
         * markdown marks (`**`, `__`, `#`, `` ` ``, links) are taken off, bullets become "•", and runs of
         * empty lines shrink to one.
         */
        fun plainNotes(body: String): String {
            var t = body.replace("\r\n", "\n").replace('\r', '\n')
            t = COMPARE_LINE.replace(t, "")
            t = LINK.replace(t) { it.groupValues[1] }
            t = HEADING.replace(t, "")
            t = BULLET.replace(t) { it.groupValues[1] + "• " }
            t = t.replace("**", "").replace("__", "").replace("`", "")
            t = t.lines().joinToString("\n") { it.trimEnd() }
            t = Regex("""\n{3,}""").replace(t, "\n\n")
            return t.trim()
        }

        /** Parses the answer of `GET /repos/{owner}/{repo}/releases/latest`; null if it is not a release. */
        fun parse(json: String): ReleaseInfo? = try {
            val o = JSONObject(json)
            val tag = o.optString("tag_name").ifEmpty { return null }
            var apk: String? = null
            var size = 0L
            var sumUrl: String? = null
            var apkName = APK_NAME
            val assets = o.optJSONArray("assets")
            if (assets != null) {
                val list = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
                val i = pickApk(list.map { it.optString("name") }, tag.removePrefix("v").removePrefix("V"))
                if (i >= 0) {
                    apk = list[i].optString("browser_download_url").ifEmpty { null }
                    size = list[i].optLong("size", 0L)
                    apkName = list[i].optString("name").ifEmpty { APK_NAME }
                    sumUrl = list.firstOrNull { it.optString("name").equals("$apkName.sha256", ignoreCase = true) }
                        ?.optString("browser_download_url")?.ifEmpty { null }
                }
            }
            ReleaseInfo(
                tag = tag,
                name = o.optString("name").ifEmpty { tag },
                notes = plainNotes(o.optString("body")),
                pageUrl = o.optString("html_url").ifEmpty { Updates.RELEASES_PAGE },
                apkUrl = apk,
                apkSize = size,
                prerelease = o.optBoolean("prerelease", false),
                sha256Url = sumUrl,
                apkName = apkName,
            )
        } catch (_: Exception) {
            null
        }
    }
}
