# TUNE 13 — fix plan

Basis: `ISSUES.md` (37 findings from the four audit slices) against commit `c2f56e0` (1.18.15).
This plan is the order the fixes should happen in, worst first. It adds no findings of its own:
every item names the finding ids it closes, and the reasoning behind each one is in that finding's
entry.

Two things shape the order:

- **The Play question comes first, but it is a decision, not a fix.** POL-01 and POL-02 are the two
  critical findings and neither has a code fix that keeps YouTube playback working. They sit in the
  policy list at the end. Everything below assumes the app keeps shipping as it does today (GitHub,
  YouTube as a source) and fixes the faults that are wrong regardless of channel.
- **Data loss before polish.** Anything that can destroy or misrepresent the user's own files,
  queue or backup comes before anything that is a crash risk, which comes before anything that is
  cosmetic.

| # | Fix area | Findings | Needs a device? |
|---|---|---|---|
| 1 | Restored-backup safety (queue replay, foreign media ids, backup size) | F1, F2, F14 | Yes — two devices or a real restore |
| 2 | Download record durability and orphan sweep | F3, F6, F8 | Yes — force-stop mid-write |
| 3 | Wi-Fi-only and metered enforcement | F5, F9 | Yes — queue on Wi-Fi, resume on mobile |
| 4 | DownloadService lifecycle: dataSync timeout and unguarded foreground start | F4, F12 | Yes — shortened timeout via device_config |
| 5 | Queue-restore crash guard | F13 | No — unit test |
| 6 | Cleartext HTTP and a network security config | PB-01 | No — optional proxy check |
| 7 | Main-thread blocking at process start and service start | T13-A1-01, T13-A1-02 | Yes — cold-start trace |
| 8 | Download queue race and the API 26-28 storage dead end | F7, F10 | F7 no (race test), F10 yes (API 26-28) |
| 9 | Credentials and user-supplied server URLs | PB-02, PB-03, PB-04 | No |
| 10 | Sensitive permissions: UX and declarations | PB-05, F11 | Yes — deny flows |
| 11 | Small UI, leak and main-thread fixes | T13-A1-03, T13-A1-04, T13-A1-05, T13-A1-06, POL-10 | No |
| 12 | Licence notices in the app | POL-08 (code half) | No |
| 13 | Microphone disclosure before the permission prompt | POL-07 | No |
| 14 | Audio focus ownership across the crossfade — verify, then fix if it fails | PB-06 | Yes — the reproduction is in the finding |
| 15 | Updater gated by installer source (only if Play happens) | POL-03 | No |

---

## 1. Restored-backup safety — F1, F2, F14

One change, three findings. A backup taken on phone A must not put phone B's download queue,
download record or private audio folders into a state it did not ask for.

- **F1** — the download journal and saved-file record ride along in `tune13_settings.xml`, which
  neither backup rule file excludes, and `Downloads.init` replays the journal unconditionally.
- **F2** — a restored `content://media/external/audio/media/<id>` record is trusted on the new
  phone, where that id can belong to someone else's file (reachable with the media permission
  granted; the finding's own paragraph states the limit).
- **F14** — the same backup includes `filesDir/downloads` and `filesDir/offline-hls`, so a few
  lossless tracks exceed the 25 MB quota and the whole backup fails.

Files: `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`,
`app/src/main/java/khaled/hassan/tune13/download/Downloads.kt` (`init` 194-215, `record` 1042-1057,
`readSavedRecord`/`preserveUnreadableRecord` 253-278), `download/DownloadStore.kt` (`begin`/`exists`
301-306, 402-430), `data/settings/AppSettings.kt` (`DEVICE_LOCAL` 3086-3093), and an install-id
stamp alongside `DriveBackup`'s existing `install_id`.

Done when: a restore onto a second device starts with an empty download queue, no adopted foreign
rows, and a backup that succeeds with a large download library present.

## 2. Download record durability and orphan sweep — F3, F6, F8

- **F3** — `Downloads.record()` uses `apply()`; a process death right after a finished download
  loses the record, and the startup sweep then deletes the file's package after 24 h.
- **F6** — a kill mid-write leaves a MediaStore `IS_PENDING = 1` row or a `.part` file that nothing
  ever sweeps.
- **F8** — an unreadable record correctly stops the sweep, but there is no way out and no message,
  so the Downloads page stays empty and packages accumulate forever.

Files: `download/Downloads.kt` (1042-1057, 1209-1215, 222-296), `download/DownloadStore.kt`
(363-392, 402-430, 473). F8 also needs a one-line banner on the Downloads page and an action that
clears the marker.

Done when: killing the process right after a download completes loses nothing; a forced kill
mid-transfer leaves nothing invisible behind; and a corrupt record produces a visible message with
a way forward.

## 3. Wi-Fi-only and metered enforcement — F5, F9

- **F5** — the service drain path never consults `downloadsAllowedNow`, so a queue restored after a
  restart or a service death resumes over mobile data with Wi-Fi-only on.
- **F9** — `meteredConnection` starts as `null` ("no active network") and `downloadsAllowedNow`
  treats null as allowed, which is exactly the first moments after process start.

Files: `download/Downloads.kt` (442, 609, `takeNext`), `download/DownloadService.kt` (132-160),
`data/settings/AppSettings.kt` (326, 1191-1201, 1691).

Done when: with Wi-Fi-only on, a queue interrupted on Wi-Fi does not resume on mobile data, and a
download tapped in the first second after a cold boot onto mobile data is refused.

## 4. DownloadService lifecycle — F4, F12

- **F4** — no `onTimeout`; targeting 36 means the 6-hour `dataSync` budget ends in a
  `RemoteServiceException` crash rather than a clean stop.
- **F12** — `promote()` is unguarded, so a refused `startForeground` takes the process down.

Files: `download/DownloadService.kt` (180-190 and the missing `onTimeout`), `download/DrainSupervisor.kt`.
The Play Console declaration half of POL-06 is in the policy list.

Done when: the shortened-timeout device test in F4 ends with the queue paused and the journal
intact, not a crash; and a background start that is refused leaves a recoverable queue.

## 5. Queue-restore crash guard — F13

`BoundedContextPersistence.restoreProjection` uses `it.song.queueEntryId!!`. A snapshot from an
older build with a null id throws inside the playback restore, which is a startup path.

Files: `playback/BoundedContextPersistence.kt:210`, `playback/PlaybackService.kt:7831-7837`.

Done when: a unit test feeds a snapshot with a null `queueEntryId` and restore completes.

## 6. Cleartext HTTP and a network security config — PB-01

The manifest allows cleartext for every host; the code that was supposed to narrow it
(`CleartextPolicy.kt`) only covers user-typed addresses, and the TV manifest and a comment in
`Upnp.kt` still describe the old `false` policy.

Files: `app/src/main/AndroidManifest.xml:105`, a new `res/xml/network_security_config.xml`,
`data/sources/CleartextPolicy.kt`, `playback/dlna/Upnp.kt:39` (stale comment),
`tv/src/main/AndroidManifest.xml:78` (keep consistent). No policy-slice finding covers this ground,
so it is one entry (PB-01) and one fix.

Done when: only the hosts that genuinely need plain HTTP are permitted by config, and the
per-request policy and the manifest agree.

## 7. Main-thread blocking at start — T13-A1-01, T13-A1-02

- **T13-A1-01** — `PlaybackService.onCreate` restores the queue with synchronous SharedPreferences
  reads and a JSON decode on the service main thread.
- **T13-A1-02** — `Application.onCreate` joins three startup threads before returning, so process
  start cannot reach the first frame until the slowest store is open.

Files: `playback/PlaybackService.kt` (1763, 2352, 7820-7825), `playback/BoundedContextPersistence.kt`
(132-145), `playback/LastPlayed.kt` (88-105), `Tune13Application.kt` (286-305).

Done when: a cold start trace shows no multi-hundred-millisecond block in either `onCreate`, and
`am start -W` TotalTime on a slow device is measurably closer to warm start. This one needs a
measurement before and after, not just a code review.

## 8. Download queue race and the API 26-28 storage dead end — F7, F10

- **F7** — `Downloads.init()` clears the in-memory maps under the lock after a restored journal; a
  tap in that window loses its job, and `persistPendingLocked` writes nothing before `prefs` exists.
- **F10** — on API 26-28, playlist auto-download silently does nothing when `WRITE_EXTERNAL_STORAGE`
  has not been granted.

Files: `download/Downloads.kt` (194-215, 334-336, 435-460), `download/PlaylistSync.kt` (359-364).

Done when: the F7 race test passes and an API 26-28 device shows a notification with a way to grant
storage instead of a silent no-op.

## 9. Credentials and user-supplied server URLs — PB-02, PB-03, PB-04

- **PB-02** — InnerTube and Tidal client constants are hardcoded; move them to `buildConfigField`s
  so rotation is a config change.
- **PB-03** — the Last.fm secret ships in the APK by necessity; either accept and document it, or
  move scrobbling behind `backend/`.
- **PB-04** — `sanitizeServerUrl` accepts `http://` for party servers; reject plaintext except for
  private-range hosts, and show scheme and host in the confirmation prompt.

Files: `data/innertube/potoken/PoTokenWebView.kt:443-444`, `data/canvas/TidalCanvas.kt:29`,
`app/build.gradle.kts:100-101`, `tv/build.gradle.kts:27`, `data/listentogether/JamInviteLink.kt:140-151`,
`data/listentogether/ListenTogether.kt:1749-1789`, `ui/screens/ListenTogetherScreen.kt:304, 341`.

Done when: no borrowed constant is edited to rotate it, and a `tune13://party/...?server=http://`
invite either refuses or names the scheme before the user accepts.

## 10. Sensitive permissions: UX and declarations — PB-05, F11

- **PB-05** — `SYSTEM_ALERT_WINDOW` is used purely as the background-activity-start exemption, and
  nothing tells the user that declining it costs them the lock-screen player.
- **F11** — the direct `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` intent is a Play policy risk.

Files: `app/src/main/AndroidManifest.xml:10, 21`, `ui/lockscreen/LockScreenAccess.kt:29-45`,
`ui/lockscreen/LockScreenAccessPolicy.kt:25-31`, `playback/background/BackgroundAccess.kt:131`.

Done when: the lock-screen setting explains what it needs and what happens without it, and a Play
build can use the settings-list intent instead of the direct request.

## 11. Small UI, leak and main-thread fixes — T13-A1-03, T13-A1-04, T13-A1-05, T13-A1-06, POL-10

- **T13-A1-03** — Replay's genre rows are clickable and do nothing.
- **T13-A1-04** — `MusicStreamVolume`'s `ContentObserver` is never unregistered (guard for the next
  host rebuild).
- **T13-A1-05** — `LosslessOutput`'s `AudioDeviceCallback` is never unregistered; make it consistent
  with `PlaybackService`'s, which does unregister.
- **T13-A1-06** — a missing download re-encodes the whole record on a UI read path.
- **POL-10** — the `Theme.BitChord.Car` style name and the YouTube Music source labels.

Files: `ui/replay/ReplayScreen.kt:232-238, 443-455, 473-481`, `ui/player/AndroidPlayerHost.kt:178,
438-455`, `playback/audio/LosslessOutput.kt:85`, `download/Downloads.kt:692-710, 1042-1060`,
`playback/PlayerConnection.kt:859`, `AndroidManifest.xml` (Car theme), `auth/YtMusicLoginScreen.kt`,
`data/sources/SourceKind.kt`.

## 12. Licence notices in the app — POL-08 (code half)

Generate `THIRD_PARTY_NOTICES` from the dependency set, ship it and show it in About; document the
librempeg/FFmpeg configure flags. The SF Symbols licensing question is a decision and stays in the
policy list.

Files: `NOTICE`, a new notices asset, the About/Settings screen, `native/ffmpeg/build.sh` (document
the flags).

## 13. Microphone disclosure before the permission prompt — POL-07

One screen that says what the microphone is for and that nothing is kept, shown before the runtime
prompt, with the feature still usable by manual search if the user declines.

Files: the recognition entry in `MainActivity.kt` / `ui/components/SongRecognitionDialog.kt`.

## 14. Audio focus ownership across the crossfade — PB-06 (verify first)

Not a fix yet: a device test. If pulling the headphones or taking a call 1 s into a crossfade leaves
the audible track unmanaged, give the incoming player ownership before it starts rather than at
handoff.

Files: `playback/PlaybackService.kt:4808-4890, 4829-4860, 8911-8965`.

## 15. Updater gated by installer source — POL-03 (only if Play happens)

Gate the GitHub update path on the installer source and use Play In-App Updates for a Play build;
leave the sideload path as it is. Also add a code comment that the ONNX model download is data, not
executable code, so a reviewer does not read it as the same clause.

Files: `data/AppUpdateChecker.kt:46-47, 113, 506, 521`, `AndroidManifest.xml:71`.

---

# Policy decisions (not fixes — these need Khaled, not a commit)

These cannot be closed by code. They are listed worst first and are the ones the final GO/NO-GO
line hangs on.

1. **POL-01 — stop downloading YouTube audio.** Removing the YouTube download path is the only
   compliant form; downloads can stay for LibriVox, podcast feeds and local files. It is a product
   decision and the biggest blocker to Play.
2. **POL-02 — stop minting PoTokens and walking InnerTube clients.** Removing both removes YouTube
   playback entirely, because the official API serves no streams. The real choice is: drop YouTube
   as a source, or stay off Play and accept the terms and takedown risk.
3. **POL-09 — stop capturing YouTube Music, Spotify and Discord credentials in a WebView.** Same
   fork in the road as POL-02: unauthenticated only, or not at all.
4. **POL-04 — publish a privacy policy.** Content only he can sign off (developer identity,
   contact, the data list, third parties, retention). Needed for Play and for the Drive OAuth
   scopes regardless.
5. **POL-05 — register for developer verification** with package `khaled.hassan.tune13` and the
   release certificate. Free limited-distribution account (50 devices) or $25 full account. This
   already gates new sideload installs in Indonesia, Singapore and Thailand and goes global in 2027.
6. **POL-06 (Play half) — the Play Console declarations** for `mediaPlayback` and `dataSync`, each
   with description, user impact and a demo video.
7. **POL-08 (SF Symbols half) — decide the icon set.** Replace the SF Symbols glyphs with icons
   drawn for the app, or get written confirmation that Android use is allowed. As it stands I would
   not ship that set on Play.
8. **POL-03 (umbrella) — is Play the goal at all?** The three questions at the end of slice 1
   (`ISSUES.md`, "Carried from the slices") are the same question in concrete form: Play or GitHub
   forever, willing to drop YouTube, and does he already have a verified developer identity.

Until 1 and 2 are answered, items 1-15 above are worth doing for the GitHub build, and none of them
makes the app publishable on Play.

---

# No action — already passing

- **POL-11** — target API 36 and 16 KB page alignment both verified on the published 1.18.15 APK.
  Nothing to fix; re-run the same two checks on every release, since a new prebuilt `.so` is the
  usual way the alignment breaks.

---

# Needs a device before it can be called fixed

- F1, F2, F14 — a real restore onto a second device.
- F3, F6 — force-stop mid-write, then check the MediaStore and the download folder.
- F4 — `adb shell device_config put activity_manager data_sync_fgs_timeout_duration 60000`.
- F5, F9 — queue on Wi-Fi, kill, resume on mobile data; and a cold boot straight onto mobile data.
- F7 — the race test (instrumented), not by hand.
- F10 — an API 26-28 device without the storage permission.
- PB-05, F11 — the deny paths for the overlay and battery-optimisation prompts.
- PB-06 — the crossfade interruption test written in the finding.
- T13-A1-01, T13-A1-02 — a cold-start trace and `am start -W` before and after.
