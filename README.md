<div align="center">

<img src="banner.jpg" alt="TUNE 13: the app icon and wordmark, the player showing the released single, and the Lossless chip">

# اللحن ١٣

**Al-Lahn 13** · TUNE-13

A music player for YouTube Music, with the calm of Apple Music: lossless when the source has it, gapless always, and a queue that keeps its place.

**Designed, built and released by Khaled Hassan.**

<img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin">
<img src="https://img.shields.io/badge/Jetpack_Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
<img src="https://img.shields.io/badge/Android_8+-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8 and up">
<img src="https://img.shields.io/badge/Go-00ADD8?style=for-the-badge&logo=go&logoColor=white" alt="Go">
<img src="https://img.shields.io/badge/TypeScript-3178C6?style=for-the-badge&logo=typescript&logoColor=white" alt="TypeScript">
<img src="https://img.shields.io/badge/C++-00599C?style=for-the-badge&logo=cplusplus&logoColor=white" alt="C++">
<img src="https://img.shields.io/badge/GPLv3-A42E2B?style=for-the-badge&logo=gnu&logoColor=white" alt="GPLv3">

[Download](#download) · [Screens](#screens) · [Architecture](#architecture) · [Build](#build-from-source) · [Issues](https://github.com/Khaledhassan12/TUNE-13/issues)

</div>

## Contents

[What it is](#what-it-is) · [Screens](#screens) · [Tech stack](#tech-stack) · [Architecture](#architecture) · [Project structure](#project-structure) · [What you can do](#what-you-can-do) · [Languages](#languages) · [Where it runs](#where-it-runs) · [Download](#download) · [Build](#build-from-source) · [Privacy](#privacy) · [Author](#author) · [Licence](#licence)

## What it is

- **Your music, from more than one place.** YouTube Music, plus JioSaavn, files on your phone, a folder on your network over SMB or WebDAV, and modules you add yourself.
- **Lossless when the source has it.** Hi-res module sources with YouTube as the fallback, bit-perfect USB output to a DAC, DSD, and a chain you shape: equalizer, loudness, crossfade, spatial audio.
- **Gapless, and no gap in a party either.** Listen Together puts up to five phones on the same second of the same song.
- **Automix.** It reads the end of one track and the start of the next - beats, tempo, vocals - and mixes them natively, without re-encoding.
- **Everywhere you listen.** Phone, Android TV, Wear OS, a desktop app for Windows, macOS and Linux, and a web player with a browser extension.
- **Books, and the podcasts you bring.** LibriVox's public-domain audiobooks, plus any podcast or audiobook feed you paste in by its address - read and previewed before you subscribe, with what you have not heard counted.
- **21 languages**, Arabic among them, where the app is called اللحن ١٣.
- **Nothing of yours leaves the phone.** No analytics, no account of ours, no cloud library. The only requests are the ones a song needs.

## Screens

<img src="https://github.com/user-attachments/assets/e307fe50-e3e8-4ffc-a86e-3a2428579128" width="200" alt="The player: canvas artwork, word-synced lyrics, and the controls">
<img src="https://github.com/user-attachments/assets/e173c7fe-5e90-4d5a-af49-f314127ec5ff" width="200" alt="An album: artwork, play, and its singles">

<sub><b>The player</b>: the artwork moves, the lyrics follow the voice, and the whole screen takes its colour from the cover. <b>The album</b>: its singles, and the artist's own art.</sub>

## Tech stack

**Languages**<br>
<img src="https://img.shields.io/badge/-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
<img src="https://img.shields.io/badge/-TypeScript-3178C6?style=flat-square&logo=typescript&logoColor=white" alt="TypeScript">
<img src="https://img.shields.io/badge/-C++-00599C?style=flat-square&logo=cplusplus&logoColor=white" alt="C++">
<img src="https://img.shields.io/badge/-Go-00ADD8?style=flat-square&logo=go&logoColor=white" alt="Go">
<img src="https://img.shields.io/badge/-Python-3776AB?style=flat-square&logo=python&logoColor=white" alt="Python">
<img src="https://img.shields.io/badge/-Shell-4EAA25?style=flat-square&logo=gnubash&logoColor=white" alt="Shell">

**The app**<br>
<img src="https://img.shields.io/badge/-Kotlin_Multiplatform-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin Multiplatform">
<img src="https://img.shields.io/badge/-Compose_Multiplatform-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Compose Multiplatform">
<img src="https://img.shields.io/badge/-Material_3-757575?style=flat-square&logo=materialdesign&logoColor=white" alt="Material 3">
<img src="https://img.shields.io/badge/-Media3-FF6D00?style=flat-square&logo=exoplayer&logoColor=white" alt="Media3">
<img src="https://img.shields.io/badge/-ONNX_Runtime-005CED?style=flat-square&logo=onnx&logoColor=white" alt="ONNX Runtime">
<img src="https://img.shields.io/badge/-FFmpeg-007808?style=flat-square&logo=ffmpeg&logoColor=white" alt="FFmpeg">

**The web and the desktop**<br>
<img src="https://img.shields.io/badge/-React_19-61DAFB?style=flat-square&logo=react&logoColor=black" alt="React">
<img src="https://img.shields.io/badge/-Tailwind_CSS-06B6D4?style=flat-square&logo=tailwindcss&logoColor=white" alt="Tailwind CSS">
<img src="https://img.shields.io/badge/-Electron-47848F?style=flat-square&logo=electron&logoColor=white" alt="Electron">

**Build and ship**<br>
<img src="https://img.shields.io/badge/-Gradle-02303A?style=flat-square&logo=gradle&logoColor=white" alt="Gradle">
<img src="https://img.shields.io/badge/-CMake-064F8C?style=flat-square&logo=cmake&logoColor=white" alt="CMake">
<img src="https://img.shields.io/badge/-GitHub_Actions-2088FF?style=flat-square&logo=githubactions&logoColor=white" alt="GitHub Actions">
<img src="https://img.shields.io/badge/-Git-F05032?style=flat-square&logo=git&logoColor=white" alt="Git">

## Architecture

### One core, five places to listen

The player's rules - a queue, a party, a download, a transition - live once, in Kotlin Multiplatform, and each app draws them its own way.

```mermaid
flowchart TB
    core["shared + sharedUi<br/>one Kotlin core"]
    core --> phone["Phone<br/>Android 8 and up"]
    core --> tv["Android TV"]
    core --> watch["Wear OS"]
    core --> desktop["Desktop<br/>Windows, macOS, Linux"]
    web["Web player<br/>React"]
    phone -. "party" .-> party["Listen Together<br/>Go server"]
    desktop -. "party" .-> party
    web -. "party" .-> party
```

### How a track gets to your ears

```mermaid
flowchart TB
    tap["You press play"] --> resolve["Find the track<br/>YouTube · JioSaavn · module"]
    resolve --> lock["Choose one copy<br/>and keep it for that track"]
    lock --> decode["Decode<br/>Opus · AAC · FLAC · DSD"]
    decode --> dsp["Shape it<br/>equalizer · loudness · crossfade"]
    dsp --> out["Send it out<br/>USB DAC · Bluetooth · speaker"]
```

The copy is chosen once and held for the whole track. Without that, a track that started on YouTube could finish its buffer on a module's file, and the player would be handed the middle of one container where it expected the rest of another - the `EOFException` that this rule exists to prevent.

A feed you added is the same path with one more source behind it: its episodes are queued as ordinary tracks pinned to the feeds source, which answers with the address the feed published, so the player, the queue, the notification and the watch never learn where the audio came from.

### Listen Together

Nothing is synchronised by shouting "play now". Each phone keeps its own offset from the server's clock, and the server only ever says where the music was and when.

```mermaid
flowchart TB
    ping["Each phone pings<br/>and keeps its clock offset"]
    state["The party's state:<br/>a position, and the server time<br/>it was true at"]
    calc["The phone works out<br/>where the song should be now"]
    lead["Play and seek land<br/>a third of a second ahead"]
    ping --> state --> calc --> lead
```

A frame that arrives late carries an older anchor, so it still lands the phone in exactly the right place. The offset is measured from the sample with the shortest round trip, and the server's clock never jumps.

### Automix

```mermaid
flowchart TB
    end1["A track nears its end"] --> read["Read the end of it<br/>and the start of the next"]
    read --> plan["Plan the mix<br/>where, and how long"]
    plan --> render["Render it in C++<br/>no re-encode"]
    render --> next["The next track is already<br/>in the right place"]
```

Beats come from an ONNX model, vocals from an open-unmix mask, and only the head and tail of each track are ever analysed - the part a transition reads.

### The luck card

Home carries one card that is not a shelf: a draw, and a ceremony behind it. What lands is one of five celebrations, chosen by the day and by the song's genre, so the same listener does not see the same show twice running and a ballad does not celebrate the way a metal track does. The day moves round the five by a stride that shares no factor with them, so consecutive days cannot land on the same one.

The pieces are [Konfetti](https://github.com/DanielMartinus/Konfetti) (ISC licence), a Compose confetti library, rather than our own particle maths. A burst is not the hard part; the fall is. Ours dropped every piece into the half of the card the words sit in within about a second, where they were skipped, so the celebration was over almost before it started and the pieces ended on a straight line. The library gives each piece drag, a real fade, and bounds that keep it on screen, and it honours the system's animations-off setting without being asked. What is ours is the mood: the five palettes, the ring that opens out from behind the card, the pour itself, and the day and genre that choose between them.

### Downloads

```mermaid
flowchart TB
    pick["Pick a quality"] --> seg["Fetch in bounded ranges<br/>much faster than one long read"]
    seg --> tag["Tag the file<br/>cover, title, lyrics"]
    tag --> store["Library and playlists<br/>know about it"]
    store --> offline["It plays with no network"]
```

## Project structure

```text
TUNE-13/
├── app/        the phone app
│   └── …/tune13/
│       ├── playback/  player, DSP, cast
│       ├── data/      sources, lyrics,
│       │              party, backup
│       ├── download/  offline files
│       └── ui/        screens, theme
├── tv/         Android TV
├── wearos/     the watch app
├── shared/     the Kotlin core
├── sharedUi/   shared Compose UI
├── native/     C++ DSP and models
├── backend/    Go party server
├── web/        player, extension,
│               desktop app
├── docs/       design notes
└── .github/    CI, builds, releases
```

## What you can do

| | |
| --- | --- |
| **Play from anywhere** | YouTube Music, JioSaavn, files on the phone, a folder over SMB or WebDAV, and JS modules you add with an index URL. Each source is switched on and off on its own, with a health check. |
| **Lossless, and bit-perfect** | Hi-res module sources, with YouTube as the fallback when one fails. USB output that hands the DAC the exact bits, DSD files decoded natively, and Bluetooth that tells you what the phone did to the sound. |
| **Shape the sound** | An equalizer you draw yourself or pick from presets, loudness levelling, crossfade, and spatial audio - and playback speed, skip-silence and a sleep timer beside them. |
| **Automix** | Reads beats, tempo and vocals, then mixes one track into the next in C++, with the mix drawn as a waveform you can watch. |
| **Karaoke** | A mic in the lyrics pulls a song apart on your phone and lets you turn the vocals, drums, bass and instruments up or down. A slower phone gets the vocals on their own. |
| **Listen Together** | A six-character code puts up to five phones in one party: anyone can control the music, and everyone hears the same second. |
| **Lyrics that follow the voice** | Word-synced lyrics from several providers, a full-screen view, and a translation button that keeps the original timing, scroll and highlighting. |
| **Canvas artwork** | The cover moves behind the player, and the whole screen takes its colour from it. |
| **A player on your lock screen** | The song, its cover and its controls sit over your phone's own lock screen, so your PIN, pattern and fingerprint still guard the phone. Two round buttons under the player open the flashlight, or the app. |
| **Yours offline** | Downloads in DASH or HLS, tagged with cover, title and lyrics - MP4, WebM and FLAC alike - with playlist sync and a worker that finishes what a dead connection started. |
| **Playback that stops stuttering** | Smart buffering keeps the track you are playing on the phone as it plays, so a dropped connection does not stop the song. It costs extra storage and data, and it is a switch you can turn off. |
| **Your library, kept** | Backup to your own Google Drive, a local history, and stats about what you actually listen to. |
| **Your library, as a page** | Liked songs, playlists and your listening history from your Google account, with search, filter chips and shelves you can sort. |
| **Told to the world, if you want** | Last.fm and ListenBrainz scrobbling, Discord Rich Presence, Spotify playlists and Canvas, and Google Cast to a speaker or a TV. |
| **A watch, a TV and a desktop** | The watch streams from the phone and keeps its own controls; the TV signs in with a QR code from your phone; the desktop app is the web player with the extension's work built in. |
| **The developer, in the app** | The Kha Led Hassan row in Settings opens his own screen: his photo, the ways to reach him, and a button into the player. |
| **Audiobooks, and your own feeds** | LibriVox's public-domain books, read by volunteers. Beside them, any podcast or audiobook feed you add by its address: the feed is read and previewed - cover, author, latest episodes - before you subscribe, its unheard episodes are counted on its shelf, and its episodes queue like chapters. No catalogue of podcasts ships with the app: what you add is yours, and it is searched beside the books. |
| **21 languages** | Including Arabic - on an Arabic phone the app is called اللحن ١٣ - with Android's own per-app language picker. |

## Languages

Twenty-one languages ship with the app, and the whole interface moves with them - not only the menus, but month names, numbers and the player's own text.

Arabic · Chinese (Simplified) · Chinese (Traditional) · Chinese (Hong Kong) · German · Hebrew · Hindi · Indonesian · Italian · Japanese · Korean · Polish · Portuguese · Russian · Spanish · Thai · Turkish · Vietnamese · French · English

On Android 13 and newer the language can be set for Al-Lahn 13 alone, in the phone's own settings, without changing the rest of the system.

## Where it runs

| | What you get |
| --- | --- |
| **Phone** | Android 8.0 and up. The full player: sources, Automix, downloads, parties, widgets. |
| **Tablets and foldables** | The same app on a bigger screen. |
| **Android TV** | A ten-foot player with its own now-playing screen and a QR sign-in from your phone. |
| **Wear OS** | Now playing, the queue and playback controls on the wrist, streaming from the phone. |
| **Windows, macOS, Linux** | The web player in an Electron shell, with the extension's work built in. |
| **Browser** | The web player, plus a Manifest V3 extension for Chromium and Firefox. |

## Download

The APK lives on the [latest release](https://github.com/Khaledhassan12/TUNE-13/releases/tag/release-latest):

**[TUNE-13-release.apk](https://github.com/Khaledhassan12/TUNE-13/releases/download/release-latest/TUNE-13-release.apk)**

Android will ask you to allow installing from this app the first time. The build is signed, so an update installs over the one before it and keeps your library.

After that, Settings → Updates → **Check for Updates** asks GitHub for a newer build, downloads it inside the app and hands it to Android's installer — no browser, no hunting for the release page. The app also checks once each time it starts.

## Build from source

You need JDK 17+ and the Android SDK (platform 37):

```bash
./gradlew assembleDebug     # the phone app
./gradlew test              # unit tests
```

Without an Android SDK the build skips the Android modules and builds the desktop targets only. The web player and the extension are their own project:

```bash
corepack pnpm --dir web install
corepack pnpm --dir web/app dev
```

The party server is Go, and needs nothing but Go:

```bash
cd backend && go test ./...
```

## Privacy

- **No analytics, and no account of ours.** There is nothing to sign in to but the services you already use.
- **Requests a song needs.** YouTube (or the source you picked) for the audio and the metadata, and nothing else unless you switch it on.
- **Only what you turn on.** Listen Together talks to the party server only while you are in a party. Last.fm, ListenBrainz, Discord, Spotify and Drive backup each speak only when you switch them on.
- **Your library stays on the phone**, unless you ask for the Drive backup.

## Author

**Khaled Hassan** - [@Khaledhassan12](https://github.com/Khaledhassan12) - the developer of Al-Lahn 13.

The app is his work: the design, the player, the sources, the party server, the watch and TV apps, the web player and the desktop app. Ideas, bug reports and questions are welcome in [Issues](https://github.com/Khaledhassan12/TUNE-13/issues).

## Licence

GPL-3.0. See [LICENSE](LICENSE) for the full text.

Al-Lahn 13 is a derivative of an earlier open-source music client. The GNU GPL keeps the original authors' copyright notices in the source files, where they remain; the licence text itself is unchanged. Third-party components keep their own terms.
