package io.github.patschgoo.castapp.support

import android.content.Context
import android.content.SharedPreferences

/** Small switches of the support tools, kept apart from the casting settings. */
object SupportPrefs {
    const val AUTO_UPDATE_CHECK = "auto_update_check"
    const val LAST_UPDATE_CHECK = "last_update_check"
    const val SKIPPED_VERSION = "skipped_version"
    /** The newer version the last check found; kept so the banner stays after "Later" or "Skip". */
    const val FOUND_VERSION = "found_version"
    const val DND_WHILE_MIRRORING = "dnd_while_mirroring"
    const val DND_SAVED_FILTER = "dnd_saved_filter"
    const val DND_SET_FILTER = "dnd_set_filter"
    const val BATTERY_ASKED = "battery_asked"
    /** 4.13.0: download and install updates by themselves (needs AUTO_UPDATE_CHECK too). */
    const val AUTO_INSTALL = "auto_update_install"
    /** 4.13.0: the version handed to Android by the automatic update, and the one that then went in. */
    const val AUTO_PENDING = "auto_update_pending"
    const val AUTO_DONE = "auto_update_done"
    /** 4.13.0, Android 11 and older: when a downloaded update was last offered with Android's Install button. */
    const val ASKED_AT = "auto_update_asked_at"
    const val ASKED_FOR = "auto_update_asked_for"

    fun of(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences("support", Context.MODE_PRIVATE)
}

/** The FileProvider that shares the debug log and the downloaded update with other apps. */
object SupportFiles {
    fun authority(context: Context): String = context.packageName + ".support.files"
}
