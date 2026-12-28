# TUNE 13 — audit findings (ISSUES.md)

Assembled from the four audit slices, merged by severity across all of them. Each entry keeps the text, evidence and file:line references of the slice that produced it; the `Source` line says which slice it came from. Duplicates are collapsed into one entry that names every slice that reported it. Nothing here was added by the assembler beyond the summary table and the notes marked "Assembler note".

Labels: **VERIFIED** = the slice ran something and has its output; **STATIC-ONLY** = the code or a published policy page was read; **NOT-TESTED** = needs a device or emulator run to settle.

Findings: 37.

Note on labels: slice 3 (crashes, data loss and permissions) labels every finding STATIC-ONLY - it ran with no Android SDK and no device attached, so nothing in it was executed.

## Summary

| id | severity | area | label | one-line cause |
|---|---|---|---|---|
| POL-01 | critical | Release / policy | STATIC-ONLY | the download path pulls the resolved YouTube CDN stream to disk and tags it as a local audio file. YouTube's terms allow no downloading except as the... |
| POL-02 | critical | Release / policy | STATIC-ONLY | PoToken and the client rotation exist to prove to YouTube that a real first-party client is playing. |
| F1 | high | Crashes / data / permissions | STATIC-ONLY | The in-app JSON backup deliberately refuses to carry the download record and the pending-download journal: `AppSettings.DEVICE_LOCAL` lists... |
| F2 | high | Crashes / data / permissions | STATIC-ONLY | Exported downloads are recorded as `content://media/external/audio/media/<id>` (`DownloadStore.begin`, `DownloadStore.kt:402-430`). |
| POL-03 | high | Release / policy | VERIFIED | the app downloads a release APK from GitHub and hands it to the system installer. Play forbids an app distributed via Play from updating itself by any route... |
| POL-04 | high | Release / policy | VERIFIED | the app handles account cookies (YouTube Music, Spotify, Discord sign-in), a microphone (song recognition), local audio files, and optional Drive backup and... |
| POL-05 | high | Release / policy | STATIC-ONLY for the repo state | from 30 Sep 2026, installs on certified devices in Indonesia, Singapore and Thailand check that the app's package name and signing key belong to a verified... |
| F3 | medium | Crashes / data / permissions | STATIC-ONLY | `Downloads.record()` writes `KEY_SAVED` and `KEY_SAVED_METADATA` with `apply()`, which is asynchronous and is lost if the process dies before the write lands. |
| F4 | medium | Crashes / data / permissions | STATIC-ONLY | `DownloadService` is declared `android:foregroundServiceType="dataSync"` and is promoted with `FOREGROUND_SERVICE_TYPE_DATA_SYNC`... |
| F5 | medium | Crashes / data / permissions | STATIC-ONLY | `AppSettings.downloadsAllowedNow` is consulted in `enqueueNow()` and, separately, in `downloadNow()` - the batch path used by `PlaylistSync`, which... |
| F6 | medium | Crashes / data / permissions | STATIC-ONLY | The MediaStore path inserts a row with `IS_PENDING = 1` and only clears it in `commit()`; the legacy path writes `<name>.part` and renames in `commit()`. |
| F14 | medium | Crashes / data / permissions | STATIC-ONLY | With the export setting at its default, every downloaded track is written to `filesDir/downloads`, and offline HLS/DASH packages to `filesDir/offline-hls`. |
| PB-01 | medium | Playback / security | STATIC-ONLY | the flag was turned on so LAN paths can work: UPnP/DLNA discovery and control (`playback/dlna/Upnp.kt`), user-entered WebDAV servers... |
| POL-06 | medium | Release / policy | VERIFIED | two separate obligations. On Play, each declared FGS type needs a Console declaration with a description, user-impact statement and a demo video;... |
| POL-07 | medium | Release / policy | STATIC-ONLY | the User Data policy requires an in-app disclosure that describes the data and its use, immediately before the permission request, with affirmative consent;... |
| POL-08 | medium | Release / policy | STATIC-ONLY | the app is GPL-3, so source availability is satisfied by the public repo, but the licence texts and attribution for the bundled libraries are not shipped in... |
| POL-09 | medium | Release / policy | STATIC-ONLY | Google's terms forbid accessing Google services by means other than the interfaces Google provides; the same pattern applies to Spotify and Discord. |
| T13-A1-01 | medium | Lifecycle / UI / leaks | STATIC-ONLY | `Service.onCreate` is a main-thread callback. `onCreate` calls `restoreBoundedQueueOrLast`, which calls `BoundedContextPersistence.load()` and... |
| T13-A1-02 | medium | Lifecycle / UI / leaks | STATIC-ONLY | `Application.onCreate` runs on the main thread, and the class starts three worker threads (`startup-init`, `startup-stores`, `startup-records`) and then... |
| F7 | low | Crashes / data / permissions | STATIC-ONLY | `Downloads.init()` runs on its own thread from `Tune13Application.onCreate` (`Tune13Application.kt:233-239`), and only when a journal was restored does it... |
| F8 | low | Crashes / data / permissions | STATIC-ONLY | When the record cannot be decoded, the app correctly refuses to sweep (`reclaimAllowed` false) and keeps a copy of the raw value in... |
| F9 | low | Crashes / data / permissions | STATIC-ONLY | `meteredConnection` is a `MutableStateFlow<Boolean?>(null)` and `downloadsAllowedNow` is `!wifiOnlyDownloads \|\| meteredConnection != true`. |
| F10 | low | Crashes / data / permissions | STATIC-ONLY | Below API 29 an exported download needs `WRITE_EXTERNAL_STORAGE`, which only a window can request. `PlaylistSync` checks that and returns without fetching,... |
| F11 | low | Crashes / data / permissions | STATIC-ONLY | The app declares the restricted permission and launches `Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` with a package uri, which puts the system's... |
| F12 | low | Crashes / data / permissions | STATIC-ONLY | `enqueueNow` wraps `ContextCompat.startForegroundService` in `runCatching` and turns a refusal into a failed row - correct, and the case that actually... |
| F13 | low | Crashes / data / permissions | STATIC-ONLY | `restoreProjection` builds `usedIds` with `.mapTo(HashSet()) { it.song.queueEntryId!! }`. |
| PB-02 | low | Playback / security | VERIFIED | these are copied client constants: the InnerTube web key and BotGuard request key from YouTube's web client, and the token Tidal's public embed player ships. |
| PB-03 | low | Playback / security | VERIFIED | Last.fm's API has no public-client flow, so the secret has to be used by the client and therefore has to be in the APK. |
| PB-04 | low | Playback / security | STATIC-ONLY | an invite may name its own server, so that self-hosted parties work. The value is parsed out of a `tune13://party/...?server=` link or an NDEF tag, neither... |
| PB-05 | low | Playback / security | STATIC-ONLY | the lock-screen player is an Activity started by the playback service when the screen goes off, and Android 10+ only allows a background activity start to... |
| PB-06 | low | Playback / security | NOT-TESTED | the app runs two ExoPlayers (crossfade, standby, version swap) and deliberately gives audio focus and the noisy handler to only one of them at a time,... |
| POL-10 | low | Release / policy | STATIC-ONLY | the app's own name is fine, but naming a third-party service in a way that suggests an official client invites a trademark complaint, and a leftover... |
| T13-A1-03 | low | Lifecycle / UI / leaks | STATIC-ONLY | the genres chart is built with `onClick = {}` while the songs, artists and albums charts directly above it all pass real handlers. |
| T13-A1-04 | low | Lifecycle / UI / leaks | STATIC-ONLY | the observer is registered in the constructor and there is no `unregisterContentObserver` anywhere in the tree for it (grep: 3 `addObserver`-family... |
| T13-A1-05 | low | Lifecycle / UI / leaks | STATIC-ONLY | same shape as T13-A1-04 but on `AudioManager`: registration in `init`, no `unregisterAudioDeviceCallback` in the file (grep shows the only unregisters in... |
| T13-A1-06 | low | Lifecycle / UI / leaks | STATIC-ONLY | `record` serialises the complete download record, not just the changed entry, and `PlayerConnection.kt:859` sits in the player-state path that the UI reads. |
| POL-11 | none | Release / policy | VERIFIED | Two requirements already pass, with evidence |

---

## Findings, severity order

## P0 - the dev debug build could not start at all

**Severity:** critical. **Label:** VERIFIED (found by the runtime pass, not by reading code).

**Cause:** `AppIcon` builds each launcher alias's class name from the
`applicationId` rather than the `namespace`. On the dev flavor the two differ
(`khaled.hassan.tune13.dev` against `khaled.hassan.tune13`), so every alias name
pointed at a class that does not exist and the process died before the first
frame.

**Evidence** (`api-30/logcat-crash-buffer.txt` on `audit/runtime-results`,
emulator API 30, dev debug APK):

```
FATAL EXCEPTION: main
Process: khaled.hassan.tune13.dev, PID: 3418
java.lang.RuntimeException: Unable to create application khaled.hassan.tune13.Tune13Application: java.lang.IllegalArgumentException: Component class khaled.hassan.tune13.dev.LauncherMonochrome does not exist in khaled.hassan.tune13.dev
Caused by: java.lang.IllegalArgumentException: Component class khaled.hassan.tune13.dev.LauncherMonochrome does not exist in khaled.hassan.tune13.dev
```

**Blast radius:** dev-only. In a prod build the `applicationId` equals the
namespace, so the release APK is unaffected and the build Khaled runs is fine.
The cost is that the dev debug APK `debug-apk.yml` produces has been unable to
open for anyone who installed it.

**Fixed by:** commit 31, one construction for every launcher alias, with
`AppIconAliasTest` to keep it that way.

### POL-01 — The app downloads YouTube audio, which YouTube's terms forbid and Play names as an IP violation

*Source: slice 1 — release readiness and policy · area: Release / policy*

- **Severity:** critical
- **Label:** STATIC-ONLY (code read); requirement text VERIFIED (pages fetched)
- **Where:** `app/src/main/java/khaled/hassan/tune13/download/` (whole package: `Downloader.kt`, `Downloads.kt`, `DownloadSession.kt`, `OfflineDash.kt`, `OfflineHls.kt`), `Downloader.kt:145` ("Fetch all of [url] into [sink], for a stream that isn't googlevideo's"), `README.md:183` ("Downloads in DASH or HLS, tagged with cover, title and lyrics").
- **Cause:** the download path pulls the resolved YouTube CDN stream to disk and tags it as a local audio file. YouTube's terms allow no downloading except as the Service permits (https://www.youtube.com/t/terms, Permissions and Restrictions 1). Play's IP policy lists exactly this shape as a violation: "Streaming apps that allow users to download a local copy of copyrighted content without authorization" (https://support.google.com/googleplay/android-developer/answer/9888072).
- **How to reproduce:** install 1.18.15, search any commercial track, use the download action, then read the file from the Music folder. The bytes come from `googlevideo` hosts (Downloader.kt:145).
- **Fix:** remove the YouTube download path. Downloads can stay for content that is licensed for it (LibriVox, user-added podcast feeds, local files). There is no wording, branding or gating change that makes downloading YouTube audio compliant, so this is a feature decision, not a copy fix. This is the single biggest blocker to ever publishing on Play.

### POL-02 — Proof-of-origin token minting and the InnerTube client walk circumvent YouTube's technical controls

*Source: slice 1 — release readiness and policy · area: Release / policy*

- **Severity:** critical
- **Label:** STATIC-ONLY
- **Where:** `app/src/main/java/khaled/hassan/tune13/data/innertube/AndroidStreamHooks.kt:57-71` ("BotGuard PoTokens minted in a hidden WebView; what WEB_REMIX needs for age-restricted tracks"), `data/innertube/potoken/PoTokenWebView.kt` (whole class), plus the undocumented InnerTube client walk in `data/innertube/`.
- **Cause:** PoToken and the client rotation exist to prove to YouTube that a real first-party client is playing. Minting them from a hidden WebView inside a third-party app is circumvention of a feature that restricts use (ToS 2), and the InnerTube calls are access by means other than the public interfaces, at machine scale (ToS 3). No official Google API is involved: `grep` for `googleapis.com/youtube/v3` in `app/src/main/java` returns nothing.
- **How to reproduce:** cold-start, play an age-restricted or bot-checked track; `AndroidStreamHooks` mints a PoToken and the resolve succeeds where an unauthenticated request would be rejected.
- **Fix:** remove PoToken minting and the client walk. Be plain about the consequence: the official YouTube Data API v3 does not provide playable streams, so once both are removed the app cannot play YouTube audio at all. The real choice is (a) drop YouTube as a source, or (b) keep the app off Google Play and accept that it operates against YouTube's terms, with the takedown and account risk that carries. Nothing in between is compliant.

### F1 — Google auto-backup and device transfer carry the download journal and the saved-file record

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

> Assembler note: F1 and F2 are the same fix area (a restored download record being trusted on a new phone). Kept as two entries as the slice reported them; fix them together.

**Where:** `res/xml/backup_rules.xml` (whole file), `res/xml/data_extraction_rules.xml` (whole file), `java/khaled/hassan/tune13/download/Downloads.kt:199-212`, `java/khaled/hassan/tune13/data/settings/AppSettings.kt:3086-3093`.

**Cause.** The in-app JSON backup deliberately refuses to carry the download record and the pending-download journal: `AppSettings.DEVICE_LOCAL` lists `Downloads.KEY_SAVED`, `KEY_SAVED_METADATA`, `KEY_SAVED_COLLECTIONS` and `KEY_PENDING_JOBS`, and the comment above it says exactly why ("a backup taken while downloads were queued carried them, and a restore on another phone started fetching them there"). That guard only covers `AppSettings.exportPrefs()` / `importPrefs()`. The two Android platform backup rule files exclude whole SharedPreferences *files* (`tune13_auth.xml`, `tune13_sources.xml`, `tune13_drive_backup.xml`, ...) and do **not** exclude `tune13_settings.xml`, which is the file all four download keys live in. So Google cloud backup and device-to-device transfer still restore the journal and the record on a new phone.

`Downloads.init()` then restores that journal unconditionally: it decodes `KEY_PENDING_JOBS`, fills `pending`/`pendingJobs`, marks every entry `Queued`, and calls `scheduleRecovery(...)`, which enqueues the recovery worker. Nothing in that path compares the journal to this install.

**How to reproduce (to confirm, needs a device):** on phone A, queue an album and kill the app mid-queue; let Google backup run; install on phone B and restore from that backup; open the app. Expected: phone B's Downloads queue is empty. Actual (per the code): the queue reappears as "Queued" and the recovery worker starts `DownloadService`, which downloads the tracks on phone B with no tap and no Wi-Fi check.

**Fix.** Move the four download keys into their own SharedPreferences file (for example `tune13_downloads.xml`) and add `<exclude domain="sharedpref" path="tune13_downloads.xml" />` to both `full-backup-content` and each of `cloud-backup`/`device-transfer`. Independently, stamp the journal with an install id (the app already has `DriveBackup`'s `install_id`) and drop a journal whose id is not this install's, so a restored journal is discarded even if a future rule file forgets it.

---

### F2 — A restored `content://` download record is trusted, and another phone's media id can name a different file

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

> Assembler note: F1 and F2 are the same fix area (a restored download record being trusted on a new phone). Kept as two entries as the slice reported them; fix them together.

**Where:** `java/khaled/hassan/tune13/download/Downloads.kt:643-665` (`savedUri`), `Downloads.kt:667-681` (`isMissingLocalFile`), `java/khaled/hassan/tune13/download/DownloadStore.kt:301-306` (`exists`).

**Cause.** Exported downloads are recorded as `content://media/external/audio/media/<id>` (`DownloadStore.begin`, `DownloadStore.kt:402-430`). The record survives a restore (see F1). On the new phone, `<id>` is an id in *that* device's MediaStore, and ids are per-device and reused. `isMissingLocalFile()` deliberately answers only for `file://` and returns `false` for anything else, and `DownloadStore.exists()` answers a `content://` uri by opening it, which succeeds for whatever row happens to carry that id. So a restored record passes every check and the app treats a stranger's track as the download.

**How to reproduce (to confirm, needs a device):** restore a backup taken on phone A onto phone B, grant the media-read permission (the app asks for it the first time the Library tab is opened), then open Downloads. Rows whose ids collide with real rows on B show that other file's audio; the delete action in the row menu deletes that other file.

**One limit on the impact, stated so the severity is not overstated.** On Android 13+ without `READ_MEDIA_AUDIO`, opening a row the app does not own throws `SecurityException`, `exists()` swallows it and answers false, and the record is simply forgotten - the safe outcome. The wrong-file outcome needs the media permission granted (which this app does ask for, and which the Library tab keeps asking for), or a row MediaStore still treats as this package's own. So the reachable case is "restored backup plus media permission", not every restore.

**Fix.** Store a fingerprint with the record (byte size plus the MediaStore `DATE_ADDED`/`DISPLAY_NAME` it was written with, or a short hash of the first kilobyte) and verify it in `savedUri`/`getDownloadedSongs` before trusting a `content://` record; treat a mismatch as "missing" and forget it. F1's install-id stamp also closes the common case.

---

### POL-03 — In-app APK self-update breaks the Play Device and Network Abuse policy

*Source: slice 1 — release readiness and policy · area: Release / policy*

- **Severity:** high
- **Label:** VERIFIED (APK manifest read) plus STATIC-ONLY (code)
- **Where:** `data/AppUpdateChecker.kt:46-47`, `:113` (`api.github.com/repos/Khaledhassan12/TUNE-13/releases/latest`), `:506`, `:521` (`Intent.ACTION_INSTALL_PACKAGE`), `app/src/main/AndroidManifest.xml:71` (`REQUEST_INSTALL_PACKAGES`), `README.md:220`.
- **Cause:** the app downloads a release APK from GitHub and hands it to the system installer. Play forbids an app distributed via Play from updating itself by any route other than Play's, and from downloading executable code from outside Play (https://support.google.com/googleplay/android-developer/answer/9888379).
- **How to reproduce:** Settings, Updates, Check for Updates on 1.18.15; the APK lands in the app cache and the installer intent fires.
- **Fix:** if the app is ever published on Play, gate the update path to `BuildConfig`/installer source and use Play In-App Updates there, keeping the GitHub path only for the sideload build. Also note the first-use ONNX model download (`AutomixModels`) is data, not code, so it does not breach the same clause; worth a comment in the code so a reviewer does not read it as executable download.

### POL-04 — There is no privacy policy, in the app or on the web

*Source: slice 1 — release readiness and policy · area: Release / policy*

- **Severity:** high
- **Label:** VERIFIED (URL fetch, code search, repo grep)
- **Where:** `README.md:244-249` is a Privacy section in prose, not a policy. GitHub code search for "privacy policy" in the repo returns 0 hits. `https://khaledhassan12.github.io/TUNE-13/privacy` returns not-found. `grep -rn -i privacy app/src/main/java` matches only playlist privacy, nothing about a policy. No in-app policy screen or link exists.
- **Cause:** the app handles account cookies (YouTube Music, Spotify, Discord sign-in), a microphone (song recognition), local audio files, and optional Drive backup and Last.fm/ListenBrainz scrobbling, but publishes no policy. Play requires a policy link in Console and in-app (User Data policy), and Google's API Services User Data Policy requires a published policy for anything using Drive OAuth scopes.
- **How to reproduce:** open the app's Settings and About screens: no policy entry. Fetch the expected policy URL: 404.
- **Fix:** publish one policy at a stable public URL covering: who the developer is and how to contact him, the exact data list above, the third parties (YouTube/Google, Spotify, Discord, Last.fm, ListenBrainz, the party server, Drive), retention and deletion (including how to delete the Drive backup and local library), and no-analytics statement. Link it in Settings and in Play Console, then complete the Data safety form to match. The README section can be kept as a summary.

### POL-05 — Developer verification is not done, and it starts to gate sideload installs now

*Source: slice 1 — release readiness and policy · area: Release / policy*

- **Severity:** high (for the GitHub distribution channel)
- **Label:** STATIC-ONLY for the repo state; requirement VERIFIED
- **Where:** package `khaled.hassan.tune13` (`app/build.gradle.kts:89`), signed with a release keystore kept outside the repo (`keystore.properties`, `app/build.gradle.kts:10-14`). No registration evidence anywhere in the repo.
- **Cause:** from 30 Sep 2026, installs on certified devices in Indonesia, Singapore and Thailand check that the app's package name and signing key belong to a verified developer, across the participating stores; the check goes global in 2027. His users install from GitHub, not Play, and unregistered apps become uninstallable for new users in covered regions (https://support.google.com/android-developer-console/answer/16561738).
- **How to reproduce:** install the release APK on a certified device in a covered region; the install is refused once enforcement reaches that device.
- **Fix:** register in the Android Developer Console: package name `khaled.hassan.tune13` plus the release signing certificate fingerprint. A free limited-distribution account covers up to 50 devices and needs no government ID; the full account is $25. Keep the key unchanged, since re-registering a new key is a separate, slower path.

### F3 — The saved-download record is written with `apply()`, so a finished download can lose its record and later be swept

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

**Where:** `java/khaled/hassan/tune13/download/Downloads.kt:1042-1057` (`.apply()` on line 1055), `Downloads.kt:1209-1215` (`reclaimOrphanedPackages`), `DownloadStore.kt:473` (`ORPHAN_MIN_AGE_MS = 24h`).

**Cause.** `Downloads.record()` writes `KEY_SAVED` and `KEY_SAVED_METADATA` with `apply()`, which is asynchronous and is lost if the process dies before the write lands. The queue journal next to it is written with `commit()` precisely to avoid this (`persistPendingLocked`, `Downloads.kt:334-352`). The record is the only thing that says a file is wanted: a saved HLS/DASH package with no record is deleted by the startup sweep once it is a day old (`orphanedPackages`), and a plain exported file with no record is re-downloaded as `Name (2)` on the next tap because `isOwnedDownload` refuses to adopt it.

**How to reproduce (to confirm, needs a device):** finish a download, then kill the process within a few hundred milliseconds of the row turning "Downloaded" (or use `adb shell am kill` on a loop), then relaunch after 24h. The offline package is gone and the Downloads row is missing.

**Fix.** Write the record with `commit()` (the call already runs on `Dispatchers.IO`, and the queue journal proves the cost is acceptable), or write a small "record pending" marker first and clear it after a successful commit.

---

### F4 — The `dataSync` foreground service has no `onTimeout`, and the app targets 36

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

> Assembler note: F4 is the code half of the dataSync obligation (the missing onTimeout); POL-06 is the Play Console half. One fix area, two deliverables.

**Where:** `java/khaled/hassan/tune13/download/DownloadService.kt` (no `onTimeout` override anywhere in the module; `grep -rn onTimeout` finds only `QuickJsExecutor`), `AndroidManifest.xml:946-949`.

**Cause.** `DownloadService` is declared `android:foregroundServiceType="dataSync"` and is promoted with `FOREGROUND_SERVICE_TYPE_DATA_SYNC` (`DownloadService.kt:180-190`). For apps targeting API 35 or higher - this app targets 36 - all `dataSync` services together get 6 hours in any 24-hour window. When the budget runs out the system calls `Service.onTimeout(int, int)`; a service that does not call `stopSelf()` within a few seconds is killed with `RemoteServiceException`, which is a process crash, not a clean stop. A long lossless queue on a slow connection is exactly the shape that can reach the cap, and nothing in `DrainSupervisor` or `DownloadService` knows the cap exists.

**How to reproduce (to confirm, needs a device):** on a 35+ device, `adb shell device_config put activity_manager data_sync_fgs_timeout_duration 60000`, start a large queue, and leave it running. The app should crash roughly a minute in instead of stopping.

**Fix.** Override `onTimeout(startId, fgsType)` in `DownloadService`: clear the foreground state, leave the journal intact, mark the running rows as interrupted, call `stopSelf()`. On API 34+ consider a user-initiated data transfer job (`setUserInitiated(true)`) for the long-queue case, which is the platform's own answer for a download the user started.

---

### F5 — A queue restored from the journal drains without the Wi-Fi-only check

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

**Where:** `java/khaled/hassan/tune13/download/Downloads.kt:442` (the only gate), `Downloads.kt:609` (the same gate inside `downloadNow`), `Downloads.kt:199-212` (restore path), `java/khaled/hassan/tune13/download/DownloadService.kt:132-160` (`work()`).

**Cause.** `AppSettings.downloadsAllowedNow` is consulted in `enqueueNow()` and, separately, in `downloadNow()` - the batch path used by `PlaylistSync`, which re-checks it before every track. The path that drains the *service's* queue (`DownloadService.work()` -> `Downloads.run()`) never asks. Tracks restored by `init()` go straight into `pending`, so a queue enqueued on Wi-Fi resumes over mobile data after a restart, a service death (`onStopped` re-queues durable jobs) or a restored backup (F1), with "Wi-Fi only" still switched on.

**How to reproduce (to confirm, needs a device):** with "Download over Wi-Fi only" on, queue a large album on Wi-Fi, force-stop the app, switch to mobile data, reopen the app. The queue resumes.

**Fix.** Check `downloadsAllowedNow` in `Downloads.takeNext()` (or at the top of `run()`), and park the queue rather than failing the row when it is refused, so the queue resumes when the connection allows - the same behaviour `downloadNow` already implements at line 609.

---

### F6 — A download killed mid-write leaves a MediaStore pending row or a `.part` file, and nothing ever sweeps it

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

**Where:** `DownloadStore.kt:402-430` (`begin`), `DownloadStore.kt:363-383` (`commitNow`), `DownloadStore.kt:385-392` (`abort`), `Downloads.kt:1209-1215` (the only sweep, which covers `filesDir/offline-hls` only).

**Cause.** The MediaStore path inserts a row with `IS_PENDING = 1` and only clears it in `commit()`; the legacy path writes `<name>.part` and renames in `commit()`. `abort()` is the only cleanup, and it runs from `transfer`'s `catch`, which a process kill never reaches. So a kill during a transfer leaves a pending row (invisible in every player and in the app, but counted against storage) or an orphan `.part` in `Music/Tune 13` forever. `reclaimOrphanedPackages` only walks the offline-package directory, and `reclaimOrphanedArtwork` only the artwork sidecars.

**How to reproduce (to confirm, needs a device):** start a large download and `adb shell am force-stop` the app mid-transfer; repeat a few times; check `adb shell du /sdcard/Music/"Tune 13"` and the MediaStore for rows with `is_pending = 1`.

**Fix.** At startup (in the same background block as the existing reclaim), query `MediaStore.Audio.Media` for this app's rows with `IS_PENDING = 1` and `DATE_ADDED` older than a day and delete them; on API 26-28 delete `*.part` files older than a day in the download folder.

---

### F14 — Android's own backup includes the private downloads folder and the offline packages

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

**Where:** `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` (only `listening-peers/` and `listening-synced/` are excluded from `domain="file"`), `java/khaled/hassan/tune13/data/settings/AppSettings.kt:301` (`exportDownloads` defaults to **false**), `java/khaled/hassan/tune13/download/DownloadStore.kt:541-542` (`privateFile` = `filesDir/downloads`), `Downloads.kt:1211` (packages in `filesDir/offline-hls`), `MediaTagger.kt:138,204,224` (`filesDir/download-artwork`).

**Cause.** With the export setting at its default, every downloaded track is written to `filesDir/downloads`, and offline HLS/DASH packages to `filesDir/offline-hls`. Both live under `domain="file"` in the app's private storage, which Android's auto-backup and device transfer include unless excluded - and neither rule file excludes them. Cloud backup has a 25 MB per-app quota, so a handful of lossless tracks fills it; the app's backup then fails as a whole, which takes the settings and the listening record with it - the two things the backup exists for. Device transfer copies the same gigabytes over the cable.

**How to reproduce (to confirm, needs a device):** on a clean install with the default settings, download three or four lossless tracks, force a backup (`adb shell bmgr backupnow <package>`), and read the result: expect a quota failure rather than a successful backup.

**Fix.** Add `<exclude domain="file" path="downloads/" />`, `<exclude domain="file" path="offline-hls/" />` and `<exclude domain="file" path="download-artwork/" />` to both rule files, in `cloud-backup` and `device-transfer` alike. The record that names those files is already meant to stay device-local (F1), so excluding the files matches it.

---

### PB-01 — Cleartext HTTP is allowed for the entire app

*Source: slice 2 — playback and security · area: Playback / security*

- **Severity:** Medium
- **Label:** STATIC-ONLY (the manifest line itself is VERIFIED by command)
- **File:line:** `app/src/main/AndroidManifest.xml:105` (`android:usesCleartextTraffic="true"`); no `networkSecurityConfig` exists anywhere in the app (`find . -name "network_security_config*"` returns nothing).
- **Cause:** the flag was turned on so LAN paths can work: UPnP/DLNA discovery and control (`playback/dlna/Upnp.kt`), user-entered WebDAV servers (`data/webdav/WebDavConfig.kt`), RSS/feed sources, addon sources, and the Listen Together party server. A single process-wide flag is the only switch Android offers for those, so it also covers everything else.
- **Why it matters:** the flag permits plaintext HTTP to *any* host, not just the LAN ones. Any http:// URL the app follows is open to interception and modification: a feed URL, an addon URL, a WebDAV server typed by the user, a redirect from an https endpoint (OkHttp follows cross-scheme redirects), and any page the sign-in WebViews load. The in-app updater is not exposed by this (it verifies SHA-256 against GitHub's published digest, `data/AppUpdateChecker.kt:468-490`), but everything else that speaks HTTP is.
- **Evidence of drift:** the code contradicts itself. `tv/src/main/AndroidManifest.xml:78` sets the same flag to `false`, and `playback/dlna/Upnp.kt:39` still says "the app keeps `usesCleartextTraffic="false"` for" everything else. The comment describes a design the phone app no longer follows, so whichever change turned it on did not update the reasoning around it.
- **How to reproduce:** `grep -n usesCleartextTraffic app/src/main/AndroidManifest.xml` shows `true`; the same grep on `tv/` shows `false`. On a device behind a proxy, open an http:// feed URL and it loads.
- **Fix:** add `res/xml/network_security_config.xml` with `<base-config cleartextTrafficPermitted="false">` and `<domain-config cleartextTrafficPermitted="true">` entries only for hosts that genuinely need it, set `android:networkSecurityConfig="@xml/network_security_config"`, and drop `usesCleartextTraffic`. For hosts the user types (WebDAV, feeds, addons, party server) either require https, or keep the user's opt-in and let the client pass the host explicitly. Then correct the stale comment in `Upnp.kt`.

### POL-06 — Foreground service types need Play Console declarations, and downloads hit the Android 15 dataSync cap

*Source: slice 1 — release readiness and policy · area: Release / policy*

> Assembler note: POL-06's Play Console declarations and F4's missing onTimeout are one fix area - the same foreground service seen from the store side and the code side.

- **Severity:** medium
- **Label:** VERIFIED (manifest read); timeout behaviour VERIFIED from the Android 15 page
- **Where:** `app/src/main/AndroidManifest.xml:901` (`mediaPlayback`), `:949` and `:956` (`dataSync`), `:14` (`FOREGROUND_SERVICE_DATA_SYNC`).
- **Cause:** two separate obligations. On Play, each declared FGS type needs a Console declaration with a description, user-impact statement and a demo video; mediaPlayback is straightforward, dataSync for downloads is the one reviewers question. On device, targeting 36 means the 6-hour-per-24-hour `dataSync` budget applies to downloads, and the system will call `Service.onTimeout()` (https://developer.android.com/about/versions/15/behavior-changes-15).
- **How to reproduce (timeout):** start a large multi-track download, background the app, keep it running past 6 hours of accumulated dataSync time; the next start throws `ForegroundServiceStartNotAllowedException` until the app is foregrounded again.
- **Fix:** implement `Service.onTimeout()` in `DownloadService` and stop cleanly, and surface a "downloads paused, open the app to resume" state rather than crashing. On Play, prepare the declaration and video for both types.

### POL-07 — Microphone use needs a prominent disclosure before the runtime prompt

*Source: slice 1 — release readiness and policy · area: Release / policy*

- **Severity:** medium
- **Label:** STATIC-ONLY
- **Where:** `app/src/main/AndroidManifest.xml:32` (`RECORD_AUDIO`), song-recognition entry point in the home header.
- **Cause:** the User Data policy requires an in-app disclosure that describes the data and its use, immediately before the permission request, with affirmative consent; a line inside a privacy policy is not enough (https://support.google.com/googleplay/android-developer/answer/10144311).
- **How to reproduce:** tap the recognition button on a fresh install; check whether any explanation precedes the system dialog.
- **Fix:** add a one-screen disclosure ("the microphone is used for a few seconds to identify the song, nothing is recorded or kept") before requesting the permission, and keep the feature working if the user declines (manual search).

### POL-08 — Third-party licence notices are incomplete, and the SF Symbols set carries an Apple licensing question

*Source: slice 1 — release readiness and policy · area: Release / policy*

- **Severity:** medium
- **Label:** STATIC-ONLY (dependency list and notices read); library licence VERIFIED (fetched)
- **Where:** `NOTICE` covers BitChord and Melo only. Dependencies include NewPipeExtractor v0.26.3 (GPL-3.0), BouncyCastle 1.85 (MIT), ONNX Runtime AAR (MIT), conscrypt (Apache-2.0), QuickJS (MIT), and a vendored `libffmpegJNI.so` built from librempeg (`app/src/main/java/androidx/media3/decoder/ffmpeg`, `native/ffmpeg/build.sh`). The DST decoder ships `COPYING.LGPL-2.1` under `app/src/main/cpp/dsd/dst/`. `app/build.gradle.kts:375` pulls `sfsymbols-android:1.1.1`, whose own repo licence is MIT.
- **Cause:** the app is GPL-3, so source availability is satisfied by the public repo, but the licence texts and attribution for the bundled libraries are not shipped in the app or the release, and the ffmpeg configuration (LGPL vs GPL components) is not documented. Separately, that SF Symbols library redistributes Apple's SF Symbols glyph set; Apple's own SF Symbols licence limits use to apps on Apple platforms, and the library's MIT licence covers its code, not Apple's artwork.
- **How to reproduce:** open the release APK's assets and the app's About screen: no third-party notices. Check `app/build.gradle.kts:375` and the library's README for the glyph source.
- **Fix:** add `THIRD_PARTY_NOTICES` generated from the dependency set, ship it in the app, and document the exact librempeg/FFmpeg configure flags. Replace the SF Symbols set with icons drawn for the app (he already has an icon system) or confirm in writing with Apple's terms that Android use is allowed. I would not ship the SF Symbols set on Play as it stands.

### POL-09 — Signing in to YouTube Music, Spotify and Discord through a WebView uses interfaces those services do not provide

*Source: slice 1 — release readiness and policy · area: Release / policy*

- **Severity:** medium
- **Label:** STATIC-ONLY
- **Where:** `auth/YtMusicLoginScreen.kt`, `auth/SpotifyLoginScreen.kt`, `auth/DiscordLoginScreen.kt`, `auth/WebSession.kt`, `auth/EncryptedPrefs.kt`.
- **Cause:** Google's terms forbid accessing Google services by means other than the interfaces Google provides; the same pattern applies to Spotify and Discord. It also puts the user's own account at risk, which is worse than the app's risk.
- **How to reproduce:** sign in to YouTube Music inside the app, then look for the session cookie being replayed by the app's own HTTP client.
- **Fix:** remove the in-app credential capture for services without an official OAuth path for this use. If the YouTube source stays (see POL-02), it should run unauthenticated only, and the app should say so.

### T13-A1-01 — PlaybackService restores the queue with synchronous disk reads on the service main thread

*Source: slice 4 — lifecycle, UI wiring, leaks and threading · area: Lifecycle / UI / leaks*

- **Severity:** medium
- **Label:** STATIC-ONLY
- **File:line:** `app/src/main/java/khaled/hassan/tune13/playback/PlaybackService.kt:2352` (`restoreBoundedQueueOrLast(exoPlayer)` inside `onCreate`, which starts at `PlaybackService.kt:1763`) → `PlaybackService.kt:7820-7825` → `BoundedContextPersistence.kt:132-145` and `LastPlayed.kt:88-105`
- **Cause:** `Service.onCreate` is a main-thread callback. `onCreate` calls `restoreBoundedQueueOrLast`, which calls `BoundedContextPersistence.load()` and `LastPlayed.load()`. Both are `SharedPreferences` reads of a JSON blob whose size grows with the queue (the code's own comment at `BoundedContextPersistence.kt:650` notes the record was raised past a 4 MiB cutoff), followed by a `kotlinx.serialization` decode, and then `player.setMediaItems(...)` with every restored entry. All of it runs before the service returns from `onCreate`. The same `onCreate` also builds two ExoPlayers, the audio-effect chain and roughly a dozen `scope.launch` collectors, so the main thread is already busy.
- **How to reproduce:** cold-start playback on a device whose saved queue is at the upper bound of the bounded window (the queue snapshot is written on every stop, so any heavy user has one). Watch `PlaybackService` main-thread time in a Perfetto/Studio method trace from service start to first frame of audio; the `SharedPreferencesImpl.getString` + decode + `setMediaItems` block is visible there. On slow storage (eMMC, full device) this is the longest single main-thread block in the service start path.
- **Fix I propose:** keep the restore off the main thread. In `onCreate`, `scope.launch(Dispatchers.IO)` the `load()` calls, return the decoded `State`/`Snapshot` to the main thread, and only then call `restoreBoundedQueue` / `restoreLastQueue` and `setMediaItems`. Guard the window where a user-initiated play arrives before the restore lands: the existing `persistedQueueStart` bookkeeping already distinguishes a restored queue from a fresh one, so the late-restore path can simply be skipped if `player.mediaItemCount != 0` by the time the IO hop returns.

---

### T13-A1-02 — Application.onCreate blocks the main thread on three thread joins before the first frame

*Source: slice 4 — lifecycle, UI wiring, leaks and threading · area: Lifecycle / UI / leaks*

- **Severity:** medium
- **Label:** STATIC-ONLY
- **File:line:** `app/src/main/java/khaled/hassan/tune13/Tune13Application.kt:286` (`recordInit.join()`), `:287` (`storesInit.join()`), `:305` (`backgroundInit.join()`)
- **Cause:** `Application.onCreate` runs on the main thread, and the class starts three worker threads (`startup-init`, `startup-stores`, `startup-records`) and then joins all three before returning. The joins are deliberate and documented (nothing after start-up may see a store half-open), but the effect is that process start cannot reach the first frame until the slowest of: the encrypted `SourceRegistry` store, `AppSettings`, `AuthStore`'s keystore use, the eight preference files, three download JSON blobs, and `FeedStore`/`CanvasCache`/`InnerTubeX` initialisation. On a first launch the keystore master key is created inside that window. On a low-end device or a full disk this is a multi-second, main-thread, no-input-yet block: the black screen the 1.18.12 incident was made of, in the slow direction rather than the crash direction.
- **How to reproduce:** install fresh on a slow device (or clear app data), start the app cold with `adb shell am start -W`, and compare `TotalTime` against a warm start; then trace `Application.onCreate` in a method trace to see the three `Thread.join` frames. Nothing was measured here: NOT-TESTED.
- **Fix I propose:** do not join on the main thread. Keep the dependency order (auth store, then settings, then stores) inside one background coroutine, and let the UI show a start-up state until it completes; anything that needs a store before that point is already reading a `StateFlow` and can read an empty one for a frame. If the joins must stay for this release, at minimum join with a timeout and log which store exceeded it, so a slow device degrades into a late store rather than a frozen launch.

---

### F7 — `enqueue` racing `Downloads.init()` can drop a just-queued download

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

**Where:** `Downloads.kt:194-215` (`init`), `Downloads.kt:334-336` (`persistPendingLocked` returns early before `prefs` exists), `Downloads.kt:435-460` (`enqueueNow`).

**Cause.** `Downloads.init()` runs on its own thread from `Tune13Application.onCreate` (`Tune13Application.kt:233-239`), and only when a journal was restored does it take `lock` and call `pending.clear()` / `pendingJobs.clear()` before re-adding the restored jobs. A tap that lands in that window has already added its job to both maps; the clear removes it. `persistPendingLocked()` also returns without writing while `prefs` is uninitialised, so the job is not in the journal either. The result is a row stuck on "Queued" with nothing queued and nothing to recover.

**How to reproduce (to confirm, needs a device):** cold-start with a restored journal and tap Download from a deep link immediately; the narrow window makes this hard to hit by hand and it is the kind of thing only a race test settles.

**Fix.** Restore into local maps and merge under the lock instead of clearing first (`pending.putAll` only for ids not already present), and have `enqueueNow` wait for initialisation (a `CountDownLatch` or `initComplete` flow) before persisting.

---

### F8 — An unreadable download record disables the sweep forever and tells nobody

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

**Where:** `Downloads.kt:222-251` (`loadRecords`), `Downloads.kt:253-267` (`readSavedRecord`), `Downloads.kt:269-278` (`preserveUnreadableRecord`), `Downloads.kt:280-296` (`reclaimAllowed`).

**Cause.** When the record cannot be decoded, the app correctly refuses to sweep (`reclaimAllowed` false) and keeps a copy of the raw value in `files/unreadable-download-record`. But the marker file is never cleared and there is no user-visible message, so for the life of the install: the Downloads page shows nothing, the files stay on disk unreferenced, and the sweep never runs again (orphaned packages accumulate). The behaviour protects data, which is right; what is missing is any way out.

**How to reproduce (to confirm, needs a device):** corrupt `downloaded_tracks` in `tune13_settings.xml` (or restore a record from a build with an incompatible serializer), relaunch, then look at Downloads and at the app's storage growth over time. Note that the marker file itself sits in `filesDir` and is carried by auto-backup too, so a restored backup can start a new phone with the sweep already disabled.

**Fix.** Surface it: a one-line banner on the Downloads page ("Your download list couldn't be read; the files are still on the device") with a "start a new list" action that clears the marker after confirming with the user. Log it once at `w` level (it already does) and add a test that the marker only suppresses the sweep, never the rest of the download feature.

---

### F9 — An unknown metered state passes the Wi-Fi-only gate

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

**Where:** `java/khaled/hassan/tune13/data/settings/AppSettings.kt:1195-1201`, `AppSettings.kt:326`, `AppSettings.kt:1691`.

**Cause.** `meteredConnection` is a `MutableStateFlow<Boolean?>(null)` and `downloadsAllowedNow` is `!wifiOnlyDownloads || meteredConnection != true`. The comment says null means "no active network" and is deliberately allowed through. But null is also the value before the connectivity callback has reported (`AppSettings.kt:1691` fills it), which is the first moments after process start - exactly when a restored queue (F5) or a tapped download can start. On a phone that boots onto mobile data, a download in that window goes over the metered connection with "Wi-Fi only" on.

**Fix.** Treat null as "not known to be unmetered": block the queue and retry when the callback reports, or seed `meteredConnection` synchronously from `ConnectivityManager.getNetworkCapabilities` during `AppSettings.init`.

---

### F10 — Playlist auto-download silently does nothing on API 26-28 without storage permission

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

**Where:** `java/khaled/hassan/tune13/download/PlaylistSync.kt:359-364` (`storageWritable`).

**Cause.** Below API 29 an exported download needs `WRITE_EXTERNAL_STORAGE`, which only a window can request. `PlaylistSync` checks that and returns without fetching, without a failed row and without a notification - the playlist simply stays unsynced with no explanation. Every other refusal in this feature says something to the user.

**Fix.** Post the existing playlist-sync notification with a "tap to allow storage" action, or fall back to an app-private download (`AppSettings.exportDownloads` off for that batch) and say so once.

---

### F11 — `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` with the direct request intent is a Play policy risk

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

> Assembler note: F11 and PB-05 overlap on REQUEST_IGNORE_BATTERY_OPTIMIZATIONS. PB-05 covers the two sensitive permissions and the lock-screen UX; F11 covers the direct-request intent. One fix area.

**Where:** `AndroidManifest.xml:21`, `java/khaled/hassan/tune13/playback/background/BackgroundAccess.kt:131`.

**Cause.** The app declares the restricted permission and launches `Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` with a package uri, which puts the system's "allow this app to ignore battery optimisation?" dialog in front of the user. Google Play restricts that permission to a short list of core uses; a music player is normally refused and can be removed for it. The GitHub distribution is unaffected, and the manifest comment shows the intent is to ask from Settings > Performance, which is a deliberate choice - but it is a blocker for the Play listing the project plans.

**Fix.** Keep the in-app prompt for the sideloaded build, and for a Play build use `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` (the list screen, no direct request) and drop the permission from that flavour's manifest.

---

### F12 — `promote()` is unguarded, so a refused foreground start crashes instead of stopping

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

**Where:** `DownloadService.kt:180-190`, `Downloads.kt:466-489`.

**Cause.** `enqueueNow` wraps `ContextCompat.startForegroundService` in `runCatching` and turns a refusal into a failed row - correct, and the case that actually happens on Android 12+. But `DownloadService.onStartCommand` calls `promote()` unguarded, and on Android 14+ `startForeground` itself throws `ForegroundServiceStartNotAllowedException` when the type is not allowed in the app's current state (for example a data-sync start from the background after the temporary allowlist has expired). That exception escapes `onStartCommand` and takes the process down.

**Fix.** Wrap `promote()` in `runCatching`; on failure, `stopSelf(startId)`, leave the journal alone so the recovery worker can restart the service later, and log the reason.

---

### F13 — `queueEntryId!!` on a restored queue entry is unguarded

*Source: slice 3 — crashes, data loss and permissions · area: Crashes / data / permissions*

**Where:** `java/khaled/hassan/tune13/playback/BoundedContextPersistence.kt:210`, called from `playback/PlaybackService.kt:7831-7837`.

**Cause.** `restoreProjection` builds `usedIds` with `.mapTo(HashSet()) { it.song.queueEntryId!! }`. `validateState` runs first, but nothing in the excerpt I read proves it rejects entries whose `queueEntryId` is null - and the surrounding code treats null ids as normal elsewhere (`mapNotNull` on the same field twenty lines later). If a persisted snapshot from an older build carries a null id, this throws `NullPointerException` inside the playback restore, which is a startup path.

**Fix.** Use `mapNotNull { it.song.queueEntryId }` and let a missing id fall back to the same `window:<token>:...` id the code already mints for context entries.

---

### PB-02 — Third-party API credentials are hardcoded in source

*Source: slice 2 — playback and security · area: Playback / security*

- **Severity:** Low
- **Label:** VERIFIED
- **File:line:**
  - `data/innertube/potoken/PoTokenWebView.kt:443` `GOOGLE_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"`
  - `data/innertube/potoken/PoTokenWebView.kt:444` `REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"`
  - `data/canvas/TidalCanvas.kt:29` `EMBED_TOKEN = "vNVdglQOjFJJGG2U"`
- **Cause:** these are copied client constants: the InnerTube web key and BotGuard request key from YouTube's web client, and the token Tidal's public embed player ships.
- **Why it matters:** they are not Khaled's credentials, so nothing of his leaks. The risk is availability: whoever owns them can rotate or rate-limit them at any time, and when they do, poToken minting (which several playback paths now depend on) or Tidal canvas art stops working with no warning. They are also trivially readable in the APK, which is true of any client constant.
- **How to reproduce:** `grep -rn "AIzaSy\|vNVdglQO" app/src/main/java`.
- **Fix:** move them to `buildConfigField`s fed from `local.properties` / CI secrets, the way `LASTFM_API_KEY` already is (`app/build.gradle.kts:100`). That does not make them secret, but it makes rotation a config change instead of a code change, and it records that they are borrowed.

### PB-03 — The Last.fm API secret ships inside the APK

*Source: slice 2 — playback and security · area: Playback / security*

- **Severity:** Low
- **Label:** VERIFIED
- **File:line:** `app/build.gradle.kts:100-101` writes `LASTFM_API_KEY` and `LASTFM_SECRET` into `BuildConfig`; `tv/build.gradle.kts:27` does the same for the TV app. The values come from `local.properties` or the environment, and the CI writes them from repository secrets (`.github/workflows/check.yml:29-32`, `debug-apk.yml:35-37`).
- **Cause:** Last.fm's API has no public-client flow, so the secret has to be used by the client and therefore has to be in the APK.
- **Why it matters:** anyone can unpack the APK, take the pair and sign requests as Tune 13 (scrobble as the app, or use the app's quota). This is the normal state of every Last.fm client and cannot be fixed inside the client alone.
- **How to reproduce:** `unzip -p app-prod-release.apk classes.dex | strings | grep -i lastfm` on a built APK, or read `BuildConfig` from the decompiled app.
- **Fix:** if it matters, move scrobbling behind the backend that already exists (`backend/`), so the secret stays on the server and the app sends a user token. Otherwise accept it and note it, since rotating it would require every installed copy to update.

### PB-04 — A party server address is taken from an unauthenticated link, and plaintext is accepted

*Source: slice 2 — playback and security · area: Playback / security*

- **Severity:** Low
- **Label:** STATIC-ONLY
- **File:line:** `data/listentogether/JamInviteLink.kt:140-151` (`sanitizeServerUrl` accepts any host and both `http://` and `https://`); `data/listentogether/ListenTogether.kt:1749-1756` (`resolveHttpBase`) and `:1783-1789` (`wsBase`, which maps `http://` to `ws://`).
- **Cause:** an invite may name its own server, so that self-hosted parties work. The value is parsed out of a `tune13://party/...?server=` link or an NDEF tag, neither of which is authenticated.
- **Mitigating factor already in the code:** when the invite names a server different from the current one, the app asks before switching (`ui/screens/ListenTogetherScreen.kt:304` and `:341`, `InviteRoute.AskAboutServer`). That is what keeps this at Low: a hostile link cannot silently move the session.
- **Why it matters:** the prompt is the only control, and it does not distinguish an `https` server from a plain `http` one. A link can ask a user to move their party to an attacker's server over cleartext, and once accepted the party session (nickname, queue, playback state) travels there in the clear. Combined with PB-01, nothing stops it.
- **How to reproduce:** build `tune13://party/ABCDEF?server=http://example.invalid`, open it, accept the server prompt, watch the socket connect as `ws://`.
- **Fix:** in `sanitizeServerUrl`, reject `http://` for party servers (or keep it only for hosts that resolve to a private address), and show the host and scheme in the confirmation prompt.

### PB-05 — Two sensitive permissions are declared for a feature that draws nothing

*Source: slice 2 — playback and security · area: Playback / security*

> Assembler note: PB-05 and F11 overlap on REQUEST_IGNORE_BATTERY_OPTIMIZATIONS. PB-05 covers the two sensitive permissions and the lock-screen UX; F11 covers the direct-request intent. One fix area.

- **Severity:** Low (distribution and policy risk)
- **Label:** STATIC-ONLY
- **File:line:** `app/src/main/AndroidManifest.xml:10` (`SYSTEM_ALERT_WINDOW`), `:21` (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`); used at `ui/lockscreen/LockScreenAccess.kt:29-45` and `ui/lockscreen/LockScreenAccessPolicy.kt:25-31`.
- **Cause:** the lock-screen player is an Activity started by the playback service when the screen goes off, and Android 10+ only allows a background activity start to an app that holds "display over other apps". The manifest comment says so, and the code is careful about it (MIUI's two extra switches are read as well).
- **Why it matters:** the app never draws an overlay; it uses the permission purely as the background-start exemption. Google Play treats SYSTEM_ALERT_WINDOW as a sensitive permission and asks for a declaration; a reviewer looking for an overlay UI will not find one. `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` is restricted to a narrow list of app types, and media playback is defensible but needs the declaration too. Separately, any user who declines "display over other apps" gets no lock-screen player at all, and nothing in the UI explains that the switch is what the feature needs.
- **How to reproduce:** fresh install on Android 12+, leave the overlay permission off, turn the screen off during playback: no lock-screen player.
- **Fix:** keep the permission (there is no other way to start the Activity from the background for a media app), but (a) ask for it only from the lock-screen setting with copy that names it, (b) put the justification in the Play declaration if this ever ships there, and (c) make the setting say what is missing rather than failing silently.

### PB-06 — Audio focus and "becoming noisy" have a single owner that moves mid-transition

*Source: slice 2 — playback and security · area: Playback / security*

- **Severity:** Low, needs device confirmation
- **Label:** NOT-TESTED (the code reading behind it is STATIC-ONLY)
- **File:line:** `playback/PlaybackService.kt:4808` and `:4886` (`setAudioAttributes(..., handleAudioFocus = owns)` and `setHandleAudioBecomingNoisy(owns)`); `:4829-4860` (`adoptPlayer`, the crossfade handoff); `:8911-8965` (`rebuildPlayersForOutput`, the live output switch); `:4885-4890` (`setSessionOwner`).
- **Cause:** the app runs two ExoPlayers (crossfade, standby, version swap) and deliberately gives audio focus and the noisy handler to only one of them at a time, because two focus-handling players in one process fight each other. Ownership is moved inside `adoptPlayer` and again in `rebuildPlayersForOutput`, in both cases after the incoming player has already been prepared, and in the crossfade case after it has started playing.
- **What to check:** whether the window between "incoming player starts" and "incoming player owns focus" leaves the sounding audio unmanaged. If it does, a call or an unplug arriving inside a fade would not pause what the listener can hear. The comment at `:4855-4860` asserts the ordering is safe ("never holds two focus requests at once and never briefly holds none"), and that assertion is what needs testing rather than reading.
- **How to reproduce (device):** set crossfade to 6 s, queue two tracks, start the transition, then (a) pull the headphones 1 s into the fade and (b) take an incoming call 1 s into the fade. Expected in both cases: silence, and playback resumes (call) or stays paused (unplug). Repeat with a Bluetooth output switch mid-track for `rebuildPlayersForOutput`.
- **Fix if it fails:** give the incoming player ownership before `playWhenReady = true` rather than at handoff, and keep the outgoing player's noisy handler until it is retired.

---

### POL-10 — Residual YouTube Music and BitChord naming in user-visible and store-visible places

*Source: slice 1 — release readiness and policy · area: Release / policy*

- **Severity:** low
- **Label:** STATIC-ONLY
- **Where:** `app/src/main/AndroidManifest.xml` Android Auto theme `@style/Theme.BitChord.Car`, `auth/YtMusicLoginScreen.kt`, source labels in `data/sources/SourceKind.kt`.
- **Cause:** the app's own name is fine, but naming a third-party service in a way that suggests an official client invites a trademark complaint, and a leftover BitChord style name undercuts the identity work already done.
- **How to reproduce:** read the merged manifest and the source picker labels.
- **Fix:** rename the style, and describe the source neutrally ("YouTube", not a YouTube Music client claim) once POL-02 is decided.

### T13-A1-03 — Every genre row in Replay is clickable and does nothing

*Source: slice 4 — lifecycle, UI wiring, leaks and threading · area: Lifecycle / UI / leaks*

- **Severity:** low
- **Label:** STATIC-ONLY
- **File:line:** `app/src/main/java/khaled/hassan/tune13/ui/replay/ReplayScreen.kt:232-238` (call site, `onClick = {}`), `:443-455` (`LazyListScope.chart`, which wires `onClick(row.rank - 1)` into the row), `:473-481` (`ReplayChartRow`, `.clickable(onClick = onClick)`)
- **Cause:** the genres chart is built with `onClick = {}` while the songs, artists and albums charts directly above it all pass real handlers. `chart` does not treat a null/empty handler as "not clickable": it passes it straight to `ReplayChartRow`, which attaches `.clickable`. So each genre row shows the ripple, takes the tap, and performs no navigation. It reads as a broken button rather than as a row that was never meant to be tappable.
- **How to reproduce:** open Replay → scroll to the "Top genres" chart → tap any row. Ripple, no action, no crash. (Reading only: the ripple is Compose's default indication on a `.clickable`, which is why this is STATIC-ONLY.)
- **Fix I propose:** decide which it is. If genres should open something, pass the real handler. If they should not be tappable, give `chart` a nullable `onClick: ((Int) -> Unit)? = null` and in `ReplayChartRow` only attach `.clickable` when the handler is non-null, so the row has no ripple and no press state.

---

### T13-A1-04 — `MusicStreamVolume` registers a `Settings.System` ContentObserver and never unregisters it

*Source: slice 4 — lifecycle, UI wiring, leaks and threading · area: Lifecycle / UI / leaks*

- **Severity:** low
- **Label:** STATIC-ONLY
- **File:line:** `app/src/main/java/khaled/hassan/tune13/ui/player/AndroidPlayerHost.kt:438-455` (registration at `:444-451`), owned by `AndroidPlayerHost.kt:178` (`override val volume: SystemVolume by lazy { CastAwareVolume(MusicStreamVolume(app), scope) }`), installed once at `Tune13Application.kt:88`
- **Cause:** the observer is registered in the constructor and there is no `unregisterContentObserver` anywhere in the tree for it (grep: 3 `addObserver`-family registrations of a `ContentObserver` in the whole app, zero unregisters). The host is a process-lifetime singleton created with the application context, so today this is one observer for the life of the process, which is correct behaviour for a process-scoped object and leaks nothing the user can see. It becomes a leak the moment the host is rebuilt (a second `PlayerPlatform.install`, a test host, or a future per-activity host): each instance adds another observer to the app's `ContentResolver` that can never be removed, and each one holds its context and its `MutableStateFlow` alive.
- **How to reproduce:** not observable in the current build. Reading only.
- **Fix I propose:** keep the observer object in a field, add a `close()`/`dispose()` that calls `context.contentResolver.unregisterContentObserver(observer)`, and call it from wherever the host is replaced (today: nowhere, so this is a guard for the next change). Cheap, and it makes the lifetime explicit.

---

### T13-A1-05 — `LosslessOutput` registers an AudioDeviceCallback that is never unregistered

*Source: slice 4 — lifecycle, UI wiring, leaks and threading · area: Lifecycle / UI / leaks*

- **Severity:** low
- **Label:** STATIC-ONLY
- **File:line:** `app/src/main/java/khaled/hassan/tune13/playback/audio/LosslessOutput.kt:85` (`manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))`), initialised at `Tune13Application.kt:172`
- **Cause:** same shape as T13-A1-04 but on `AudioManager`: registration in `init`, no `unregisterAudioDeviceCallback` in the file (grep shows the only unregisters in the tree are `AudioOutput.kt:128`, `ExclusiveTransport.kt:103` and `PlaybackService.kt:9800`, none of them this one). The callback is held by the framework for the life of the process and receives a main-thread callback on every device add/remove, including while nothing is playing.
- **How to reproduce:** not observable as a defect today. Reading only. Its practical cost is one main-thread dispatch per audio device change for the life of the process.
- **Fix I propose:** either register lazily on first use and unregister when the last output releases, or leave it registered and document it as intentional (it is the same pattern as `PlaybackService`'s `outputDeviceCallback`, which does unregister in `onDestroy`). Consistency with `PlaybackService` is the cheaper of the two.

---

### T13-A1-06 — A missing download can re-encode the whole download record on the main thread from a UI read path

*Source: slice 4 — lifecycle, UI wiring, leaks and threading · area: Lifecycle / UI / leaks*

- **Severity:** low
- **Label:** STATIC-ONLY
- **File:line:** `app/src/main/java/khaled/hassan/tune13/download/Downloads.kt:692-700` (`verifiedSavedUri` → `forget`), `:708-710` (`forget` → `record`), `:1042-1060` (`record`: two `json.encodeToString` of the full `saved` and `savedMetadata` maps under `recordLock`), reached from `app/src/main/java/khaled/hassan/tune13/playback/PlayerConnection.kt:859`
- **Cause:** `record` serialises the complete download record, not just the changed entry, and `PlayerConnection.kt:859` sits in the player-state path that the UI reads. It only does the encode when `verifiedSavedUri` finds a recorded file that is gone (`isMissingLocalFile`), so the cost is paid on the rare-but-real "user deleted the file from the Files app" path, on whatever thread called it. With a large library (the record grows one entry per downloaded track) that is a full JSON encode of two maps plus a synchronous `SharedPreferences` edit inside a lock shared with download completion.
- **How to reproduce:** download a few hundred tracks, delete one of the files outside the app, then open the player for that track and trace the main thread around the `record` frame. Not measured here: NOT-TESTED.
- **Fix I propose:** make `forget` post its `record` call onto `Downloads.enqueueScope` (or a dedicated single-thread writer) and have `verifiedSavedUri` return `null` immediately after scheduling the removal, so the UI path never encodes. The in-memory `_saved` map can still be updated eagerly if the removal must be visible at once.

---

### POL-11 — Two requirements already pass, with evidence

*Source: slice 1 — release readiness and policy · area: Release / policy*

- **Severity:** none (pass)
- **Label:** VERIFIED
- **Target API:** `app/build.gradle.kts:78` `compileSdk = 37`, `:93` `targetSdk = 36`, `:92` `minSdk = 26`. Meets the 31 Aug 2026 requirement (API 36) with no extension needed.
- **16 KB page size:** checked on the published release APK, not on the source tree.
  - `sha256sum TUNE-13-release.apk` = `3d9fabb09d5027f1fc0b25cec7f139a72606b8eda401b363575d7c58c57f1666`, 89,447,248 bytes, matching the published asset digest.
  - All 49 `lib/` entries are stored uncompressed (`compress_type = 0`) and every data offset is 0 mod 16384, so the zip is 16 KB aligned.
  - Every `arm64-v8a` library reports `LOAD` alignment `0x4000` (16 KB): `libffmpegJNI.so`, `libonnxruntime.so`, `libonnxruntime4j_jni.so`, `libquickjs.so`, `libspake2.so`, `libconscrypt_jni.so`, `libandroidx.graphics.path.so`, `libtune13_analysis.so`, `libtune13_dsd.so`, `libtune13_dst.so`, `libtune13_exclusive.so`, `libtune13_loopmix.so`, `libtune13_usb.so`.
  - No action needed before the 1 Feb 2027 deadline. Worth re-running this check on each release, since a new prebuilt `.so` is the usual way this breaks.
- **Ads:** no ad SDK is present in the dependency set, so there is no ad-injection or ad-fraud issue. That does not help POL-01/02: playing YouTube audio without its ads is itself part of the circumvention finding.

---

## Checked and found sound — do not re-open

These areas were on a slice's checklist and came out in good shape. Recorded here so the release report does not re-open them; the evidence is the slice's own.

*From slice 2 — playback and security — "Checked and found sound (with the evidence)"*

These were on the slice's checklist and are in good shape. Recorded so the release report does not re-open them.

| Area | What I checked | Evidence | Label |
|---|---|---|---|
| MediaSession | `MediaLibrarySession` with a stable facade, session activity, custom layout, `setPeriodicPositionUpdateEnabled(false)` | `PlaybackService.kt:2458-2475` | STATIC-ONLY |
| Controller gating | Every controller is screened in `onConnect` before commands are granted: own package, `isTrusted`, MEDIA_CONTENT_CONTROL holders, automotive/auto-companion, and a named package list | `PlaybackService.kt:10869-10905`, `:12994-13002`, `:13113-13126` | STATIC-ONLY |
| Foreground service types | `mediaPlayback` on `PlaybackService` with `FOREGROUND_SERVICE_MEDIA_PLAYBACK`; `dataSync` on `DownloadService` with `FOREGROUND_SERVICE_DATA_SYNC`; WorkManager's service merged with `dataSync` | `AndroidManifest.xml:5-15, 901, 949-957` | VERIFIED |
| Notification permission | Requested at runtime (`MainActivity.kt:2603`); media-session notifications are exempt from POST_NOTIFICATIONS on 13+, so playback controls survive a denial | manifest + code | STATIC-ONLY |
| Headphone unplug | `setHandleAudioBecomingNoisy(true)` on the owning player; a UI receiver also reacts to ACTION_AUDIO_BECOMING_NOISY | `PlaybackService.kt:4809`, `:4887`; `ui/player/AudioOutput.kt:113-124` | STATIC-ONLY |
| Incoming calls | No telephony listener by design; ExoPlayer's focus handling is the mechanism | grep: no `TelephonyManager`/`PhoneStateListener` in `app/src/main` | VERIFIED (absence) |
| Repeat | Crossfade is skipped under `REPEAT_MODE_ONE`; repeat-all stashes and restores the AutoPlay tail | `CrossfadeController.kt:1071`, `:1160`; `PlaybackService.kt:4708-4770` | STATIC-ONLY |
| Shuffle | Implemented as a queue edit, not `shuffleModeEnabled`, so the visible order is the played order | `playback/QueueShuffle.kt:15-40` | STATIC-ONLY |
| Seek / resume | Queue and position persisted on destroy and restored on start; bounded-context projection first, LastPlayed as fallback | `PlaybackService.kt:7794-7825` | STATIC-ONLY |
| PendingIntents | All 8 are `FLAG_IMMUTABLE`; the one `FLAG_MUTABLE` is the USB permission request, which requires it and pins the package | `download/DownloadService.kt:225`, `widget/*`, `playback/audio/bitperfect/usb/UsbDirectDevices.kt:112-120` | VERIFIED |
| Exported components | `PlaybackService` (session, gated), `MediaButtonReceiver` (standard), `WearCommandService` (Wear path prefix only), `JamTapHostService` (BIND_NFC_SERVICE), `PlaybackTile` (BIND_QUICK_SETTINGS_TILE), `CarArtworkProvider` (HMAC-signed keys, read-only, no query). `FileProvider` is not exported and scoped to `cache/shared` and `cache/updates` | `AndroidManifest.xml:135-1076`; `playback/CarArtwork.kt:175-260`; `res/xml/file_paths.xml`; `res/xml/apduservice.xml` | STATIC-ONLY |
| WebViews | Sign-in WebViews allowlist their hosts (`isLoginHost`, `isAllowedDiscordWebUrl`); the Spotify token bridge checks the page origin; the poToken WebView runs with `blockNetworkLoads = true` and no navigation | `auth/SpotifyLoginScreen.kt:120-128`, `auth/DiscordLoginScreen.kt:221-250`, `data/canvas/SpotifyToken.kt:170-200`, `data/innertube/potoken/PoTokenWebView.kt:71-80` | STATIC-ONLY |
| Dynamic receivers | Every `registerReceiver` passes an export flag on 33+; the pre-33 `ContextCompat` path needs `${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, which androidx.core 1.15.0 declares in its own manifest (verified in the AAR), so the app inherits it | `androidx.core:core:1.15.0` AAR `AndroidManifest.xml` | VERIFIED |
| Backup | Auth, sources, tester, addon, party, Drive and queue prefs excluded for cloud backup and device transfer, with the encrypted and plain fallbacks both listed | `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` | VERIFIED |
| CI secrets | Keystore and passwords come from repository secrets, are written to gitignored files, and only `dist/*.apk` is uploaded as an artifact | `.github/workflows/debug-apk.yml:106-168` | VERIFIED |
| Updater | Downloaded APK checked against GitHub's published SHA-256 before being handed to the installer | `data/AppUpdateChecker.kt:468-490`, `:521` | STATIC-ONLY |
| Log redaction | Token, cookie, signature and authorization parameters are redacted before anything reaches the in-app log | `shared/src/jvmSharedMain/kotlin/khaled/hassan/tune13/data/TrackLog.kt:62-80` | STATIC-ONLY |

*From slice 3 — crashes, data loss and permissions — "What this slice checked and found sound"*

- **Destination atomicity.** `DownloadStore.Pending` really is commit-or-abort: `IS_PENDING` on API 29+, a `.part` rename below, `abort()` on every failing path in `transfer`, and the reservation released in `finally` (`DownloadStore.kt:326-400`, `Downloads.kt:1552-1610`).
- **Space checks.** Before the first byte (`begin`) and every 8 MB during the transfer, against the volume the file is actually being written to, with a distinct message for a full device (`DownloadStore.requireFreeSpace`, `requireTransferSpace`, `isOutOfSpace`/`storageFailureMessage` at `Downloads.kt:2204-2232`).
- **Journal ordering.** `pendingJobs` is written with `commit()` *before* the service is asked to start, and `onStopped` restores durable jobs rather than failing them (`Downloads.kt:435-460`, `1288-1315`).
- **Unreadable record.** The "empty map is an instruction to delete everything" trap is closed (`readSavedRecord` + `reclaimAllowed`); F8 is about the missing way out, not the safety itself.
- **Tagging failures.** `MediaTagger.embed` swallows a tagger failure and the untagged file is still committed (`MediaTagger.kt:227-300`), so a metadata bug cannot lose a download.
- **Backup import validation.** `Backup.readFrom` decodes and checks `app` and `version` before touching anything, and `PrefValue.decoded()` returns null for a value that will not parse, which `importPrefs` skips rather than guessing (`data/stats/Backup.kt:120-160`, `AppSettings.kt:3032-3085`).
- **Permission denial paths.** Microphone denial has the "ask again / open app settings" split (`SongRecognitionDialog.kt:300-315`, `1100-1115`); `BLUETOOTH_CONNECT` denial falls back to the audio framework's generic names (`AudioOutput.kt:200-210`); media-read denial shows a message and re-asks on the next attempt (`MainActivity.kt:2461-2472`); `REQUEST_INSTALL_PACKAGES` denial opens the unknown-sources switch and falls through on a ROM without it (`AppUpdateChecker.kt:495-515`).
- **WorkManager on-demand init.** The startup provider removes `WorkManagerInitializer`, and `Tune13Application` implements `Configuration.Provider`, so `getInstance` on first use is correct - the Joseph crash class is not repeated here.
- **Foreground service declarations.** `mediaPlayback` and `dataSync` are both declared with their `FOREGROUND_SERVICE_*` permissions, the WorkManager foreground service is merged with `dataSync`, and there is no `BOOT_COMPLETED` receiver, so the Android 15 boot restriction on `dataSync` has nothing to hit (`AndroidManifest.xml:11-14, 897-960`).

*From slice 4 — lifecycle, UI wiring, leaks and threading — "Checked and clear (so ISSUES.md does not carry duplicates)"*

Each line is something the audit brief asked for that came back clean, with the evidence.

- **Broadcast receivers are balanced.** VERIFIED by grep: 9 registration sites (`AudioOutput.kt:120/123`, `ListenTogetherScreen.kt:373/375`, `LockScreenActivity.kt:95`, `UsbDirectDevices.kt:88/91`, `BluetoothAudioTracker.kt:167/169`, `PlaybackService.kt:2391/2400`) against 5 unregister sites plus the two `runCatching` ones in `PlaybackService.onDestroy` (`:9784-9785`) and the `onDispose`/`onDestroy` pairs in the composables and the activity. Every registration has a matching unregister on a lifecycle path; `AudioOutput.kt:126-131` and `ListenTogetherScreen.kt:378/410` both remove in `onDispose`, `LockScreenActivity.kt:147-152` in `onDestroy`.
- **Lifecycle observers are paired.** VERIFIED: `LifecycleEventObserver` registrations at `AudioOutput.kt:93`, `ListenTogetherScreen.kt:405`, `ForegroundState.kt:49` each have a `removeObserver` in the same `DisposableEffect` (`:127`, `:410`, `:50`). The three `ProcessLifecycleOwner` observers (`PlaylistSync.kt:148`, `AndroidPresence.kt:26`, `DriveBackup.kt:181`) are installed once per process from `Application.onCreate` and are never re-added, so they cannot accumulate.
- **No `addObserver` off the main thread.** STATIC-ONLY: the three `ProcessLifecycleOwner` registrations and `PlaylistSync.init`/`DriveBackup.init` are called from `Application.onCreate`, which is the main thread, which is the invariant the 1.18.12 launch crash was about (`Tune13Application.kt:262-278` says so, and `StartupThreadAffinityTest.kt` exists to keep it).
- **Media controllers are released.** VERIFIED: `MediaController.releaseFuture` at `PlayerConnection.kt:137` (in `onDispose`), `MediaWidgetActions.kt:51`, `WearBridge.kt:760`. `LanConnect.kt:770` builds one without a `releaseFuture`; it is held by the singleton for its lifetime, which is the same shape as the app-lifetime scopes above.
- **WebViews are destroyed.** VERIFIED: all four in-app WebViews (`SpotifyLoginScreen.kt:97`, `DiscordLoginScreen.kt:181`, `YtMusicLoginScreen.kt:115`, `SpotifyToken.kt:172`) are created inside `AndroidView(factory=...)` with an `onRelease` that calls `destroy()` (e.g. `SpotifyLoginScreen.kt:149`), and the off-screen one (`PoTokenWebView.kt:44`) has an explicit `close()` → `destroyWebView()` path (`:409-436`) that is also posted to the main looper when it is not already there.
- **No unstructured global work.** VERIFIED: zero `GlobalScope`, zero `Thread.sleep`, zero `runOnUiThread`, zero `ViewTreeObserver`, in `app`, `shared`, `sharedUi`, `tv`.
- **No dead buttons from empty click handlers.** VERIFIED: 25 sites match `onClick = {}` / `clickable(onClick = {})`. I opened each one in context: 21 are the scrim-swallower idiom (a card inside a dismissable scrim, `indication = null`, with the comment "swallows the tap before it reaches the scrim"), 2 are genuinely disabled controls that also pass `enabled = false` (`DetailScreen.kt:1198`, `:1674`), 2 are non-interactive queue ghosts (`PlayerQueue.kt:778` the held drag row, `:834` a retiring row with `interactive = false`), 1 is a reporting-only row for an upload already in flight (`SongActionsMenu.kt:607`). The only unexplained one is T13-A1-03 above.
- **State collection follows the lifecycle.** VERIFIED by grep: 698 `collectAsStateWithLifecycle` against 7 plain `collectAsState` in `app/src/main` and `sharedUi`, and all 7 are in short-lived sheets/players that are only composed while visible. That is the opposite of the usual Compose leak, and worth recording because a naive count of `LaunchedEffect` (502) would suggest otherwise.
- **Loops in composables are mostly gated on the lifecycle.** STATIC-ONLY: `rememberIsForeground()` (`sharedUi/.../ui/ForegroundState.kt:37`, whose doc explains exactly this failure) is used at `MusicVideoPlayer.kt:573`, `CanvasArtworkPlayer.kt:381`, `PlayerConnection.kt:599`, `PlayerLyrics.kt:749/1609`, `PlayerPlayStateMotion`-family files and `MainActivity.kt:693`. The `while (true)` tickers that are *not* gated (`LockScreenPlayer.kt:815` clock, `EqualizerScreen.kt:369/637/795`, `BottomFadeScrim.kt:159`) are all driven by an animation or a wall-clock value that must be correct the instant the screen returns, so gating them would trade a per-minute wake-up for a wrong value on resume. I am recording them as reviewed, not as defects.
- **DownloadService owns and cancels its scope.** VERIFIED: `DownloadService.kt:42` creates the scope, `:166-176` cancels it in `onDestroy` before releasing the queue, and the 1.18.15 change (`Downloads.cancelAll`) does one pass over the queue instead of one persist per track, with the persist downgraded to `apply()` for that path (`Downloads.kt` `persistPendingLocked(synchronous = false)`), which is the right call for a main-thread cancel.
- **MainActivity survives rotation without restart.** VERIFIED from `app/src/main/AndroidManifest.xml`: `MainActivity` declares `configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden"`, `launchMode="singleTask"`, and `onNewIntent` consumes the deep-link intents (`MainActivity.kt:612-621`); `uiMode` is deliberately absent so a theme change still recreates. `LockScreenActivity` is `singleInstance`, `excludeFromRecents`, `showWhenLocked`, and finishes itself when the keyguard is not up (`LockScreenActivity.kt:90-93`, `:137-140`).

---

---

## Open, needs a device (NOT-TESTED)

Kept verbatim: these are the claims that no static read can settle, and they belong in the final GO/NO-GO line.

*From slice 2 — playback and security — "What I could not check in this phase"*

- No build, no emulator, no device. Every runtime behaviour above is read from the code, not observed. PB-06 in particular needs the device run described there.
- The merged manifest was not inspected (no Android SDK here); conclusions about component attributes come from the source manifests plus the library AARs.
- No dynamic analysis: no `adb`, no Frida, no network capture, so cleartext exposure (PB-01) and the focus window (PB-06) are argued from configuration and code, not measured.

*From slice 3 — crashes, data loss and permissions — "Open, needs a device (NOT-TESTED)"*

- Whether a restored Google backup really does replay the queue (F1) and whether a colliding media id really is adopted (F2) - both need two devices or a restore.
- The real `dataSync` budget behaviour under a long queue (F4).
- Whether any persisted queue snapshot in the wild carries a null `queueEntryId` (F13).

*From slice 4 — lifecycle, UI wiring, leaks and threading — "What was not covered"*

- No build, lint or test run: that is the baseline slice, and this task was read-only.
- Nothing was reproduced on a device or emulator: every runtime claim above is marked NOT-TESTED and needs the Android 12 / Android 15 pass in Phase 5.
- The TV and Wear modules were only searched, not read line by line; `tv` has its own `TvApp.kt` composition and back handling, which deserves its own pass if TV is in scope for the release.
- `PlaybackService.kt` is 13,126 lines and I read its lifecycle surface (`onCreate`, `onTaskRemoved`, `onDestroy`, the receiver and device-callback registrations) plus the queue restore path, not every listener body.

---

## Carried from the slices

Sections a slice wrote that are not findings and are not a checklist result: its source ledger, its own recommended order, and its open questions for the user. Kept verbatim.

*From slice 1 — release readiness and policy — "1. What the rules require today (all pages fetched 28 Dec 2026)"*

| Requirement | Current state of the rule | Source |
|---|---|---|
| Target API level | From 31 Aug 2026, new apps and app updates must target Android 16 (API 36) or higher. Extension available to 1 Nov 2026. | https://developer.android.com/google/play/requirements/target-sdk |
| 16 KB page size | All apps targeting Android 15 (API 35)+ must support 16 KB pages on 64-bit devices. From 1 Feb 2027, non-compliant updates cannot be released on Play. | https://developer.android.com/guide/practices/page-sizes |
| Developer verification | Live 30 Sep 2026 for users in Indonesia, Singapore and Thailand (the same page also says "these four countries"), across Google Play, Galaxy Store, GetApps, V-Appstore, OPPO, HONOR and Palm Store. Global for all certified devices in 2027. Unverified developers' apps become unavailable for new installation on certified devices in the covered countries. Free limited-distribution account (up to 50 devices), $25 full account. | https://support.google.com/android-developer-console/answer/16561738 |
| Privacy policy | Every app must post a policy link in Play Console and a link or text inside the app. It must name the developer and a contact, list the data types accessed/collected/shared and the parties, describe secure handling and retention/deletion, and be labelled as a privacy policy. Public, non-geofenced, no PDFs. Data safety section required separately. | https://support.google.com/googleplay/android-developer/answer/10144311 (User Data), https://support.google.com/googleplay/android-developer/answer/10787469 (Data safety) |
| Permission declarations | Restricted permissions need a Play Console declaration and a minimum-scope justification; users who decline must still get a working app. Foreground service types must be declared in the manifest and in Play Console, with a description, user-impact note and a demo video per type. | https://support.google.com/googleplay/android-developer/answer/9888170 , https://support.google.com/googleplay/android-developer/answer/13392821 |
| Intellectual property | No apps that infringe copyright, and no apps that "encourage or induce infringement". Named violation examples: "Streaming apps that allow users to download a local copy of copyrighted content without authorization" and "Apps that encourage users to stream and download copyrighted works, including music and video, in violation of applicable copyright law". | https://support.google.com/googleplay/android-developer/answer/9888072 |
| Self-update | "An app distributed via Google Play may not modify, replace, or update itself using any method other than Google Play's update mechanism. Likewise, an app may not download executable code (such as dex, JAR, .so files) from a source other than Google Play." | https://support.google.com/googleplay/android-developer/answer/9888379 (Device and Network Abuse) |
| YouTube Terms of Service | Prohibits: (1) accessing, reproducing, downloading or otherwise using any part of the Service or Content except as specifically permitted; (2) circumventing, disabling or interfering with the Service, including features that restrict copying or limit use; (3) access by automated means (robots, scrapers) without written permission. | https://www.youtube.com/t/terms (Your Use of the Service, Permissions and Restrictions) |
| Data sync foreground service | Android 15+: `dataSync` services get 6 hours total per 24-hour window; the system then calls `Service.onTimeout()` and throws if the service does not stop. The counter resets when the user opens the app. | https://developer.android.com/about/versions/15/behavior-changes-15 |

Distribution reality: TUNE-13 is not on Google Play. A Play search for the app and for `khaled.hassan.tune13` returns nothing, and the repo's only download path is GitHub Releases (`README.md:212-220`, `AppUpdateChecker.kt:113`). So Play policy is prospective, not currently enforced against this app; the YouTube Terms of Service apply today regardless of the distribution channel, and developer verification already applies to sideloading in three countries.

*From slice 1 — release readiness and policy — "3. What has to change, in order"*

1. Decide the YouTube question (POL-01, POL-02). It sets everything else: if YouTube sourcing stays, the app cannot go on Play, and the risk is a YouTube/DMCA action against the repo and the account rather than a Play rejection.
2. If it ever goes to Play: remove in-app APK install (POL-03), remove WebView credential capture (POL-09), prepare FGS declarations (POL-06) and the microphone disclosure (POL-07).
3. Do now regardless of Play: register for developer verification (POL-05), publish a privacy policy (POL-04), ship third-party notices and settle the SF Symbols set (POL-08).
4. Keep the two passes (POL-11) verified per release.

*From slice 1 — release readiness and policy — "4. Sources"*

- Target API: https://developer.android.com/google/play/requirements/target-sdk
- 16 KB page sizes: https://developer.android.com/guide/practices/page-sizes
- Android 15 dataSync timeout: https://developer.android.com/about/versions/15/behavior-changes-15
- Developer verification: https://support.google.com/android-developer-console/answer/16561738 , https://developer.android.com/developer-verification
- User Data / privacy policy: https://support.google.com/googleplay/android-developer/answer/10144311
- Data safety: https://support.google.com/googleplay/android-developer/answer/10787469
- Permissions and APIs that access sensitive information: https://support.google.com/googleplay/android-developer/answer/9888170
- Foreground service and full-screen intent requirements: https://support.google.com/googleplay/android-developer/answer/13392821
- Intellectual Property: https://support.google.com/googleplay/android-developer/answer/9888072
- Device and Network Abuse: https://support.google.com/googleplay/android-developer/answer/9888379
- YouTube Terms of Service: https://www.youtube.com/t/terms
- YouTube API Services Terms of Service (context only; the app uses no official API): https://developers.google.com/youtube/terms/api-services-terms-of-service
- SF Symbols Compose licence: https://github.com/cosmictaserdev-creator/Jetpack_SF_Symbols (LICENSE, MIT)

*From slice 1 — release readiness and policy — "5. Open questions for the user"*

1. Is TUNE-13 ever intended for Google Play, or is GitHub the permanent channel? Every Play-only finding above depends on this.
2. If Play is the goal, is he willing to drop YouTube playback and downloads and keep the other sources (LibriVox, podcasts, local files, add-ons)? Without that, the app cannot be published there.
3. Does he already have a verified developer identity (the $25 account) or should this be set up from scratch?
