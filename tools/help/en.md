# group start | Start here
# group watching | While it plays
# group sources | Where videos come from
# group tv | TVs and other screens
# group fix | Fix things

## cast | Cast a video to the TV
group: start
see: castingcard, screenoff, notfound
> Pick a TV at the top, then a video from this phone, a share or a link.
1. Phone and TV on the same Wi-Fi (not a guest network).
2. Tap **Cast to** and pick your TV. **Video** lists TVs, **Audio** speakers.
3. Tap a tile: **Phone videos**, **Photos**, **Music**, **Plex**, **Jellyfin**, **Network & cloud**, **TV channels** or **Web videos**.
4. Pick the video. The bar at the bottom shows what plays; tap it for the casting card.
- The ⋮ next to a TV has its remote, forget and wake up.
- **Recent on this phone** plays your newest videos with one tap.

## mirror | Mirror the screen or one app
group: start
see: screenoff, castingcard
> Send what this phone shows or plays to the TV.
1. Pick the TV under **Cast to**.
2. Tap **Mirror screen**, **One app** or **Phone sound**, then confirm Android's "Start casting?".
3. While it runs, tap the highlighted button to stop, or the other one to switch between whole screen and one app.
- The **Mirror screen** quick tile starts it from anywhere.
- Delay or stutter: **Quality** on the casting card, or a CastApp TV for the lowest delay.
- On a Chromecast the picture stays about a second behind: when it falls further behind, CastApp lets it play a little faster until it is about 2 seconds behind. A busy picture means more data; **Settings → Lower delay** on **Auto** (the default) sends less data by itself while the TV stalls or falls behind. Keep **Settings → Stream mode** on **Low latency**; **Compatible (HLS)** is a few seconds behind.
- **Connection** on the casting card shows live how far behind the TV is, what is sent and the Wi-Fi; **Copy** puts the last minute on the clipboard to send to someone helping you.
- Busy Wi-Fi: **Settings → Lower delay → On** always mirrors at 720p and 30 fps with less data. On 2.4 GHz the casting card suggests your 5 GHz network; Android doesn't let apps pick the band, so connect the phone to it yourself (a separate 5 GHz network name on the router helps).

## screenoff | Casting with the screen off
group: watching
see: mirror
> Files, photos, web videos and channels keep playing when the phone is locked; mirroring doesn't.
- Files, photos, web videos, channels: lock the phone, the TV fetches them itself.
- Phone sound: keeps playing on most phones.
- One app: use **Dark screen**; the phone's screen goes black, the TV doesn't see it.
- The whole screen: no, there is nothing to mirror when it's off.
- Casting stops when the screen is off? Settings → **Help & support**: allow CastApp in the background.

## castingcard | The casting card: quality, subtitles, queue
group: watching
see: subs, remote, several
> Tap the bar at the bottom while something plays: every control in one place.
1. Pause, jump, next and previous, volume and **Stop**.
2. **Quality**: a smaller size helps on weak Wi-Fi or a stuttering TV.
3. **Subtitles**: pick one, find one online, or let the phone write them.
4. **Use this phone as the remote** shows the TV's keys; **All buttons** opens the full remote.
- **Add a screen** plays on another TV too. **Hand over…** gives the cast to another phone.

## extras | Skip intro, two subtitle languages and more
group: watching
see: castingcard, subs, party
> Small helpers while a video plays. Most have a switch in Settings.
1. **Skip intro**: a button on the casting card while the opening plays. It needs chapters in the MKV file named Opening or OP, or Plex or Jellyfin intro markers.
2. **Next video plays by itself** (Settings → Videos, music and photos): only for videos you put in the play list yourself. Off: CastApp waits for you after each one.
3. **Two subtitle languages**: choose a **Second subtitle language** in Settings → Subtitles. It shows at the top, your normal subtitles at the bottom. The switch in the subtitle picker goes back to one language.
4. **Even loudness** (Settings → Sound): evens out quiet and loud parts. CastApp TV does it itself; for other TVs the phone converts the video.
5. **Previews while seeking** (Settings → Videos, music and photos): a small picture of the spot while you drag the progress bar.
- **Slideshow with music**: while photos play, tap **Add music** on the casting card. CastApp TV plays the songs itself; with other TVs they play on the phone.
- **Heat guard** (Settings → Picture): when the phone gets hot while converting, the quality goes one step down instead of stuttering.

## remote | Use the phone as the TV remote
group: watching
see: castingcard
> Network remote for Google TV, Shield, Roku, Samsung and LG; Bluetooth or infrared for others.
1. Tap **Remote control** at the top of the main screen.
2. Pick the TV and confirm on it: Google TV and Shield show a code, Samsung asks to **Allow**, LG asks to accept.
- Bluetooth remote: pair the phone in the TV's Bluetooth settings first (Shield: Settings → Remotes & Accessories → Add accessory).
- Infrared only works on phones with an IR blaster.

## subs | Subtitles
group: watching
see: castingcard, anibox
> Subtitles next to the video come along by themselves; CastApp can also find them online or write them.
1. Files named like the video (.srt, .vtt, .ass) are picked up; the first of your subtitle languages shows.
2. **Find subtitles** on the casting card looks on OpenSubtitles (with your own free key in Settings).
3. **Write subtitles**: the phone listens and writes them offline. Pick the **Spoken language** in **Settings → Subtitles** first.
- Live TV and mirroring: Android's **Live Caption** captions what plays on the phone.
- A CastApp TV shows styled ASS subtitles. For a Chromecast the phone burns styled and picture subtitles (PGS, VobSub) into the picture while it converts the video (**Settings → Subtitles → Chromecast: burn subtitles into the picture**).
- **Settings → Subtitles → Subtitle look on the TV**: size, colour, background, position and font. A Chromecast always shows them at the bottom.

## castapptv | CastApp TV on the Shield or Fire TV
group: tv
see: anibox, several, notfound
> The same app on an Android TV box turns it into a receiver with low delay that plays almost everything.
1. Install CastApp on the TV (on the Shield with Downloader: the address of CastApp.apk).
2. Open CastApp on the TV once. It says "Ready to cast" and stays ready, also after a restart.
3. On the phone it shows up with a **CastApp TV** label.
- The first cast from a phone or app it doesn't know asks on the TV first (**Ask first**); paired phones cast straight away. You can change it to **Anyone on the network** or **Only paired phones (code)**.
- It plays MKV, HEVC and styled subtitles itself, so Plex or the phone don't have to convert.
- Other apps can cast to it too (it is a standard DLNA TV).
- **Receive on this phone** makes a phone a receiver as well; **Swap: TV → phone** turns mirroring around.
- **Match the video's frame rate** (on the TV's home screen, off by default) switches the TV to 24 Hz for anime and films, so pans don't judder.
- **Check for updates** on the TV's home screen installs a new CastApp with the remote. **Updates by themselves** (on by default) downloads new versions in the background; Android on the Shield and Fire TV asks once with **Install** the next time you open CastApp TV.

## several | Several screens, join and hand over
group: tv
see: castingcard, castapptv
> Play on more than one TV, let others join, or give your cast to another phone.
1. **Add a screen** on the casting card: pick another TV or speaker.
2. Other phones with CastApp see "… is casting …" and can tap **Join**.
3. **Hand over…** offers your cast to another phone; it moves only after their yes.
- CastApp TVs stay within about 0.1 s of each other; other TVs within about a second.

## party | Party queue: friends add videos
group: tv
see: several, extras
> Friends on the same Wi-Fi add videos to your play list and can use the remote, no app needed.
1. Start a video, then tap **Party** on the casting card and **Start party**.
2. Friends scan the QR code with their phone's camera. A page opens in their browser.
3. There they add a link to a video file, or send a video from their phone. Everyone sees who added what.
4. With **Guests may use the remote** on, they can pause, skip and pick what plays next.
5. A friend with CastApp open on their phone taps **My turn** on the page to take the TV over. With the remote allowed they just say yes in their CastApp; otherwise you're asked first.
- Works with every TV CastApp casts to, also without CastApp on the TV.
- YouTube links and links to devices at home (router, TV, NAS) can't go in the list; cast those from your phone.
- A link from a site CastApp doesn't know waits for you: **Allow** (also takes later links from that site for this party) or **Decline**. The guest's page says "Sent to the host".
- Friends' links play through your phone (never straight from the TV), so your phone needs to stay on the Wi-Fi while they play.
- Each friend's phone sends one file at a time and can add up to 50 videos.
- Videos sent by guests are deleted from your phone when the cast ends.

## plex | Plex and Jellyfin
group: sources
see: network, anibox
> Sign in once, then browse your libraries and play on the TV with resume points.
1. Tap the **Plex** or **Jellyfin** tile.
2. Plex: sign in with the code at plex.tv/link. Jellyfin: the server is found, then type your user name and password.
3. Pick an episode. The next ones are queued, and watched marks go back to the server.
- A CastApp TV gets the file as it is; other TVs get what the server converts.

## network | Network folders, NAS and cloud
group: sources
see: away, plex
> Play straight from a Windows share, a NAS, the Shield's drives or WebDAV.
1. **Network & cloud** → **+** → Windows / Samba share or WebDAV.
2. Type the server, share, user name and password, or paste the address from File Explorer (\\server\share\folder).
3. Tap a file: the whole folder plays as a list.
- Passwords stay encrypted on this phone.
- The Shield's drives: Settings → Device Preferences → Storage → Transfer files over local network shows its name, user and password.

## away | Your files away from home
group: sources
see: network
> The TV always plays on its own Wi-Fi; your shares are reached through a VPN to home.
1. Install Tailscale on the phone and at home (for example the Shield), same account.
2. Add the share with its Tailscale address (100.x.x.x).
- Never open the Windows share port (445) to the internet.
- Your home upload should give at least 10 Mbit/s for full HD; a smaller **Quality** helps.

## channels | TV channels (IPTV)
group: sources
see: cast
> Add your channel list once, then switch channels with Previous and Next.
1. Tap **TV channels**, then **+**.
2. Add the list as a link, a file, or a provider log-in.
3. Pick a channel. **Grid** shows the guide; tap a programme for catch-up, a reminder or a recording.
- A PIN locks or hides groups and channels.
- Only use channel lists you are allowed to watch.

## web | Web videos
group: sources
see: cast
> CastApp's browser finds the video on a page and sends it to the TV.
1. Tap **Web videos** and open the page, or share a page from another browser to CastApp.
2. Start the video on the page, then tap **Cast video**.
- Several listed? Try the "Stream (HLS)" one.

## anibox | Using CastApp with AniBox
group: tv
see: castapptv, subs
> AniBox keeps your library; CastApp TV on the Shield plays what AniBox sends. AniBox doesn't need CastApp on the phone.
1. AniBox on the PC: **Play on TV** and pick CastApp TV.
2. AniBox on the phone casts by itself (**On TV** on a show). With CastApp installed, **Through CastApp** is one more choice; then AniBox's Playing on TV bar can still pause, jump, skip and stop it.
3. What you watch counts in AniBox; it marks episodes watched by itself.
- AniBox picks the sound and subtitle track for CastApp TV, and converts sound the TV can't play.
- AniBox has its own help, in its Help tab.

## notfound | The TV isn't found
group: fix
see: debug, castapptv
> Mostly a network problem: same Wi-Fi, no guest network, and the TV switched on.
1. On the main screen, **Cast to** → **Scan network**.
2. Still missing: **Add by IP** (the TV shows it under Settings → Network).
3. **Settings → Help & support → Why can't I find my TV?** checks the network and explains.
- Speakers: switch to **Audio**.
- CastApp TV: open CastApp on the TV once.
- Some routers keep 2.4 GHz and 5 GHz, or cable and Wi-Fi, apart.

## noplay | A video doesn't play or stutters
group: fix
see: castingcard, debug
> Most problems are the format or the Wi-Fi; a setting usually fixes it.
1. A file won't play: Settings → **Convert videos the TV can't play** → Always.
2. The TV spins and shows nothing: Settings → **Stream mode** → Compatible (HLS).
3. Choppy picture: a lower **Quality**, or the router closer.
4. Lips and sound don't match: Settings → **Sound sync**.
- Picture broken with HEVC: set the video codec to **H.264** in Settings.
- No sound on a Chromecast with Dolby (AC-3, E-AC-3) sound: CastApp turns that sound into AAC by itself while it plays, also for web links, and with its own decoder on phones that have none. Not when **Convert videos the TV can't play** is set to Never.

## debug | Test this phone and send a debug log
group: fix
see: notfound, noplay
> Two buttons that show what goes wrong; nothing is sent unless you send it.
1. **Settings → Help & support → Test this phone**: checks encoders, capture, notifications, network and more, in plain words.
2. **Send debug log**: **Share…**, **Save as file…** or **Copy short version**.
- **Check for updates** (first under Help & support, or tap the version under About) looks for a new version. A found update stays on the home screen until it is installed.
- **Install updates by themselves** (on by default): every few hours on Wi-Fi or cable CastApp downloads a new version and installs it while you aren't using it. Android 12 and newer asks nothing (only once for the first update after the switch); older Android asks once when you open CastApp next.
