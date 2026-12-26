package io.github.patschgoo.castapp.support

import io.github.patschgoo.castapp.Txt
import io.github.patschgoo.castapp.R
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import io.github.patschgoo.castapp.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** What the user sees of an update check. */
sealed interface UpdateUi {
    data object Checking : UpdateUi
    data class UpToDate(val version: String) : UpdateUi
    data class Available(val release: ReleaseInfo) : UpdateUi
    /** GitHub answered 404: no release has been published yet, or the repository is private. */
    data object NoRelease : UpdateUi
    data class Failed(val reason: String) : UpdateUi
    data class Downloading(val release: ReleaseInfo, val done: Long, val total: Long) : UpdateUi
    data class NeedsInstallPermission(val release: ReleaseInfo) : UpdateUi
}

/** Outcome of asking GitHub for the latest release (before it becomes UI). */
sealed interface CheckResult {
    data class UpToDate(val version: String) : CheckResult
    data class Newer(val release: ReleaseInfo) : CheckResult
    data object NoRelease : CheckResult
    data class Failed(val reason: String) : CheckResult
}

/**
 * Update check for an app that is installed from GitHub instead of a store.
 * Only api.github.com and github.com (plus the download servers it redirects to)
 * are contacted, and nothing about the user or the phone is sent.
 */
object Updates {
    const val OWNER = "patschgoo"
    const val REPO = "CastApp"
    const val LATEST_URL = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
    const val RELEASES_PAGE = "https://github.com/$OWNER/$REPO/releases"
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val READY_MARK = "ready.txt"
    /** The checked SHA-256 of the downloaded file (SEC-006), next to [READY_MARK]. */
    private const val READY_SUM = "ready.sha256"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _ui = MutableStateFlow<UpdateUi?>(null)
    /** The dialog state; null when nothing is to be shown. */
    val ui: StateFlow<UpdateUi?> = _ui.asStateFlow()

    private val _found = MutableStateFlow<String?>(null)
    @Volatile private var foundLoaded = false

    /**
     * The newer version a check found, or null. It stays after "Later" and "Skip this version",
     * so the home screen and Settings keep offering it until it is installed (user, 2026-12-01:
     * the prompt never came back once it was closed).
     */
    fun found(context: Context): StateFlow<String?> {
        if (!foundLoaded) {
            foundLoaded = true
            _found.value = stillNewer(SupportPrefs.of(context).getString(SupportPrefs.FOUND_VERSION, null), BuildConfig.VERSION_NAME)
        }
        return _found.asStateFlow()
    }

    /** Pure: [found] if it is still newer than [current], else null (it was installed meanwhile). */
    fun stillNewer(found: String?, current: String): String? =
        found?.takeIf { it.isNotBlank() && Versions.isNewer(it, current) }

    private fun keepFound(context: Context, r: CheckResult) {
        val version = when (r) {
            is CheckResult.Newer -> r.release.version
            is CheckResult.UpToDate -> null
            else -> return // a failed check says nothing new
        }
        foundLoaded = true
        _found.value = version
        SupportPrefs.of(context).edit().putString(SupportPrefs.FOUND_VERSION, version).apply()
    }

    fun dismiss(skipVersion: Boolean = false, context: Context? = null) {
        val current = _ui.value
        if (skipVersion && context != null && current is UpdateUi.Available) {
            SupportPrefs.of(context).edit().putString(SupportPrefs.SKIPPED_VERSION, current.release.tag).apply()
        }
        _ui.value = null
    }

    /** Pure: turns GitHub's answer into a result. */
    fun interpret(status: Int, body: String?, currentVersion: String): CheckResult = when {
        status == 404 -> CheckResult.NoRelease
        status == 403 || status == 429 -> CheckResult.Failed(Txt.s(R.string.err_http_limit, status))
        status !in 200..299 || body == null -> CheckResult.Failed(Txt.s(R.string.err_http_error, status))
        else -> {
            val release = ReleaseInfo.parse(body)
            when {
                release == null -> CheckResult.Failed(Txt.s(R.string.err_github_unclear))
                Versions.isNewer(release.version, currentVersion) -> CheckResult.Newer(release)
                else -> CheckResult.UpToDate(currentVersion)
            }
        }
    }

    /** Asks GitHub for the latest release. Blocking; call on a background thread. */
    fun fetchLatest(currentVersion: String = BuildConfig.VERSION_NAME): CheckResult = try {
        val conn = URL(LATEST_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "CastApp-update-check")
        try {
            val status = conn.responseCode
            val body = if (status in 200..299) conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } else null
            interpret(status, body, currentVersion)
        } finally {
            conn.disconnect()
        }
    } catch (e: Exception) {
        CheckResult.Failed(Txt.s(R.string.err_github_unreachable, e.message ?: e.javaClass.simpleName))
    }

    /** "Check for updates": always asks, and always tells the user the answer. */
    fun checkNow(context: Context) {
        val app = context.applicationContext
        _ui.value = UpdateUi.Checking
        scope.launch {
            SupportPrefs.of(app).edit().putLong(SupportPrefs.LAST_UPDATE_CHECK, System.currentTimeMillis()).apply()
            val r = fetchLatest()
            keepFound(app, r)
            _ui.value = when (r) {
                is CheckResult.Newer -> UpdateUi.Available(r.release)
                is CheckResult.UpToDate -> UpdateUi.UpToDate(r.version)
                CheckResult.NoRelease -> UpdateUi.NoRelease
                is CheckResult.Failed -> UpdateUi.Failed(r.reason)
            }
        }
    }

    /** 4.13.0: Settings → Install updates by themselves (on by default; needs the automatic check). */
    fun autoInstallOn(context: Context): Boolean {
        val prefs = SupportPrefs.of(context)
        return prefs.getBoolean(SupportPrefs.AUTO_UPDATE_CHECK, true) && prefs.getBoolean(SupportPrefs.AUTO_INSTALL, true)
    }

    fun setAutoInstall(context: Context, on: Boolean) {
        SupportPrefs.of(context).edit().putBoolean(SupportPrefs.AUTO_INSTALL, on).apply()
        UpdateJob.schedule(context.applicationContext, autoInstallOn(context))
    }

    /** The version that went in by itself and runs now, or null (shown once in Settings). */
    fun autoDone(context: Context): String? =
        SupportPrefs.of(context).getString(SupportPrefs.AUTO_DONE, null)?.takeIf { it == BuildConfig.VERSION_NAME }

    @Volatile private var viewNext = false

    /** Android didn't install the update ([SelfInstallReceiver]): said, and the next try opens Android's installer screen. */
    fun installFailed(context: Context, message: String) {
        viewNext = true
        SupportPrefs.of(context).edit().putString(SupportPrefs.AUTO_PENDING, "").apply()
        _ui.value = UpdateUi.Failed(Txt.s(R.string.err_update_install, message.ifBlank { "?" }))
    }

    /**
     * 4.13.0: one round of the automatic update ([UpdateJob], every few hours on Wi-Fi or cable): ask GitHub,
     * download a newer CastApp, and hand it to Android while CastApp isn't in use. Android 12+ installs it without a
     * question; older Android (Shield, Fire TV) shows its Install button the next time CastApp opens ([onAppOpened]).
     */
    fun autoRound(context: Context, done: () -> Unit): Job {
        val app = context.applicationContext
        return scope.launch {
            try {
                if (!autoInstallOn(app) || _ui.value is UpdateUi.Downloading) return@launch
                SupportPrefs.of(app).edit().putLong(SupportPrefs.LAST_UPDATE_CHECK, System.currentTimeMillis()).apply()
                val r = fetchLatest()
                keepFound(app, r)
                val release = (r as? CheckResult.Newer)?.release ?: return@launch
                val url = release.apkUrl ?: return@launch
                // onStopJob (Wi-Fi gone, battery low) cancels this round: the download stops at the next read
                val file = readyFile(app, release) ?: download(app, url, release, quiet = true, stop = { !isActive })
                ensureActive()
                val busy = InUse.busyReason(app)
                if (busy.isNotEmpty()) {
                    android.util.Log.i("CastApp-update", "Automatic update: ${release.version} is ready, waiting ($busy)")
                    return@launch
                }
                if (!mayInstall(app)) return@launch // Settings says so under the switch (4.16.0)
                if (!SelfInstall.silentPossible()) return@launch // Android 11 and older: asked when CastApp opens
                SupportPrefs.of(app).edit().putString(SupportPrefs.AUTO_PENDING, release.version).commit()
                ensureActive()
                SelfInstall.install(app, file)
            } catch (e: kotlinx.coroutines.CancellationException) {
                android.util.Log.i("CastApp-update", "Automatic update stopped by Android; it goes on next time")
                throw e
            } catch (e: Exception) {
                android.util.Log.w("CastApp-update", "Automatic update failed", e)
            } finally {
                done()
            }
        }
    }

    /**
     * 4.13.0: a CastApp screen opened. A waiting install question is shown; on Android 11 and older a downloaded update
     * is offered with Android's Install button, at most once a day per version.
     */
    fun onAppOpened(activity: android.app.Activity) {
        SelfInstall.showPending(activity)
        val app = activity.applicationContext
        if (!autoInstallOn(app) || SelfInstall.silentPossible()) return
        val prefs = SupportPrefs.of(app)
        val dir = File(app.cacheDir, "support/updates")
        val file = File(dir, ReleaseInfo.APK_NAME)
        val tag = runCatching { File(dir, READY_MARK).readText().trim() }.getOrNull() ?: return
        val version = tag.removePrefix("v").removePrefix("V")
        if (!file.isFile || !Versions.isNewer(version, BuildConfig.VERSION_NAME)) return
        if (prefs.getString(SupportPrefs.ASKED_FOR, null) == version && System.currentTimeMillis() - prefs.getLong(SupportPrefs.ASKED_AT, 0) < DAY_MS) return
        if (!mayInstall(app)) return
        prefs.edit().putString(SupportPrefs.ASKED_FOR, version).putLong(SupportPrefs.ASKED_AT, System.currentTimeMillis())
            .putString(SupportPrefs.AUTO_PENDING, version).apply()
        scope.launch {
            try {
                // SEC-006: only a file that passed the checks when it was downloaded, and still has the same SHA-256
                if (!checkedBefore(app, dir, file)) {
                    android.util.Log.w("CastApp-update", "The waiting update didn't pass the checks; not offered")
                    dir.listFiles()?.forEach { it.delete() }
                    return@launch
                }
                SelfInstall.install(app, file)
            } catch (e: Exception) {
                android.util.Log.w("CastApp-update", "Couldn't offer the update", e)
            }
        }
    }

    /** On app start: at most once a day, only if enabled, and only speaks up when there is a new version. */
    fun checkOnStart(context: Context) {
        val app = context.applicationContext
        val prefs = SupportPrefs.of(app)
        if (!prefs.getBoolean(SupportPrefs.AUTO_UPDATE_CHECK, true)) return
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(SupportPrefs.LAST_UPDATE_CHECK, 0L) < DAY_MS) return
        prefs.edit().putLong(SupportPrefs.LAST_UPDATE_CHECK, now).apply()
        scope.launch {
            val any = fetchLatest()
            keepFound(app, any)
            val r = any as? CheckResult.Newer ?: return@launch
            if (prefs.getString(SupportPrefs.SKIPPED_VERSION, null) == r.release.tag) return@launch
            // 4.13.0: with Install updates by themselves on Android 12+, the update goes in by itself; the banner says it's coming
            if (autoInstallOn(app) && SelfInstall.silentPossible()) return@launch
            if (_ui.value == null) _ui.value = UpdateUi.Available(r.release)
        }
    }

    /** Downloads CastApp.apk of [release] to the cache and starts the installer. */
    fun downloadAndInstall(context: Context, release: ReleaseInfo) {
        val app = context.applicationContext
        val url = release.apkUrl ?: return
        if (!mayInstall(app)) {
            _ui.value = UpdateUi.NeedsInstallPermission(release)
            return
        }
        _ui.value = UpdateUi.Downloading(release, 0, release.apkSize)
        scope.launch {
            try {
                val file = readyFile(app, release) ?: download(app, url, release)
                // Android 10+ drops an activity start from an app in the background (the TV panel was closed
                // and the user went elsewhere). Keep the offer up: back in CastApp, Update installs the file
                // already downloaded, without fetching it again (4.9.10).
                _ui.value = UpdateUi.Available(release)
                handOver(app, file)
            } catch (e: Exception) {
                _ui.value = UpdateUi.Failed(Txt.s(R.string.err_update_failed, e.message ?: e.javaClass.simpleName))
            }
        }
    }

    /**
     * 4.13.0: straight to Android's PackageInstaller (Android 12+ asks nothing once CastApp installed itself); after a
     * failure, Android's installer screen as before.
     */
    private fun handOver(context: Context, file: File) {
        if (!viewNext) {
            try {
                SelfInstall.install(context, file)
                return
            } catch (e: Exception) {
                android.util.Log.w("CastApp-update", "PackageInstaller didn't take the update; opening the installer screen", e)
            }
        }
        viewNext = false
        context.startActivity(installIntent(context, file))
    }

    /** Android lets CastApp install apps ("Install unknown apps"); without it no update goes in by itself. */
    fun mayInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /** Opens the system page where the user allows CastApp to install apps (Android 8+). */
    fun openInstallPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 26) return false
        // Some TV boxes have no per-app page for this; their security settings hold "Unknown sources".
        val pages = listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()),
            Intent(Settings.ACTION_SECURITY_SETTINGS),
        )
        for (intent in pages) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: Exception) {}
        }
        return false
    }

    private fun download(
        context: Context, url: String, release: ReleaseInfo, quiet: Boolean = false, stop: () -> Boolean = { false },
    ): File {
        val dir = File(context.cacheDir, "support/updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, ReleaseInfo.APK_NAME)
        // SEC-006: the release's checksum first; a release without one is never installed
        val published = release.sha256Url?.let { fetchText(it) }?.let { UpdateVerify.checksumIn(it, release.apkName) }
            ?: error(Txt.s(R.string.err_update_unchecked))
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "CastApp-update-check")
        try {
            if (conn.responseCode !in 200..299) error(Txt.s(R.string.err_update_server, conn.responseCode))
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
            var done = 0L
            var lastReport = 0L
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    var reads = 0
                    while (true) {
                        if (++reads % 16 == 0 && stop()) throw kotlinx.coroutines.CancellationException("update round stopped")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (!quiet && done - lastReport > 256 * 1024) {
                            lastReport = done
                            _ui.value = UpdateUi.Downloading(release, done, total)
                        }
                    }
                }
            }
            if (done == 0L) error(Txt.s(R.string.err_update_empty))
            // A connection closed early ends like a finished one: never hand a cut-off APK to the installer.
            if (total > 0 && done != total) error(Txt.s(R.string.err_update_failed, "$done of $total bytes"))
        } catch (e: Throwable) {
            file.delete()
            throw e
        } finally {
            conn.disconnect()
        }
        val actual = UpdateVerify.hex(digest.digest())
        if (!UpdateVerify.matches(published, actual)) {
            file.delete()
            android.util.Log.w("CastApp-update", "SHA-256 $actual, the release says $published: refused")
            error(Txt.s(R.string.err_update_checksum))
        }
        if (signerOf(context, file) == UpdateVerify.Key.OTHER) {
            file.delete()
            error(Txt.s(R.string.err_update_key))
        }
        File(dir, READY_SUM).writeText(actual)
        File(dir, READY_MARK).writeText(release.tag)
        return file
    }

    /** A small text file (the release's .sha256), or null. */
    private fun fetchText(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "CastApp-update-check")
        try {
            if (c.responseCode !in 200..299) null
            else c.inputStream.use { input -> String(input.readNBytesCompat(64 * 1024), Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        android.util.Log.w("CastApp-update", "Couldn't read the checksum file", e)
        null
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun sha256Of(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return UpdateVerify.hex(digest.digest())
    }

    /** A file checked at download time: its SHA-256 is still the checked one and its key isn't another one. */
    private fun checkedBefore(context: Context, dir: File, file: File): Boolean {
        val kept = runCatching { File(dir, READY_SUM).readText().trim() }.getOrNull() ?: return false
        if (!file.isFile || !UpdateVerify.matches(kept, sha256Of(file))) return false
        return signerOf(context, file) != UpdateVerify.Key.OTHER
    }

    @Suppress("DEPRECATION")
    private fun certs(info: android.content.pm.PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val signatures = (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.let { s ->
            if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        } else null) ?: info.signatures
        return signatures.orEmpty().filterNotNull().mapTo(HashSet()) { UpdateVerify.sha256(it.toByteArray()) }
    }

    /** The key of the downloaded [apk] against the installed CastApp's (as AniBox for Android's AppUpdate.key). */
    @Suppress("DEPRECATION")
    private fun signerOf(context: Context, apk: File): UpdateVerify.Key = try {
        val pm = context.packageManager
        val flag = if (Build.VERSION.SDK_INT >= 28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        else android.content.pm.PackageManager.GET_SIGNATURES
        val mine = certs(pm.getPackageInfo(context.packageName, flag))
        var theirs = if (Build.VERSION.SDK_INT >= 28) certs(pm.getPackageArchiveInfo(apk.path, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)) else emptySet()
        if (theirs.isEmpty()) theirs = certs(pm.getPackageArchiveInfo(apk.path, android.content.pm.PackageManager.GET_SIGNATURES))
        UpdateVerify.key(mine, theirs).also {
            android.util.Log.i("CastApp-update", "Update signed with ${theirs.joinToString { c -> c.take(8) }.ifEmpty { "?" }}, this app with ${mine.joinToString { c -> c.take(8) }.ifEmpty { "?" }}: $it")
        }
    } catch (e: Exception) {
        android.util.Log.w("CastApp-update", "Couldn't compare the update's key", e)
        UpdateVerify.Key.UNKNOWN
    }

    /** The APK of [release] downloaded earlier and complete, or null. */
    private fun readyFile(context: Context, release: ReleaseInfo): File? {
        val dir = File(context.cacheDir, "support/updates")
        val file = File(dir, ReleaseInfo.APK_NAME)
        val tag = try { File(dir, READY_MARK).readText() } catch (_: Exception) { return null }
        if (tag != release.tag || !file.isFile || file.length() <= 0) return null
        if (release.apkSize > 0 && file.length() != release.apkSize) return null
        // SEC-006: kept only when it passed the checks then and its SHA-256 is still the same
        if (!checkedBefore(context, dir, file)) return null
        return file
    }

    fun fileUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, SupportFiles.authority(context), file)

    private fun installIntent(context: Context, file: File): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(fileUri(context, file), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
}
