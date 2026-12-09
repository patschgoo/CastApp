# group start | Erste Schritte
# group watching | Während es läuft
# group sources | Woher Videos kommen
# group tv | Fernseher und andere Bildschirme
# group fix | Wenn etwas nicht klappt

## cast | Ein Video auf den Fernseher streamen
group: start
see: castingcard, screenoff, notfound
> Oben einen Fernseher wählen, dann ein Video vom Handy, einer Freigabe oder einem Link.
1. Handy und Fernseher im selben WLAN (kein Gastnetz).
2. **Streamen an** tippen und den Fernseher wählen. **Video** zeigt Fernseher, **Audio** Lautsprecher.
3. Eine Kachel tippen: **Handy-Videos**, **Fotos**, **Musik**, **Plex**, **Jellyfin**, **Netzwerk & Cloud**, **TV-Sender** oder **Web-Videos**.
4. Das Video wählen. Die Leiste unten zeigt, was läuft; antippen öffnet die Wiedergabekarte.
- Das ⋮ neben einem Fernseher hat seine Fernbedienung, Vergessen und Aufwecken.
- **Neu auf diesem Handy** spielt deine neuesten Videos mit einem Tipp.

## mirror | Bildschirm oder eine App spiegeln
group: start
see: screenoff, castingcard
> Schick, was das Handy zeigt oder spielt, an den Fernseher.
1. Unter **Streamen an** den Fernseher wählen.
2. **Bildschirm spiegeln**, **Eine App** oder **Handy-Ton** tippen, dann Androids „Streaming starten?“ bestätigen.
3. Während es läuft: den hervorgehobenen Knopf tippen zum Beenden, den anderen zum Wechseln zwischen ganzem Bildschirm und einer App.
- Die Schnelleinstellung **Bildschirm spiegeln** startet es von überall.
- Verzögerung oder Ruckeln: **Qualität** auf der Wiedergabekarte, oder ein CastApp TV für die kleinste Verzögerung.
- Auf einem Chromecast bleibt das Bild etwa eine Sekunde zurück: Fällt es weiter zurück, lässt CastApp es etwas schneller laufen, bis es etwa 2 Sekunden hinterher ist. Ein bewegtes Bild bedeutet mehr Daten; **Einstellungen → Weniger Verzögerung** auf **Automatisch** (Standard) schickt von selbst weniger Daten, solange der Fernseher puffert oder hinterherhängt. Lass **Einstellungen → Streammodus** auf **Geringe Verzögerung**; **Kompatibel (HLS)** ist ein paar Sekunden hinterher.
- **Verbindung** auf der Wiedergabekarte zeigt live, wie weit der Fernseher zurück ist, was gesendet wird und das WLAN; **Kopieren** legt die letzte Minute in die Zwischenablage, um sie jemandem zu schicken, der dir hilft.
- Volles WLAN: **Einstellungen → Weniger Verzögerung → An** spiegelt immer mit 720p und 30 fps und weniger Daten. Im 2,4-GHz-WLAN schlägt die Cast-Karte dein 5-GHz-Netz vor; Android lässt Apps das Band nicht wählen, also verbinde das Handy selbst (ein eigener Name für das 5-GHz-Netz im Router hilft).

## screenoff | Streamen mit ausgeschaltetem Bildschirm
group: watching
see: mirror
> Dateien, Fotos, Web-Videos und Sender laufen weiter, wenn das Handy gesperrt ist; Spiegeln nicht.
- Dateien, Fotos, Web-Videos, Sender: Handy sperren, der Fernseher holt sie selbst.
- Handy-Ton: läuft auf den meisten Handys weiter.
- Eine App: **Bildschirm abdunkeln** nutzen; der Handybildschirm wird schwarz, der Fernseher sieht davon nichts.
- Der ganze Bildschirm: nein, ausgeschaltet gibt es nichts zu spiegeln.
- Das Streamen stoppt bei ausgeschaltetem Bildschirm? Einstellungen → **Hilfe & Support**: CastApp im Hintergrund erlauben.

## castingcard | Die Wiedergabekarte: Qualität, Untertitel, Liste
group: watching
see: subs, remote, several
> Tipp auf die Leiste unten, während etwas läuft: alle Knöpfe an einem Ort.
1. Pause, springen, nächstes und vorheriges, Lautstärke und **Stopp**.
2. **Qualität**: Eine kleinere Größe hilft bei schwachem WLAN oder einem ruckelnden Fernseher.
3. **Untertitel**: einen wählen, online suchen oder vom Handy schreiben lassen.
4. **Dieses Handy als Fernbedienung nutzen** zeigt die Tasten des Fernsehers; **Alle Tasten** öffnet die ganze Fernbedienung.
- **Bildschirm hinzufügen** spielt auch auf einem weiteren Fernseher. **Übergeben…** gibt das Streamen an ein anderes Handy.

## extras | Intro überspringen, zwei Untertitelsprachen und mehr
group: watching
see: castingcard, subs, party
> Kleine Helfer, während ein Video läuft. Die meisten haben einen Schalter in den Einstellungen.
1. **Intro überspringen**: ein Knopf auf der Wiedergabekarte, während das Opening läuft. Dafür braucht die MKV-Datei Kapitel namens Opening oder OP, oder Plex bzw. Jellyfin markieren das Intro.
2. **Nächstes Video startet von selbst** (Einstellungen → Videos, Musik und Fotos): nur für Videos, die du selbst in die Wiedergabeliste gelegt hast. Aus: CastApp wartet nach jedem Video auf dich.
3. **Zwei Untertitelsprachen**: Wähle unter Einstellungen → Untertitel eine **Zweite Untertitelsprache**. Sie steht oben, deine normalen Untertitel unten. Der Schalter in der Untertitelauswahl geht zurück zu einer Sprache.
4. **Gleichmäßige Lautstärke** (Einstellungen → Ton): gleicht leise und laute Stellen an. CastApp TV macht das selbst; für andere Fernseher wandelt das Handy das Video um.
5. **Vorschau beim Spulen** (Einstellungen → Videos, Musik und Fotos): ein kleines Bild der Stelle, während du den Fortschrittsbalken ziehst.
- **Diashow mit Musik**: Während Fotos laufen, tipp auf der Wiedergabekarte auf **Musik hinzufügen**. CastApp TV spielt die Lieder selbst; bei anderen Fernsehern laufen sie auf dem Handy.
- **Hitzeschutz** (Einstellungen → Bild): Wird das Handy beim Umwandeln heiß, geht die Qualität eine Stufe runter, statt zu ruckeln.

## remote | Das Handy als Fernbedienung
group: watching
see: castingcard
> Übers Netz für Google TV, Shield, Roku, Samsung und LG; Bluetooth oder Infrarot für andere.
1. Oben auf dem Hauptbildschirm **Fernbedienung** tippen.
2. Den Fernseher wählen und dort bestätigen: Google TV und Shield zeigen einen Code, Samsung fragt nach **Erlauben**, LG nach Annehmen.
- Bluetooth-Fernbedienung: das Handy zuerst in den Bluetooth-Einstellungen des Fernsehers koppeln (Shield: Einstellungen → Fernbedienungen und Zubehör → Zubehör hinzufügen).
- Infrarot geht nur bei Handys mit IR-Sender.

## subs | Untertitel
group: watching
see: castingcard, anibox
> Untertitel neben dem Video kommen von selbst mit; CastApp kann sie auch online suchen oder schreiben.
1. Dateien mit dem Namen des Videos (.srt, .vtt, .ass) werden gefunden; die erste deiner Untertitelsprachen wird gezeigt.
2. **Untertitel suchen** auf der Wiedergabekarte sucht auf OpenSubtitles (mit deinem eigenen kostenlosen Schlüssel in den Einstellungen).
3. **Untertitel erstellen**: Das Handy hört zu und schreibt sie offline. Vorher **Gesprochene Sprache** unter **Einstellungen → Untertitel** wählen.
- Live-TV und Spiegeln: Androids **Live-Untertitel** untertitelt, was auf dem Handy läuft.
- Ein CastApp TV zeigt gestylte ASS-Untertitel. Für einen Chromecast brennt das Handy gestylte und Bild-Untertitel (PGS, VobSub) beim Umwandeln ins Bild ein (**Einstellungen → Untertitel → Chromecast: Untertitel ins Bild einbrennen**).
- **Einstellungen → Untertitel → Aussehen der Untertitel auf dem Fernseher**: Größe, Farbe, Hintergrund, Position und Schrift. Ein Chromecast zeigt sie immer unten.

## castapptv | CastApp TV auf der Shield oder dem Fire TV
group: tv
see: anibox, several, notfound
> Dieselbe App auf einer Android-TV-Box macht sie zum Empfänger mit wenig Verzögerung, der fast alles abspielt.
1. CastApp auf dem Fernseher installieren (auf der Shield mit Downloader: die Adresse von CastApp.apk).
2. CastApp auf dem Fernseher einmal öffnen. Es zeigt „Bereit zum Streamen“ und bleibt bereit, auch nach einem Neustart.
3. Auf dem Handy erscheint es mit dem Hinweis **CastApp TV**.
- Es spielt MKV, HEVC und gestylte Untertitel selbst, sodass Plex oder das Handy nichts umwandeln müssen.
- Andere Apps können auch dorthin streamen (es ist ein normaler DLNA-Fernseher).
- **Auf diesem Handy empfangen** macht auch ein Handy zum Empfänger; **Tauschen: Fernseher → Handy** dreht das Spiegeln um.
- **Bildrate an das Video anpassen** (auf dem Startbildschirm des Fernsehers, aus ab Werk) schaltet den Fernseher für Anime und Filme auf 24 Hz, damit Kameraschwenks nicht ruckeln.
- **Nach Updates suchen** auf dem Startbildschirm des Fernsehers installiert ein neues CastApp mit der Fernbedienung. **Updates von selbst** (standardmäßig an) lädt neue Versionen im Hintergrund; Android auf der Shield und dem Fire TV fragt beim nächsten Öffnen von CastApp TV einmal mit **Installieren**.
- Der erste Stream von einem unbekannten Handy oder einer App fragt zuerst am Fernseher (**Erst fragen**); gekoppelte Handys streamen sofort. Du kannst es auf **Jeder im Netzwerk** oder **Nur gekoppelte Handys (Code)** ändern.

## several | Mehrere Bildschirme, zuschauen und übergeben
group: tv
see: castingcard, castapptv
> Auf mehreren Fernsehern spielen, andere zuschauen lassen oder das Streamen an ein anderes Handy geben.
1. **Bildschirm hinzufügen** auf der Wiedergabekarte: einen weiteren Fernseher oder Lautsprecher wählen.
2. Andere Handys mit CastApp sehen „… streamt …“ und können **Zuschauen** tippen.
3. **Übergeben…** bietet dein Streamen einem anderen Handy an; es wechselt erst nach dessen Ja.
- CastApp-TVs bleiben etwa 0,1 s beieinander, andere Fernseher etwa eine Sekunde.

## party | Party-Warteschlange: Freunde fügen Videos hinzu
group: tv
see: several, extras
> Freunde im selben WLAN fügen Videos zu deiner Wiedergabeliste hinzu und können die Fernbedienung nutzen, ohne App.
1. Starte ein Video, tipp auf der Wiedergabekarte auf **Party** und dann auf **Party starten**.
2. Freunde scannen den QR-Code mit der Kamera ihres Handys. Eine Seite öffnet sich im Browser.
3. Dort fügen sie einen Link zu einer Videodatei hinzu oder schicken ein Video von ihrem Handy. Alle sehen, wer was hinzugefügt hat.
4. Ist **Gäste dürfen die Fernbedienung nutzen** an, können sie pausieren, überspringen und wählen, was als Nächstes läuft.
5. Wer CastApp auf dem Handy offen hat, tippt auf der Seite auf **My turn** und übernimmt den Fernseher. Ist die Fernbedienung erlaubt, sagt er nur in seiner CastApp ja; sonst wirst du zuerst gefragt.
- Klappt mit jedem Fernseher, auf den CastApp streamt, auch ohne CastApp auf dem Fernseher.
- YouTube-Links und Links zu Geräten zu Hause (Router, Fernseher, NAS) passen nicht in die Liste; streame sie von deinem Handy.
- Ein Link von einer Seite, die CastApp nicht kennt, wartet auf dich: **Erlauben** (gilt dann auch für spätere Links dieser Seite in dieser Party) oder **Ablehnen**. Auf der Seite des Gasts steht „Sent to the host“.
- Links von Freunden laufen über dein Handy (nie direkt vom Fernseher), also bleib mit dem Handy im WLAN, solange sie laufen.
- Jedes Handy eines Freundes schickt eine Datei nach der anderen und kann bis zu 50 Videos hinzufügen.
- Von Gästen geschickte Videos werden vom Handy gelöscht, wenn das Streamen endet.

## plex | Plex und Jellyfin
group: sources
see: network, anibox
> Einmal anmelden, dann in deinen Mediatheken stöbern und mit Fortsetzungspunkten auf dem Fernseher spielen.
1. Die Kachel **Plex** oder **Jellyfin** tippen.
2. Plex: mit dem Code auf plex.tv/link anmelden. Jellyfin: Der Server wird gefunden, dann Benutzername und Passwort eintippen.
3. Eine Folge wählen. Die nächsten kommen in die Liste, und Gesehen-Markierungen gehen zurück an den Server.
- Ein CastApp TV bekommt die Datei, wie sie ist; andere Fernseher bekommen, was der Server umwandelt.

## network | Netzwerkordner, NAS und Cloud
group: sources
see: away, plex
> Direkt von einer Windows-Freigabe, einem NAS, den Festplatten der Shield oder WebDAV spielen.
1. **Netzwerk & Cloud** → **+** → Windows-/Samba-Freigabe oder WebDAV.
2. Server, Freigabe, Benutzername und Passwort eintippen, oder die Adresse aus dem Explorer einfügen (\\server\freigabe\ordner).
3. Eine Datei tippen: Der ganze Ordner spielt als Liste.
- Passwörter bleiben verschlüsselt auf diesem Handy.
- Festplatten der Shield: Einstellungen → Geräteeinstellungen → Speicher → Dateien im lokalen Netzwerk übertragen zeigt Name, Benutzer und Passwort.

## away | Deine Dateien unterwegs
group: sources
see: network
> Der Fernseher spielt immer in seinem eigenen WLAN; deine Freigaben erreichst du über ein VPN nach Hause.
1. Tailscale auf dem Handy und zu Hause (zum Beispiel auf der Shield) installieren, mit demselben Konto.
2. Die Freigabe mit ihrer Tailscale-Adresse (100.x.x.x) hinzufügen.
- Öffne den Port der Windows-Freigabe (445) nie ins Internet.
- Dein Upload zu Hause sollte für Full HD mindestens 10 Mbit/s schaffen; eine kleinere **Qualität** hilft.

## channels | TV-Sender (IPTV)
group: sources
see: cast
> Deine Senderliste einmal hinzufügen, dann mit Vorheriger und Nächster umschalten.
1. **TV-Sender** tippen, dann **+**.
2. Die Liste als Link, Datei oder Anbieter-Anmeldung hinzufügen.
3. Einen Sender wählen. **Raster** zeigt das Programm; eine Sendung antippen für Nachholen, Erinnerung oder Aufnahme.
- Eine PIN sperrt oder versteckt Gruppen und Sender.
- Nutze nur Senderlisten, die du schauen darfst.

## web | Web-Videos
group: sources
see: cast
> CastApps Browser findet das Video auf einer Seite und schickt es an den Fernseher.
1. **Web-Videos** tippen und die Seite öffnen, oder eine Seite aus einem anderen Browser an CastApp teilen.
2. Das Video auf der Seite starten, dann **Video streamen** tippen.
- Mehrere aufgelistet? Probier das mit „Stream (HLS)“.

## anibox | CastApp mit AniBox nutzen
group: tv
see: castapptv, subs
> AniBox führt deine Bibliothek; CastApp TV auf der Shield spielt, was AniBox schickt. AniBox braucht CastApp auf dem Handy nicht.
1. AniBox am PC: **Play on TV** und CastApp TV wählen.
2. AniBox auf dem Handy streamt selbst (**Am TV** bei einer Serie). Ist CastApp installiert, gibt es zusätzlich **Über CastApp**; dann kann die TV-Leiste von AniBox weiter pausieren, springen, weiterschalten und stoppen.
3. Was du schaust, zählt in AniBox; es markiert Folgen selbst als gesehen.
- AniBox wählt Ton- und Untertitelspur für CastApp TV und wandelt Ton um, den der Fernseher nicht kann.
- AniBox hat seine eigene Hilfe, im Reiter Hilfe.

## notfound | Der Fernseher wird nicht gefunden
group: fix
see: debug, castapptv
> Meist liegt es am Netz: dasselbe WLAN, kein Gastnetz, und der Fernseher ist an.
1. Auf dem Hauptbildschirm **Streamen an** → **Netzwerk scannen**.
2. Immer noch nicht: **Per IP hinzufügen** (der Fernseher zeigt sie unter Einstellungen → Netzwerk).
3. **Einstellungen → Hilfe & Support → Warum finde ich meinen Fernseher nicht?** prüft das Netz und erklärt.
- Lautsprecher: auf **Audio** umschalten.
- CastApp TV: CastApp auf dem Fernseher einmal öffnen.
- Manche Router trennen 2,4 GHz und 5 GHz, oder Kabel und WLAN.

## noplay | Ein Video spielt nicht oder ruckelt
group: fix
see: castingcard, debug
> Meist liegt es am Format oder am WLAN; eine Einstellung hilft fast immer.
1. Eine Datei spielt nicht: Einstellungen → **Videos umwandeln, die der Fernseher nicht abspielen kann** → Immer.
2. Der Fernseher lädt und zeigt nichts: Einstellungen → **Streammodus** → Kompatibel (HLS).
3. Ruckelndes Bild: eine niedrigere **Qualität**, oder näher an den Router.
4. Lippen und Ton passen nicht: Einstellungen → **Tonsynchronisation**.
- Bild kaputt mit HEVC: in den Einstellungen den Video-Codec auf **H.264** stellen.
- Kein Ton auf einem Chromecast bei Dolby-Ton (AC-3, E-AC-3): CastApp wandelt diesen Ton beim Abspielen von selbst in AAC um, auch bei Web-Links und mit eigenem Decoder auf Handys ohne einen. Nicht, wenn **Videos umwandeln, die der Fernseher nicht abspielen kann** auf Nie steht.

## debug | Handy testen und Fehlerprotokoll senden
group: fix
see: notfound, noplay
> Zwei Knöpfe zeigen, was schiefgeht; es wird nichts geschickt, außer du schickst es.
1. **Einstellungen → Hilfe & Support → Dieses Handy testen**: prüft Encoder, Aufnahme, Benachrichtigungen, Netz und mehr, in einfachen Worten.
2. **Fehlerprotokoll senden**: **Teilen …**, **Als Datei speichern …** oder **Kurzfassung kopieren**.
- **Nach Updates suchen** (ganz oben unter Hilfe & Support, oder auf die Version unter Über die App tippen) sucht eine neue Version. Ein gefundenes Update bleibt auf dem Startbildschirm, bis es installiert ist.
- **Updates von selbst installieren** (standardmäßig an): Alle paar Stunden lädt CastApp im WLAN oder per Kabel eine neue Version und installiert sie, während du es nicht benutzt. Ab Android 12 fragt Android nichts (nur einmal beim ersten Update nach der Umstellung); ältere Android-Versionen fragen einmal beim nächsten Öffnen von CastApp.
