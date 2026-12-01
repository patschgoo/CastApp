package io.github.patschgoo.castapp.settings

import android.app.UiModeManager
import android.content.Context
import androidx.core.content.edit
import android.os.Build
import androidx.annotation.StringRes
import io.github.patschgoo.castapp.R
import io.github.patschgoo.castapp.Txt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Resolution(val width: Int, val height: Int, @StringRes val labelRes: Int, val short: String) {
    P480(848, 480, R.string.res_480, "480p"),
    P540(960, 540, R.string.res_540, "540p"),
    P720(1280, 720, R.string.res_720, "720p"),
    P1080(1920, 1080, R.string.res_1080, "1080p"),
    P1440(2560, 1440, R.string.res_1440, "1440p"),
    P2160(3840, 2160, R.string.res_2160, "4K");

    val label: String get() = Txt.s(labelRes)
}

enum class StreamMode(@StringRes val labelRes: Int, @StringRes val descriptionRes: Int) {
    LOW_LATENCY(R.string.mode_low_latency, R.string.mode_low_latency_desc),
    COMPATIBLE(R.string.mode_compatible, R.string.mode_compatible_desc);

    val label: String get() = Txt.s(labelRes)
    val description: String get() = Txt.s(descriptionRes)
}

enum class ThemeMode(@StringRes val labelRes: Int) {
    SYSTEM(R.string.theme_system),
    LIGHT(R.string.theme_light),
    DARK(R.string.theme_dark);

    val label: String get() = Txt.s(labelRes)
}

enum class PictureMode(@StringRes val labelRes: Int, @StringRes val descriptionRes: Int) {
    FIT(R.string.picture_fit, R.string.picture_fit_desc),
    FILL(R.string.picture_fill, R.string.picture_fill_desc),
    LANDSCAPE(R.string.picture_landscape, R.string.picture_landscape_desc);

    val label: String get() = Txt.s(labelRes)
    val description: String get() = Txt.s(descriptionRes)
}

enum class ConvertMode(@StringRes val labelRes: Int, @StringRes val descriptionRes: Int) {
    AUTO(R.string.convert_auto, R.string.convert_auto_desc),
    ALWAYS(R.string.convert_always, R.string.convert_always_desc),
    OFF(R.string.convert_off, R.string.convert_off_desc);

    val label: String get() = Txt.s(labelRes)
    val description: String get() = Txt.s(descriptionRes)
}

/** Video codec for screen mirroring. */
enum class CodecPreference {
    /** HEVC only where it is known to work, H.264 everywhere else. */
    AUTO,
    H264,
    /** HEVC wherever the phone can encode it (DLNA TVs always get H.264). */
    HEVC,
}

data class CastSettings(
    val resolution: Resolution = Resolution.P720,
    val fps: Int = 30,
    /** 0 = automatic. */
    val bitrateMbps: Int = 0,
    val audio: Boolean = Build.VERSION.SDK_INT >= 29,
    val streamMode: StreamMode = StreamMode.LOW_LATENCY,
    val port: Int = 8090,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val picture: PictureMode = PictureMode.FIT,
    /** Lower the quality automatically when the Wi-Fi can't keep up. */
    val adaptiveQuality: Boolean = true,
    /** Positive: sound plays later; negative: earlier. */
    val audioDelayMs: Int = 0,
    /** App ID of the optional low-latency TV player (empty = Google's standard player). */
    val receiverAppId: String = "",
    val convert: ConvertMode = ConvertMode.AUTO,
    val slideshowSeconds: Int = 6,
    /** Language code of the speech model used to create subtitles ("" = none chosen). */
    val subtitleLanguage: String = "",
    /** Create subtitles automatically for videos that have none. */
    val autoSubtitles: Boolean = false,
    /** Video codec for mirroring. */
    val videoCodec: CodecPreference = CodecPreference.AUTO,
    /** Mix the phone's microphone into the mirrored sound. */
    val microphone: Boolean = false,
    /** Microphone level in percent (100 = as recorded). */
    val micLevel: Int = 100,
    /** Show "Recent on this phone" (the newest videos) on the main screen. */
    val recentVideos: Boolean = true,
    /** The next video of the queue plays by itself when one ends (off: the TV stops after each). */
    val autoNext: Boolean = true,
    /** Even out loud and quiet videos and scenes (CastApp TV itself; other TVs get the phone's sound). */
    val evenLoudness: Boolean = false,
    /** A second subtitle language shown at the top ("" = none). */
    val secondSubtitleLanguage: String = "",
    /** Pictures of the video above the seek bar while dragging it (files on the phone and shares). */
    val seekPreviews: Boolean = true,
    /** Lower the quality of converted videos by itself when the phone gets hot. */
    val heatGuard: Boolean = true,
    /**
     * Mirroring: ON = at most 720p and 30 fps at about 60 % of the usual bitrate, for the least delay on a busy
     * Wi-Fi; AUTO = full settings, the bitrate goes down by itself while the TV stalls or falls behind.
     */
    val lowDelayMode: LowDelayMode = LowDelayMode.AUTO,
) {
    val lowDelay: Boolean get() = lowDelayMode == LowDelayMode.ON

    /** The settings a mirroring session uses: with [lowDelay], capped at 720p and 30 fps. */
    fun forMirroring(): CastSettings =
        if (!lowDelay) this
        else copy(resolution = if (resolution.height > 720) Resolution.P720 else resolution, fps = minOf(fps, 30))

    /**
     * Bitrate for [hevc] streams: automatic bitrates are about a third lower for
     * HEVC (the same picture quality); a bitrate the user picked is kept.
     */
    fun bitrateFor(hevc: Boolean): Int =
        if (hevc && bitrateMbps == 0) (effectiveBitrate * 0.65 / 100_000).toInt() * 100_000 else effectiveBitrate

    val effectiveBitrate: Int
        get() {
            if (bitrateMbps > 0) return bitrateMbps * 1_000_000
            val base = when (resolution) {
                Resolution.P480 -> 1_800_000
                Resolution.P540 -> 2_500_000
                Resolution.P720 -> 4_500_000
                Resolution.P1080 -> 8_000_000
                Resolution.P1440 -> 12_000_000
                Resolution.P2160 -> 20_000_000
            }
            val rate = if (fps > 30) base * 3 / 2 else base
            return if (lowDelay) rate * 3 / 5 else rate
        }
}

/** Lower delay while mirroring: never, always, or by itself when the TV stalls or falls behind. */
enum class LowDelayMode { OFF, ON, AUTO }

/** Simple settings stored in SharedPreferences and exposed as a StateFlow for the UI. */
class AppSettings(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<CastSettings> = _state.asStateFlow()
    val current: CastSettings get() = _state.value

    private fun load(): CastSettings {
        val d = CastSettings()
        return CastSettings(
            resolution = enumOr(prefs.getString("resolution", null), d.resolution),
            fps = prefs.getInt("fps", d.fps),
            bitrateMbps = prefs.getInt("bitrate_mbps", d.bitrateMbps),
            audio = prefs.getBoolean("audio", d.audio) && Build.VERSION.SDK_INT >= 29,
            streamMode = enumOr(prefs.getString("stream_mode", null), d.streamMode),
            port = prefs.getInt("port", d.port),
            theme = enumOr(prefs.getString("theme", null), d.theme),
            picture = enumOr(prefs.getString("picture", null), d.picture),
            adaptiveQuality = prefs.getBoolean("adaptive", d.adaptiveQuality),
            audioDelayMs = prefs.getInt("audio_delay", d.audioDelayMs),
            receiverAppId = prefs.getString("receiver_app_id", d.receiverAppId) ?: "",
            convert = enumOr(prefs.getString("convert", null), d.convert),
            slideshowSeconds = prefs.getInt("slideshow_seconds", d.slideshowSeconds),
            subtitleLanguage = prefs.getString("subtitle_language", d.subtitleLanguage) ?: "",
            autoSubtitles = prefs.getBoolean("auto_subtitles", d.autoSubtitles),
            videoCodec = enumOr(prefs.getString("video_codec", null), d.videoCodec),
            microphone = prefs.getBoolean("microphone", d.microphone),
            lowDelayMode = prefs.getString("low_delay_mode", null)?.let { v -> LowDelayMode.entries.firstOrNull { it.name == v } }
                ?: if (prefs.getBoolean("low_delay", false)) LowDelayMode.ON else d.lowDelayMode,
            micLevel = prefs.getInt("mic_level", d.micLevel).coerceIn(0, 200),
            recentVideos = prefs.getBoolean("recent_videos", d.recentVideos),
            autoNext = prefs.getBoolean("auto_next", d.autoNext),
            evenLoudness = prefs.getBoolean("even_loudness", d.evenLoudness),
            secondSubtitleLanguage = prefs.getString("second_subtitle_language", d.secondSubtitleLanguage) ?: "",
            seekPreviews = prefs.getBoolean("seek_previews", d.seekPreviews),
            heatGuard = prefs.getBoolean("heat_guard", d.heatGuard),
        )
    }

    fun update(transform: (CastSettings) -> CastSettings) {
        val s = transform(_state.value)
        prefs.edit {
            putString("resolution", s.resolution.name)
            putInt("fps", s.fps)
            putInt("bitrate_mbps", s.bitrateMbps)
            putBoolean("audio", s.audio)
            putString("stream_mode", s.streamMode.name)
            putInt("port", s.port)
            putString("theme", s.theme.name)
            putString("picture", s.picture.name)
            putBoolean("adaptive", s.adaptiveQuality)
            putInt("audio_delay", s.audioDelayMs)
            putString("receiver_app_id", s.receiverAppId.trim())
            putString("convert", s.convert.name)
            putInt("slideshow_seconds", s.slideshowSeconds)
            putString("subtitle_language", s.subtitleLanguage)
            putBoolean("auto_subtitles", s.autoSubtitles)
            putString("video_codec", s.videoCodec.name)
            putBoolean("microphone", s.microphone)
            putString("low_delay_mode", s.lowDelayMode.name)
            putInt("mic_level", s.micLevel)
            putBoolean("recent_videos", s.recentVideos)
            putBoolean("auto_next", s.autoNext)
            putBoolean("even_loudness", s.evenLoudness)
            putString("second_subtitle_language", s.secondSubtitleLanguage)
            putBoolean("seek_previews", s.seekPreviews)
            putBoolean("heat_guard", s.heatGuard)
        }
        _state.value = s
        applyTheme()
    }

    /** Resets the casting options; the chosen theme and what the main screen shows are kept. */
    fun reset() = update {
        CastSettings(
            theme = it.theme, receiverAppId = it.receiverAppId, subtitleLanguage = it.subtitleLanguage, autoSubtitles = it.autoSubtitles,
            recentVideos = it.recentVideos, secondSubtitleLanguage = it.secondSubtitleLanguage,
        )
    }

    /**
     * On Android 12+ the app's light/dark choice is handed to the system, so every
     * window (including dialogs and the splash screen) follows it.
     */
    fun applyTheme() {
        if (Build.VERSION.SDK_INT < 31) return
        val mode = when (current.theme) {
            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
        }
        try {
            val ui = appContext.getSystemService(UiModeManager::class.java)
            ui.setApplicationNightMode(mode)
        } catch (_: Exception) {
        }
    }

    /** Whether we already asked for the optional permissions once (we never nag). */
    var askedForPermissions: Boolean
        get() = prefs.getBoolean("asked_permissions", false)
        set(value) { prefs.edit { putBoolean("asked_permissions", value) } }

    /** Whether the first-run tour was finished or skipped (it is not shown again by itself). */
    var tourSeen: Boolean
        get() = prefs.getBoolean("tour_seen", false)
        set(value) { prefs.edit { putBoolean("tour_seen", value) } }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        name?.let { n -> enumValues<T>().firstOrNull { it.name == n } } ?: default
}
