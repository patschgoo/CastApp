package io.github.patschgoo.castapp.support

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Bundle
import io.github.patschgoo.castapp.BuildConfig
import io.github.patschgoo.castapp.MainActivity
import io.github.patschgoo.castapp.R
import java.io.File
import java.util.concurrent.TimeUnit

/** Log lines of the updater (logcat, so they are in the debug report). */
private object UpdateLog {
    fun i(tag: String, msg: String) { android.util.Log.i("CastApp-$tag", msg) }
    fun w(tag: String, msg: String, e: Throwable? = null) { android.util.Log.w("CastApp-$tag", msg, e) }
}

/**
 * 4.13.0 (user, 9 Dec: "silent updates and automatic silent updates"): the update goes to Android's PackageInstaller
 * from inside the app, asking for "no user action" (Android 12+). Android then installs it without a question as long
 * as CastApp may update itself (UPDATE_PACKAGES_WITHOUT_USER_ACTION) and installed itself the last time; the first
 * update after the switch (CastApp came from Downloader or the browser) and every update on Android 11 and older (the
 * Shield, Fire TV) still show Android's Install button once ([SelfInstallReceiver] shows it, or a notification when
 * CastApp isn't on screen). The same way as AniBox for Android 0.83.0 and the user's Image Sorter. Android checks
 * the signing key itself: an APK with another key is never installed over this one.
 */
object SelfInstall {
    const val ACTION_STATUS = "io.github.patschgoo.castapp.UPDATE_STATUS"
    const val CHANNEL = "app_updates"
    private const val NOTE_CONFIRM = 7401
    private const val NOTE_DONE = 7402

    /** Android's confirm screen that came while CastApp wasn't on screen: shown when it opens next. */
    @Volatile var pendingConfirm: Intent? = null

    /** Android 12+: updates of itself can go in without a question. */
    fun silentPossible(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 31

    /** Hands [apk] to Android's installer. Returns at once; [SelfInstallReceiver] hears how it went. Throws when it can't start. */
    fun install(context: Context, apk: File) {
        val app = context.applicationContext
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(app.packageName)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        if (Build.VERSION.SDK_INT >= 26) params.setInstallReason(android.content.pm.PackageManager.INSTALL_REASON_USER)
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("update.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out, 256 * 1024) }
                    session.fsync(out)
                }
                // Mutable: Android adds the result (and on the first update the confirm screen) to it
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val status = PendingIntent.getBroadcast(
                    app, id, Intent(app, SelfInstallReceiver::class.java).setAction(ACTION_STATUS), flags,
                )
                session.commit(status.intentSender)
            }
            UpdateLog.i("update", "Handed ${apk.length() / 1024} KB to Android's installer (session $id, ${if (silentPossible()) "no question asked for" else "Android asks once"})")
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    /** MainActivity came on screen: a confirm screen that waited is shown now (once). */
    fun showPending(activity: Activity) {
        val confirm = pendingConfirm ?: return
        pendingConfirm = null
        runCatching { notes(activity)?.cancel(NOTE_CONFIRM) }
        try {
            activity.startActivity(confirm)
        } catch (e: Exception) {
            UpdateLog.w("update", "Couldn't show Android's install screen", e)
        }
    }

    private fun notes(context: Context): NotificationManager? {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return null
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.update_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
        return nm
    }

    @Suppress("DEPRECATION")
    private fun note(context: Context, id: Int, title: String, text: String, open: PendingIntent) {
        val nm = notes(context) ?: return
        val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(context, CHANNEL) else android.app.Notification.Builder(context)
        val n = b.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(title).setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build()
        try {
            nm.notify(id, n)
        } catch (e: SecurityException) { // notifications are off for CastApp
            UpdateLog.i("update", "No notification allowed: $title")
        }
    }

    fun noteConfirm(context: Context, confirm: Intent) {
        val pi = PendingIntent.getActivity(context, NOTE_CONFIRM, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        note(context, NOTE_CONFIRM, context.getString(R.string.update_note_confirm_title), context.getString(R.string.update_note_confirm_text), pi)
    }

    fun noteDone(context: Context, version: String) {
        // the phone's main screen, or CastApp TV's home on a TV
        val open = (context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: context.packageManager.getLeanbackLaunchIntentForPackage(context.packageName)
            ?: Intent(context, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(context, NOTE_DONE, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        note(context, NOTE_DONE, context.getString(R.string.update_note_done_title, version), context.getString(R.string.update_note_done_text), pi)
    }
}

/** Android's answer to [SelfInstall.install]. */
class SelfInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SelfInstall.ACTION_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                UpdateLog.i("update", "Android wants one tap to install this update (first update this way, or Android ${Build.VERSION.RELEASE})")
                if (InUse.onScreen) {
                    try {
                        context.startActivity(confirm)
                        return
                    } catch (e: Exception) {
                        UpdateLog.w("update", "Couldn't show Android's install screen", e)
                    }
                }
                // In the background Android doesn't let an app open a screen: kept for the next start, and a notification
                SelfInstall.pendingConfirm = confirm
                SelfInstall.noteConfirm(context, confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> UpdateLog.i("update", "Installed")
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                UpdateLog.w("update", "Android didn't install the update: status $status $msg")
                Updates.installFailed(context, msg)
            }
        }
    }
}

/** The new version runs (Android restarted CastApp after the update): says so once when it went in by itself. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val prefs = SupportPrefs.of(context)
        val auto = prefs.getString(SupportPrefs.AUTO_PENDING, "").orEmpty()
        UpdateLog.i("update", "Updated to ${BuildConfig.VERSION_NAME}${if (auto == BuildConfig.VERSION_NAME) " by itself" else ""}")
        if (auto.isNotEmpty() && auto == BuildConfig.VERSION_NAME) {
            prefs.edit().putString(SupportPrefs.AUTO_DONE, auto).apply()
            SelfInstall.noteDone(context, auto)
        }
        prefs.edit().putString(SupportPrefs.AUTO_PENDING, "").apply()
        UpdateJob.schedule(context, Updates.autoInstallOn(context))
    }
}

/** Is CastApp in use right now (a screen of it is showing, or it casts, records or plays in the foreground)? */
object InUse {
    @Volatile private var started = 0
    val onScreen: Boolean get() = started > 0

    fun register(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { started++ }
            override fun onActivityStopped(activity: Activity) { started = (started - 1).coerceAtLeast(0) }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    /** CastApp TV's receiver runs all day on a TV: it comes back after the update (TvBootReceiver). While it plays,
     *  TvPlayerActivity is on screen. */
    val ALWAYS_ON = setOf("io.github.patschgoo.castapp.tv.TvReceiverService")

    /** What keeps an automatic update waiting, or "" (pure, for the tests). */
    fun busyReason(onScreen: Boolean, foregroundServices: List<String>): String = when {
        onScreen -> "CastApp is on screen"
        foregroundServices.any { it !in ALWAYS_ON } -> "CastApp is busy (${foregroundServices.filter { it !in ALWAYS_ON }.joinToString { it.substringAfterLast('.') }})"
        else -> ""
    }

    @Suppress("DEPRECATION")
    fun busyReason(context: Context): String {
        val am = context.getSystemService(ActivityManager::class.java)
        // Since Android 8 this only lists the app's own services, which is all that is asked here
        val services = runCatching { am?.getRunningServices(50).orEmpty() }.getOrDefault(emptyList())
            .filter { it.service.packageName == context.packageName && it.foreground }.map { it.service.className }
        return busyReason(onScreen, services)
    }
}

/**
 * Looks for an update every few hours on an unmetered network (Wi-Fi or cable), downloads it and installs it while
 * CastApp isn't in use ([Updates.autoRound]). Switch: Settings → Help & support → Install updates by themselves.
 */
class UpdateJob : JobService() {
    @Volatile private var round: kotlinx.coroutines.Job? = null
    @Volatile private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        stopped = false
        round = Updates.autoRound(this) { if (!stopped) jobFinished(params, false) }
        return true
    }

    /**
     * CODE-006: Android ends the job (Wi-Fi gone, battery low, time's up). The running round is
     * cancelled, so no download goes on over mobile data; returning true asks Android to run it again later.
     */
    override fun onStopJob(params: JobParameters): Boolean {
        stopped = true
        round?.cancel()
        round = null
        return true
    }

    companion object {
        const val ID = 7400
        val EVERY_MS = TimeUnit.HOURS.toMillis(6)

        fun schedule(context: Context, on: Boolean) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (!on) {
                js.cancel(ID)
                return
            }
            if (js.getPendingJob(ID) != null) return
            val job = JobInfo.Builder(ID, ComponentName(context, UpdateJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setPeriodic(EVERY_MS)
                .setPersisted(true)
                .apply { if (Build.VERSION.SDK_INT >= 26) setRequiresBatteryNotLow(true) }
                .build()
            runCatching { js.schedule(job) }.onFailure { UpdateLog.w("update", "Couldn't plan the update checks", it) }
        }
    }
}
