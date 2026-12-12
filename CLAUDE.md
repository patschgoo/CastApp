# CastApp: notes for working on this repository

Android app (Kotlin, Jetpack Compose Material 3) that casts to Google Cast, DLNA, AirPlay, Roku and its own
receiver ("CastApp TV", the same APK on Fire TV / Android TV). Users read [README.md](README.md); the device
test checklist is [TESTING.md](TESTING.md); the intent API is [AUTOMATION.md](AUTOMATION.md).

## Build and test

- Needs the Android SDK in `/opt/android-sdk` with `platforms;android-37.1`, `build-tools;36.0.0` and
  `37.0.0`, `ndk;29.0.14206865` and `cmake;3.22.1` (the cloud environment "CastApp" installs them), and a
  `local.properties` with `sdk.dir=/opt/android-sdk` (untracked).
- Unit tests (JVM, no emulator):
  `./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.compiler.execution.strategy=in-process :app:testDebugUnitTest`
  plus `:wear-protocol:testDebugUnitTest`. A few tests are opt-in and skipped by default.
- Screenshots (JVM, Robolectric native graphics + Roborazzi, opt-in): add `-Pscreenshots` to the unit-test
  command with `-Xmx3g` (it then runs only `app/src/test/.../screenshots/`, ~6 min). PNGs of the main
  screens (light/dark, en/de, font 1.0/2.0, phone/tablet, TV home) go to `app/build/outputs/roborazzi/`,
  each with a `.txt` of cut-off text, mid-word breaks and tap targets < 48 dp. `-Pscreenshots=store`
  also rewrites `docs/*.png` and the fastlane `phoneScreenshots` (1080 x 2400, en-US and de-DE). Read the
  pictures after UI changes; without the property these tests are excluded (CI doesn't render).
- Lint: `:app:lintDebug` must have no errors (it fails on missing German translations).
- Release APK: `:app:assembleRelease` with `-Dorg.gradle.jvmargs=-Xmx3g`. It builds whisper.cpp with the
  NDK for arm64-v8a and armeabi-v7a, so the first build takes a while. Watch app: `:wear:assembleRelease`.
- Add `--offline` once the Gradle cache is filled. Never run `./gradlew --stop` while other builds run.
- CI: `.github/workflows/build.yml` runs the tests, builds `CastApp.apk` and `CastApp-wear.apk`, and on a
  `v*` tag (which must equal `v<versionName>`) publishes a GitHub release that the in-app update check reads.
  Releases (user, 2026-11-23): the user allowed Claude to publish them (`.claude/settings.json` allows
  `mcp__github__actions_run_trigger`). When a version is finished: bump versionName/versionCode, write the
  fastlane changelogs (en-US, de-DE), run tests and lint, wait for green CI on `main`, then run the workflow
  `build.yml` on `main` with the input `release: true` (it creates the tag `v<versionName>` and the release).
  Then check that `CastApp-<v>.apk`, `CastApp-wear-<v>.apk`, `CastApp.apk` and `CastApp-wear.apk` are attached, mark the version released in the feature
  map, and tell the user. Cloud sessions can't push tags (the proxy answers 403); the user may still tag a
  release by hand on GitHub.
  Signing: since 2026-11-23 CI signs with the user's own key from the repository secrets (certificate SHA-256
  `50c0d1fe…`); 4.0.0 and 4.1.0 were signed with the committed test key (`b292cebc…`). 4.2.0 (2026-11-23) is
  the first release with the user's key (checked with apksigner); its notes say to uninstall CastApp once on every
  device (phone, Shield, watch app). Later releases update normally.

## Conventions

- Every user-visible text is a string resource in **English** (`res/values/strings_*.xml`) **and German**
  (`res/values-de/`, informal "du"). New features get their own `strings_<feature>.xml` pair. Code
  without a Context uses `Txt.s(...)` / `Txt.sOr(...)` (the latter keeps English for plain JVM tests).
  Texts sent to TVs, servers or other phones stay English.
- Check for duplicate string names after merges:
  `grep -ho 'name="[^"]*"' app/src/main/res/values/strings*.xml | sort | uniq -d`.
- minSdk 25 (Fire OS 6), targetSdk 36. Guard newer APIs.
- Casting to devices **without** CastApp must keep working unchanged; CastApp-to-CastApp features
  (low-latency player, swap, join, sync, hand-over) are extras with short timeouts and silent fallback.
- Secrets (passwords, server tokens) go through `network/Secrets` (Android Keystore); the watch history file
  and the IPTV playlist list (addresses can hold an Xtream log-in) are encrypted the same way (`SealedText`).
  `res/xml/backup_rules.xml` and `data_extraction_rules.xml` keep IPTV data and recordings out of Android's
  backups: add new files that hold log-ins there. Peer and receiver endpoints only answer the local network.
- Protocols are tested against fakes over real sockets (see `app/src/test/`): Cast, DLNA, AirPlay (pyatv's
  pairing as reference), Roku, Samsung/LG/Android TV remotes, Plex/Jellyfin, IPTV/HLS recording, peers.

- **Commits (user's rule, 2026-11-23): Claude never appears as a contributor.** Commit as the user,
  `git config user.name "patschgo"` and `git config user.email "88206373+patschgoo@users.noreply.github.com"`
  (set it in every new clone), and add no `Co-Authored-By` or `Claude-Session` lines to commits or PRs. The
  history was rewritten that day (all commits under the user's name), so commit IDs from before 2026-11-23
  14:40 UTC are gone; never push from an older clone or merge old history back in.

## Layout

`app/src/main/java/io/github/patschgoo/castapp/`: `cast/` Cast v2, `dlna/` UPnP, `airplay/`, `tv/` the
CastApp TV receiver, `discovery/`, `render/` one "play this URL" per device kind, `stream/` muxers and
servers, `capture/` encoders and converter, `service/` foreground service and sessions, `multi/` several
screens, join, sync and hand-over, `mediaservers/` Plex and Jellyfin, `iptv/`, `network/` SMB/WebDAV,
`subtitles/` Vosk and Whisper (`app/src/main/cpp/`), `opensubtitles/`, `remote/`, `youtube/`, `support/`,
`automation/`, `wear/` (phone side of the watch app), `ui/` (the main screen is `TileHome.kt`: "Cast to", big buttons,
source tiles, cast bar; `DevicesScreen.kt` wires it and holds the casting card). Modules `wear/` and `wear-protocol/` are the
Wear OS remote.

## Feature map

`docs/feature-map.html` is the CastApp Feature Map, published at https://claude.ai/artifact/1e4vRWqiCUkQNYAKQp5onb
(features with stable IDs and status, connections, walk-throughs, rules, what needs a device test). Whenever a
feature is added, changed, released or dropped, update that file (status, IDs, links, the "Last updated" line
with the commit) and republish it to the same link. AniBox has its own map (linked from its CastApp section).

## State (version 4.15.0)

4.15.0 (2026-12-12): fixes from AniBox's V6 audit (thread "Run the V6 multi-agent audit"; the owner's picks 9 A, 14 A, 17 A). `support/UpdateVerify.kt`: before installing, the APK's SHA-256 is checked against the release's `<apk name>.sha256` and its signing key against the installed CastApp's; a failing file is deleted, a release without .sha256 isn't installed, a cached file is hashed again (SEC-006); `build.yml` attaches the .sha256 files for all four APK names; `UpdateJob.onStopJob` cancels the round (CODE-006); the update window says what is checked (`strings_updatecheck.xml`); READMEs say updates install by themselves (PROD-011). `ui/AllowButtons.kt`: ReceiverPrompt and MultiPrompt stack Allow / Allow always / Block at full width. `IcuRegexTest` refuses regexes Android's ICU rejects (bare `}`, `(?U)`, `\p{javaX}`); AniBox for Android's castkit drift check pins a CastApp commit (`CASTAPP_SOURCE.txt`), so a fix in shared castkit files goes into both repos. Releases made by an older build.yml (no .sha256) don't install by themselves on 4.15.0+. Not compiled or tried on a device in the audit sessions.

4.14.0 (2026-12-09): no words split in the middle (thread "Check apps for words breaking mid-word"; user picked C1-C4 + the German hyphenation from a before/after page). `ui/FitText.kt`: `WholeWordsAutoSize` (a `TextAutoSize` that lays the text out in its real style and takes the largest size without overflow and without a line ending between two letters), `WholeWordsFitText`. Used in the add-play-list tabs (Link/Datei/Anmeldung), Recordings/Reminders tabs and Windows/WebDAV tabs (all with `icon = {}`: no tick), and for CastApp TV's name (min 24 sp; the old letter count is gone). German locale: `HyphenatedTypography` (Hyphens.Auto) in `CastAppTheme`. Screenshots: variant `phone_max_dark_de_font2` (316 dp = largest display size), `FitScreenshots` (tab rows), `tv_home_longname`. Not tried on a device.

4.13.1 (2026-12-09): the user's screenshot of the German update window: "Herunterladen und installieren" filled a row and "Später" broke over two lines beside "Diese Version überspringen", and the notes ended in raw "**Full Changelog**: …compare…". `UpdateDialog`'s Available case now puts Install (Button), Skip this version (OutlinedButton) and Later (TextButton) in a full-width Column in `confirmButton` (no `dismissButton`); `ReleaseInfo.plainNotes` (used by `parse`) drops the Full Changelog line and markdown marks, bullets become "•" (also on CastApp TV's panel). AniBox for Android has no update dialog (one button), unchanged.

4.13.0 (2026-12-09): updates by themselves (thread "Add silent automatic updates to all apps"; user: silent updates and automatic silent updates in every app). `support/SelfInstall.kt`: PackageInstaller session with `USER_ACTION_NOT_REQUIRED` (Android 12+, permission UPDATE_PACKAGES_WITHOUT_USER_ACTION), `SelfInstallReceiver` (Android's confirm screen when on screen, else kept + notification), `UpdatedReceiver` (MY_PACKAGE_REPLACED note), `InUse` (started activities + own foreground services except TvReceiverService), `UpdateJob` (JobScheduler 7400, 6 h, unmetered). `Updates.autoRound` (quiet download, install while not in use), `onAppOpened` (MainActivity.onStart, TvHomeActivity.onResume: Android 11 and older get Android's Install once a day per version), `handOver` (Install button; ACTION_VIEW after a failure). Prefs `auto_update_install` (on), `auto_update_pending/done`. Settings → Help & support switch, CastApp TV update panel button. AniBox for Android 0.83.0 has the same code. Not tried on a device.

4.12.1 (2026-12-09): the user's credit (thread "Add Made by patschgo to all apps"; user picked the spots from a preview, light purple, German "Erstellt von patschgo"): `R.string.made_by` (`strings_madeby.xml`) under the version in Settings → About and under the address/version on CastApp TV's home, `colorScheme.primary`. Same line in AniBox PC 1.109.0 and AniBox for Android 0.82.0.

4.12.0 (2026-12-08): skip times from another app's play list (thread "Add skip buttons for dubs and TV casting"; the user's Digimon .ts files had no Skip buttons anywhere: CastApp only knew openings from MKV chapters or Plex/Jellyfin). CAST_QUEUE items take `skip` (≤ 8 `{kind, start_ms, end_ms}`, kinds opening/ending/recap/preview, `QueueRequest.skips`, strict like the other fields) → `MediaItem.skipParts` (kept in the queue JSON as `skips`) → `MediaCastSession.loadIntro` uses them before Plex/Jellyfin/chapters; `Intro` has a `kind`, `PlaybackHub.tracks.skips` is a list, the casting card shows Skip intro/ending/recap/preview (`SkipIntro.partAt`, `skipTo`: a part that runs to the end jumps to the last second). AniBox for Android 0.81.0 sends them (it finds openings/endings by sound itself). AUTOMATION.md row `skip`. Not tried on a device.

4.11.1 (2026-12-08): the user's Digimon .ts files were still silent on a Chromecast (through CastApp and through AniBox), but had sound when CastApp mirrored the screen. Cause: `StreamHub.awaitInitSegment` started a converted stream without a sound track when the sound's AAC configuration came > 2.5 s after the (copied) picture's; with `freshSound` over a slow share that's normal. Now file conversions wait `StreamHub.FILE_AUDIO_GRACE_MS` (15 s; `MediaCastSession` and `HlsTranscode`), `hub.audioEnded()` (Transcoder audio threads' finally) starts at once when the sound gave up, `Transcoder.audioError`, a cast diary line per converted stream ("with sound" / "WITHOUT sound (reason)"). `TokenHttpServer.serve` catches InterruptedException (`stop()`'s shutdownNow crashed AniBox's copy of this code). Not tried on a device.

4.11.0 (2026-12-08): risk check R7 + R9 (thread for the 8 Dec open tasks; user: "Thats fine" to the plan). R7: `PartyRules.KNOWN_VIDEO_SITES`/`knownVideoSite`; a guest link from another site goes to `Party.asks` (max 5, one per guest phone) and the casting card's `PartyLinkAsk` dialog asks Allow/Decline; Allow adds it and every later link of that site this party (`allowedSites`); the page says "Sent to the host". R9: `AutomationParser.parse` refuses an empty secret (`secretMatches("", x)` = false), `AutomationSettings` makes a secret when switched on, on load and instead of an empty one (Remove is gone); `TvReceiver.guard` defaults to ASK on TVs too (a saved Anyone stays). Not tried on a device.

4.10.1 (2026-12-08): fixes from the review of 4.10.0. Hold-to-scrub in converted mode: `service/SeekCoalescer.kt` keeps the newest wanted position, `MediaCastSession.reloadSoon` reloads the stream once after 600 ms of quiet (no queue of 45 s reloads), `seekBy` adds to the pending target, `seekTo` clamps to duration - 1 s, `SeekCoalescer.add` is overflow-safe. `recoverFromError`: a conversion chosen by `castRemuxFirst` that breaks mid-play is tried once as the file as it is (`remuxRefused`, filtered out of the plan in `playIndex`) before the item is skipped. `Transcoder.onAudioFailed` + note `convert_audio_failed` when the sound conversion breaks off (was silent), channel count/sample rate defaults when missing. `castCantTakeContainer` strips `#fragment` and prefers the uri's ending over the title's; `CastRenderer` rethrows CancellationException around getReceiverStatus; `CastFileActivity.sharedUris` refuses file:// and CastApp's own content providers. Not tried on a device, not compiled (no SDK in that session).


4.10.0 (2026-12-07): the user's Play on TV report (thread "Fix casting control from the phone": AniBox for Android cast Digimon
Adventure, German dub `.ts` files, to a Chromecast: no sound, no control from the phone, the video came back after unplugging).
`PlaybackChecks.castRemuxFirst`/`castCantTakeContainer`: on a Chromecast MPEG-TS, AVI, MPEG-PS, FLV, WMV (by mime or ending) are
converted first in AUTO (picture copied where it can be), the file as it is stays the fallback; `Transcoder(freshSound)` then
encodes the sound fresh (TV recordings' AAC changes its channel layout). Reconnect after a drop: `CastRenderer.rejoinSession`
+ `CastRejoin.stillRunning`: the receiver is only joined again when GET_STATUS still lists the old session; otherwise
`TvSessionGoneException` ends the cast (failed `connection_lost`, `err_tv_closed_video`) instead of relaunching Google's player
on a TV that was unplugged. Owner controls: `AutomationParser.parseOwnerControl` + `AppReports.owner()` (ReportBinding's bound
target): STOP, PLAY_PAUSE, PLAY, PAUSE, NEXT, PREVIOUS, SEEK, VOLUME_*, MUTE from the queue's own app with its request_id
(>= 16 characters; Android 14+ shared identity must be report_to), no switch or secret; new action `SEEK` (`position_ms` /
`by_ms`, `CastService.ACTION_SEEK_BY`). AUTOMATION.md "Controlling your own play list". AniBox for Android 0.73.0 uses it.
Not tried on a device.

4.9.12 (2026-12-07): screen review item 11 (thread "Show every screen on every device", page https://claude.ai/artifact/NhERj25boq3Rq9bJwYPgMA): `TvRow` with both a `hint` and a `value` stacks the value under the hint as a small outlined pill (`stacked`), so the "Start playing while another app is open" row on CastApp TV's home no longer squeezes its label into a narrow column. Seen only in the CI screenshot `tv_home/tv_dark_en`.

4.9.11 (2026-12-05): fixes from the review of 5 Dec (thread "Review everything and plan next steps", page deleted 6 Dec; source /mnt/project-files/review/review-2026-12-05.html). `checkAutoLow` reads `settingsFlow.value.lowDelayMode` live (so the 4.9.10 reset really runs); `AutoLowDelay.appliesTo`: Auto only for Google Cast and CastApp TV (other TVs unchanged, as the rule above says); `WebProxy.headersFor`: guest paths never get the current item's headers; `Transcoder` closes the FFmpeg audio decoder in the audio thread and drains it whenever the file's end was reached; Connection report rows carry Wi-Fi dBm and Auto lowered. `build.yml`: a release fails without the signing secrets, checks both APKs' certificates with apksigner (not the committed test key, must start 50c0d1fe), and is made as a draft, filled, then published (a rerun fills missing APKs). TESTING.md has rows for 4.6-4.9.

4.9.10 (2026-12-02): fixes from the full review of AniBox, its Android app and CastApp (thread "Test and fix the whole
app suite"). `WebProxy.pathFor(url, guest)` marks a guest's path (`g.` before the Base64; decided per request, so a
late segment request after the queue moved on is still checked) and resolves a guest's HLS lines against the name the
guest sent, not the pinned IP. `LiveStats.begin()` returns a number and `end(n)` ignores an older cast's teardown.
`checkAutoLow` resets Auto (`AutoLowDelay.reset`) when the mode leaves AUTO mid-cast. `watchLag` uses `tvAddress`
(looked up on IO), sets the rate back to 1.0 after 3 checks without a measurable lag, counts a jump only when the TV
took it; the 4.9.7 fresh-start counters are gone. `Updates`: after a download the state stays `Available` (Android 10+
drops an activity start from the background), a complete download is reused (`ready.txt` with the tag), a cut-off one
(`done != total`) is refused. `CastAppFfmpegAudio.finish` queues the end of stream and drains the last PCM.
`LiveStats.maskAddresses` masks IPv6 (needs "::" or 5 colons, so clock times stay). `WifiNow.weak` ignores -127 dBm.
Not changed: the web-link Dolby probe has no time limit of its own (blocking read, Transcoder's own timeouts).

4.9.9 (2026-12-01): Dolby sound on Chromecasts, after the user's report (web-link MKV with AC-3, silent). `PlaybackChecks.castSoundCheck` now includes web links (not server files, live or HLS), so `castSoundFirst` converts their AC-3/E-AC-3 to AAC too. The converter decodes AC-3/E-AC-3 with FFmpeg first (Jellyfin's `media3-ffmpeg-decoder` 1.9.0+1, GPL-3.0, all ABIs; Java shim `androidx/media3/decoder/ffmpeg/CastAppFfmpegAudio.java`, copied from AniBox for Android), the phone's decoder otherwise; other sound falls back to FFmpeg when the phone has no decoder. Not used by the players (no extension renderer mode). Dolby the phone still can't decode = the `convert_no_sound` note. Not tried on a device.

4.9.8 (2026-12-01): Lower delay Off / On / Auto (`settings.LowDelayMode`, pref `low_delay_mode`, old `low_delay` true = ON, default AUTO; user's ask: "auto switch to better latency if the connection is bad"). `service/AutoLowDelay.kt` (pure, tested), checked every 3 s from the stats ticker in `CastSession.checkAutoLow`: stall (BUFFERING after PLAYING, also `LiveStats.stall`), lag > 3 s on two checks, or `WifiNow.weak` (2.4 GHz < -65 dBm) → `AdaptiveBitrate.setCap(60 %)` (or `setBitrate` without adaptive); back after 60 s good; low again within 5 min = stuck low. `support/WifiNow.kt` (moved out of ConnectionPanel; channel, BSSID tail when Android gives it). Casting card `SlowBandHint` on 2.4 GHz with a Wi-Fi settings button (apps can't pick the band). Reports 4/5 (4.9.7, 5 GHz): steady 1.3 s (Lower delay on) and 1.5 s (off), no stalls. Report 6 (1080p, 10-20 fps from the phone): a lag-based fresh start (12.7 s) ended in 29 s BUFFERING too, so fresh starts don't help: the lag-based one is gone (only after a playback error), and `watchLongBuffering` LOADs again after 6 s of BUFFERING following PLAYING (max 2, 60 s apart). Pattern in reports 3 and 6: PLAYING for < 1 s, BUFFERING, then ~29 s until PLAYING; a LOAD that didn't stall at once started in ~2-4 s.

4.9.7 (2026-12-01): the user's second Connection report: SEEK didn't help on that Chromecast, 1.25x brought 12.6 s down to 1.4 s, then the TV ran dry and buffered; afterwards the lag read 81.6 s because `mp4SentUs` took the max over all connections after the Chromecast re-requested the stream. Now `mp4SentUs` uses the newest connection (`Mp4Connection.seq`), `LagCatchUp` speeds up above 2.5 s (1.25 above 4 s) and goes back to 1.0 below 1.8 s, jumps are off by default (`jumpAboveS` = infinity). The report keeps all 120 s. The user saw the lag fall while the Connection window was open (still picture) and rise once closed (busy picture): more data than the Chromecast takes over 2.4 GHz; Lower delay is the advice. Third report (Lower delay on: 6.3 s down to 0.3-0.6 s and steady, then a stall at +61 s, IDLE, reload, the reloaded player sat 29 s in BUFFERING and played 29.6 s behind): `CastSession.startPlayerFresh` stops Google's player and launches it again before the LOAD, on a playback error and when the lag stays over 10 s on two checks (max 2 per cast, 90 s apart); the IDLE reason is journaled even when the state didn't change; the Connection count reads "player started fresh".

4.9.6 (2026-12-01): the casting card's extras (`DevicesScreen.ExtrasRow`) wrap in a `FlowRow` instead of scrolling sideways (user's screenshot: Connection was off screen, scrolling wasn't obvious). The user's first Connection report (Chromecast, 2.4 GHz -48 dBm, phone backlog < 0.1 s) showed Google's player sitting in BUFFERING up to 27 s after each load and then playing 23-29 s behind; restarts made it worse. `LagCatchUp` now never restarts: above 2.5 s it SEEKs to the TV's position + lag - 0.8 s (inside what the TV holds; given up after a jump that didn't help), rate 1.1 above 1 s, 1.25 above 3 s.

4.9.5 (2026-12-01): Connection panel while mirroring (user's ask: live test with data to copy). `support/LiveStats.kt` (counters
fed by `StreamServer` bytes, `StreamHub.countFrames`, `LiveClientQueue` drops/backlog, `CastSession` lag/catch-ups/restarts;
`tick` once a second, 120 s kept; `report` = English text, addresses masked x.x.x.N) + `ui/ConnectionPanel.kt` (chip on the
casting card, Copy). CastApp TV's lag from its reported position vs `mp4SentUs`. Setting `lowDelay` (`CastSettings.forMirroring`:
≤720p, ≤30 fps, 60 % bitrate). `LagCatchUp` tighter (1.0/0.6/3.0 s, checks every 3 s). The user wants nothing paid, so the own
Cast receiver (US$5 registration) stays off. Not tried on a device.

4.9.4 (2026-12-01): manual updates (user: Check for updates was hard to find, a closed prompt never came back; picked
"Update button on CastApp TV"). `tv/TvUpdates.kt`: a Check for updates row + `TvPanel` on the TV home (same `Updates`
flow; `openInstallPermission` falls back to the security settings on boxes without the per-app page). `Updates.found`
(pref `found_version`) keeps the newer version a check found, shown as `UpdateBanner` on the phone's home and on the
Settings row until installed (also after Later/Skip); the row is first under Help & support; tapping About's version checks.
Not tried on a device.

4.9.3 (2026-12-01): less mirroring delay on Chromecasts (user: "pretty delayed"). `StreamServer` caps the MP4 socket's send
buffer at 128 KB (Android's autotuned buffer hid seconds of picture from `LiveClientQueue`, whose limit is now 1 s), and
reports `mp4SentUs(host)`; `CastSession.watchLag` + `service/LagCatchUp.kt` compare it with Google's player's `currentTime`
every 4 s: `SET_PLAYBACK_RATE` 1.1 above 1.5 s (back to 1.0 below 0.8 s), restart at the newest picture after two checks
over 4 s (max 3, once a minute), lag in the cast diary. HLS playlist: `HOLD-BACK=2.0` + `EXT-X-START`. Not tried on a device.

4.9.2 (2026-12-01): a party guest's web link plays only through the phone (`MediaCastSession`: `guestLink` → only
`Delivery.PROXY`, never converted from the link; `WebProxy.publicOnly`: own look-up, home addresses refused with 403, plain
http connects to the checked address with a Host header (`WebProxy.pinnedUrl`), HTTPS by name with certificate checks,
no redirects followed or passed on). That closes the DNS-rebinding gap left in 4.9.1. Not tried on a device.

4.9.1 (2026-12-01): fixes from the final review of 4.9.0. Party: `Party.stillSafe` re-runs `PartyLinkCheck` for guest entries in
`MediaCastSession.playIndex` before loading (skipped with `party_link_skipped`; the TV's own lookup a few seconds later is the gap left),
`PartyRules.embeddedIpv4` (mapped, NAT64, 6to4, Teredo) and a pure `ipv6Bytes` parser, 3 s per hop / 8 s per chain, a probe that fails is
refused, one check per guest at a time. Burn fallback reloads the TV once the extracted track is ready; `noBurn` keyed by device + item.
`FrameRateMatch`: exact fit (0.05 %) preferred, loose (0.2 %) only without one; `before` per activity (WeakHashMap).

4.9.0 (2026-12-01): the cross-check's fixes and ideas. Burn-in fallback: when a styled/picture track was meant to be
burned in but the item plays without converting, `MediaCastSession.burnFallback` uses a readable embedded track or none, with a
note (`burn_fallback_plain`/`_off`). Party links: `PartyRules.linkProblem` parses with `java.net.URI` (no `\\`, no user info,
host checked after parsing) and `party/PartyLinkCheck.kt` resolves the name and follows up to 5 redirects by hand before
queuing (DNS rebinding after the check stays possible). CastApp TV frame-rate match (`tv/FrameRateMatch.kt`, pref
`match_frame_rate`, off by default; same size, refresh = fps x1..5 within 0.2 %, restored on close; the same file is in
AniBox for Android's player). Not tried on a device.

4.8.2 (2026-12-01): fixes from the final review (https://claude.ai/artifact/FgKDJybHpFi1G5QGjpG21j): an item's end is handled once
(`MediaCastSession.endHandled`: repeated FINISHED, later STOPPED/ERROR ignored), CastApp TV applies only the given parts of
`castapp:substyle` over the TV's own caption style (`SubtitleStyle.decodePartial`), party links to home addresses refused
(`PartyRules.isLocalHost`), per-guest limit by address, one upload per phone and bytes still arriving reserved;
`tools/make-signing-key.ps1` passes the password via an environment variable and refuses inside a git folder.

4.8.1 (2026-11-30): APK names carry the version (user's wish): releases hold `CastApp-<v>.apk` and `CastApp-wear-<v>.apk`
and, for the Downloader link `releases/latest/download/CastApp.apk` and the update check of 4.8.0 and older, the same
files as `CastApp.apk` / `CastApp-wear.apk` (keep those). `ReleaseInfo.pickApk` prefers the versioned name.

4.8.0 (2026-11-30): the user's picks from the ideas round (1, 2, 4, 5, 7, 8, 11, 12). Skip intro (`service/SkipIntro.kt`,
`capture/MkvChapters.kt`, Plex `includeMarkers`, Jellyfin `MediaSegments`), Next plays by itself as a switch (`autoNext`; only
the play list the user made, nothing added from folders), Even loudness (`capture/Leveler.kt`; phone: Transcoder, CastApp TV:
`tv/LevelerProcessor.kt` via DIDL `castapp:level`), second subtitle language at the top (`subtitles/SecondSubtitles.kt`,
`Cue.top`, switch in the picker), seek previews (`previewFrame`), slideshow with music (`service/SlideshowMusic.kt`, DIDL
`castapp:music:` for CastApp TV, else the phone plays them), heat guard (`capture/HeatGuard.kt`), and the party queue with a
shared remote (`party/`: its own `TokenHttpServer` with POST on port 49620, home network only; guests add links or upload
videos to `cache/party`, deleted when the cast ends; QR via zxing core; "My turn" = `Peers.turnFor`: hand-over offer to the guest's CastApp, or the host is asked when guests may not use the remote). Nothing of it tried on a device.

4.7.0 (2026-11-30): styled (ASS/SSA) and picture (PGS/VobSub/DVB) subtitles are burned into the converted picture for
Chromecasts (`subtitles/SubtitleBurner.kt`: a Media3 extractor reads the track ahead of the picture into `BurnTimeline`,
an offscreen `SubtitleView` paints it, `GlScaler.Overlay` blends it; `MediaCastSession.burnFor`, `/tx/` URL carries the
choice key and timing offset; setting `CastBurn` in `SubtitleStyleSettings`, same keys as AniBox's `cast_burn_subs`).
Picture tracks are listed in the picker for Chromecasts. Not tried on a device: speed of painting while converting.

4.6.0 (2026-11-30): Dolby sound (AC-3/E-AC-3) on Chromecasts is converted first (`PlaybackChecks.castSoundFirst`, local
videos only, when `Transcoder.probe` says the phone converts it with its sound; `ConvertCheck.audioMime`); `PlaybackCaps.TV`
no longer lists ac3/eac3, so Plex/Jellyfin convert that sound to AAC. Subtitle look gained `SubtitlePosition` and
`SubtitleFont` (`castapp:substyle` `pos=`/`font=`, also sent by AniBox 1.51; TV: `setBottomPaddingFraction`, typeface;
Cast: fontGenericFamily, no position). TLS checked 2026-11-30: no pinned versions anywhere, LAN media is plain http.


4.4.3 (2026-11-29): the design check (C1 to C4 of https://claude.ai/artifact/3gaBW44ZSRasw6tGtDwP3f, user: "All"). The casting card
has one row of extras: `PlaybackExtras(state) { MultiScreenChips(state) }` puts "Add a screen", Hand over and the join chips after the
sleep timer; `MultiScreenSection` only lists the screens. TV channels: the search box shows after the top bar's magnifier (or while
it holds text), the "Channels: N" line is gone. Tile hint "Shares, NAS, cloud". CI: a manual run of `build.yml` with
`print_screenshots: true` and `screenshots` = `screen/variant` names (e.g. `home_file/phone_light_en`) renders the screenshots and
prints the chosen ones into the log as base64 JPEG between "=== name" and "=== end" (get_job_logs with `return_content`).

4.4.0 (2026-11-25): the debug report has a cast diary (`support/CastJournal.kt`, file `files/support/cast-journal.txt`,
with `support/SoundState.kt`), because the user's phone (TCL T807D, Android 16) kept only a minute of logcat. Share… was
broken since the two FileProviders shared one class (now `support/AppFileProviders.kt`). The user's 24 Nov reports showed
Stream mode Compatible (HLS) = the big delay; the Shield was found only as Google Cast. CI now runs lint.

4.3.0 (2026-11-24): CastApp TV made for the remote (focus ring and sofa sizes in `tv/TvUi.kt`, home list with side
panels, full-screen questions, the player's key logic in `tv/TvRemote.kt` with subtitle and sound lists). It compiled and
passed the unit tests only on GitHub; the screens were never rendered (`docs/tv_home.png` is the old home) or seen on a TV.

Everything is built and unit-tested, but most features since 3.1 have **not been tried on real devices yet**.
First device test (2026-11-23, an Android 14+ phone with a MediaTek chip + the Shield): the self-test had no problems (notes:
notifications off, battery optimization, no speech model); the Shield shows up as CastApp TV; mirroring works but
the delay felt bigger than expected (unclear whether the Google Cast or the CastApp TV entry was used); sound was
missing once; "Send debug log" didn't work (cause unknown; 4.2.0 adds Save as file / Copy). The Shield's real
`/castapp/capabilities`: no decoder for Hi10P or AV1 (not even software), no DTS/TrueHD (no decoder, no passthrough
on the user's TV), AC-3/E-AC-3 decoded and passed through. 4.2.0 answered the test: switch whole screen <-> one app
in the running session, the live mode on the main screen, the debug log dialog, "Use CastApp TV" for Google Cast
entries of boxes that run it, a note when an app's sound can't be recorded.
The redesigned main screen (violet theme and bundled Plus Jakarta Sans font, no Material You colors any more;
"Recent on this phone" behind the optional video permission) has been seen on one real phone so far (the user's
screenshots, 2026-11-23: as designed).
Reports from the TESTING.md round are the next input: expect fixes in device handshakes (Cast, DLNA, AirPlay,
Roku), Plex/Jellyfin transcoding parameters, hand-over on Google Cast, recordings on Android 12+ and the
Wear OS Data Layer.
