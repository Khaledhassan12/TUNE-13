# TUNE 13 — Architecture

Audit phase 1 (MAP) of the full audit requested on 28 December 2026.
Repository: `Khaledhassan12/TUNE-13`, branch `main`, commit `c2f56e086a344cc451c3897e7fcd0e2de44556f8`
("1.18.15: layout, navigation and download reliability"), versionCode 82, versionName 1.18.15.

Every statement below carries one label:

- **VERIFIED** — I ran a command and read its output (clone, file counts, greps, the onboarding
  analyzer script). The evidence is a command over this exact commit.
- **STATIC-ONLY** — I read the file or the manifest and am describing what it says. Nothing was
  built or executed.
- **NOT-TESTED** — behaviour I could not establish from the tree alone; stated so the later
  phases know it is still open.

Nothing in this document was produced by building, running, or installing the app. No Gradle
build, no lint, no test run happened in this phase (that is phase 2's job). Anything about
runtime behaviour is STATIC-ONLY inference from code, or marked NOT-TESTED.

Method: shallow clone of the repo (`git clone --depth 1`), then the tree was read with
`find`/`grep`/`sed`, package by package, plus a full read of both manifests, all seven Gradle
build files, the CI workflows, and the entry-point classes. File counts and language mix were
confirmed with `scripts/codebase_analyzer.py` from the `codebase-onboarding` skill.

---

## 1. Repository at a glance

**VERIFIED** — 1,864 files, 1,061 Kotlin files, 5 Java, 297 TypeScript, 25 C/C++, 18 Go,
7 Shell, 4 Python, 200 XML, 4 `AndroidManifest.xml` under `src` (plus one per flavor overlay).

| Top-level | What it is | Size on disk | Language |
|---|---|---|---|
| `app/` | The phone app (`khaled.hassan.tune13`), 705 Kotlin + 5 Java files, ~79 MB (includes 15 MB onnxruntime AAR + two .onnx models) | 79 MB | Kotlin, C++ (JNI) |
| `shared/` | Kotlin Multiplatform data layer used by the phone and by the desktop/web sibling: models, YouTube Music client, lyrics, sources, queue maths, party models | 2.2 MB | Kotlin (KMP: android + jvm) |
| `sharedUi/` | Compose Multiplatform UI shared with the desktop app: the player screen and its components | 3.0 MB | Kotlin (KMP: android + jvm) |
| `tv/` | Android TV app (`khaled.hassan.tune13.tv`, versionCode 42), 40 Kotlin files | 1.2 MB | Kotlin |
| `wearos/` | Wear OS companion (`khaled.hassan.tune13`, same id as the phone on purpose), 15 Kotlin files + shared `protocol/` | 616 KB | Kotlin |
| `web/` | Web player + browser extension + Electron desktop app (pnpm workspace: `app`, `desktop`, `extension`, `shared`) | 46 MB | TypeScript/React |
| `backend/` | "Listen Together" party server in Go (hub, party rooms, clock sync, codes, presence) + its tests | 296 KB | Go |
| `deploy/` | Cloudflare Workers port of the party server (`party-server-cf`) | 280 KB | TypeScript |
| `native/` | Native build inputs: `analyzer/` (beat/vocal analysis C++), `third_party/signalsmith-linear`, `ffmpeg/`, `onnxruntime/` build scripts | 568 KB | C/C++, shell |
| `docs/` | `PROXY.md`, `LYRICS_TRANSLATION.md`, `web-app-build-prompt.md` | 52 KB | Markdown |
| `tools/` | `design_system_check.py`, `download-process-death-test.sh` | 16 KB | Python, shell |

**STATIC-ONLY** — the phone app is the only Android artifact that shares code with the other
platforms: `app` depends on `:shared` and `:sharedUi` (`app/build.gradle.kts:302-303`), and both
of those are KMP modules whose `jvmSharedMain` source set is compiled into the Android target and
into a plain JVM target (`shared/build.gradle.kts`, `sharedUi/build.gradle.kts`). The desktop app
lives in `web/desktop` (Electron) and reuses the same modules through that JVM target.

---

## 2. Build and toolchain

**STATIC-ONLY**, all from the Gradle files.

- Gradle: Kotlin DSL everywhere. `settings.gradle.kts:18-20` names the project "TUNE 13" and
  always includes `:shared` and `:sharedUi`; `:app`, `:tv` and `:wearos` are included only when an
  Android SDK is found (`settings.gradle.kts:31-40`), so a machine with only a JDK builds the
  desktop targets.
- Repositories: `google()`, `mavenCentral()`, `jitpack.io` (`settings.gradle.kts:5-15`).
- Plugins: AGP 8.10.1, Kotlin 2.4.21 (android, multiplatform, jvm, compose, serialization),
  Compose Multiplatform 1.10.3 (`build.gradle.kts:68-76`).
- D8/R8 is overridden to `com.android.tools:r8:8.13.23` (`build.gradle.kts:32`). The comment
  explains why: AGP's bundled 8.10.9 miscompiles `NowPlayingScreen` in debug dexing and throws a
  VerifyError when the player composes. This is a documented workaround, not a stray pin.
- Version is single-sourced in the root file: `extra["tune13VersionCode"] = 82` and
  `extra["tune13VersionName"] = "1.18.15"` (`build.gradle.kts:44-45`), read by `:app` and `:wearos`.
  `tune13BetaSuffix` (`build.gradle.kts:66`) is the pre-release marker and is empty for a release.
- `:app` (`app/build.gradle.kts`): namespace and applicationId `khaled.hassan.tune13` (76, 89),
  compileSdk 37, minSdk 26, targetSdk 36 (78, 92-93), JVM 17, Compose on, `buildConfig` on.
- Two product flavors, `dev` (`khaled.hassan.tune13.dev`) and `prod` (146-156), exist only so a dev
  build can sit next to the shipped app. Three build types: `debug`, `release` (R8 on,
  `isShrinkResources`, `-dontobfuscate` via `proguard-rules.pro`), and `benchmark` (release
  behaviour signed with the debug key under `.benchmark`, 208-222).
- ABI splits for `armeabi-v7a`, `arm64-v8a`, `x86_64` plus a universal APK (118-127). A CI-only
  property `tune13.universalDebugOnly` disables the split for the debug workflow.
- Native build: `externalNativeBuild { cmake { path = "src/main/cpp/CMakeLists.txt" } }`
  (135-140). Sources: `bitperfect/` (USB Audio Class exclusive output over libusb) and `jni/`
  (analysis, mel, vocal, loopmix bridges).
- The phone carries the watch APK inside itself: a custom `BundleWearApk` task builds
  `:wearos` for the same flavor/build type, copies `Tune13Wear.apk` plus its SHA-256 into the
  phone's assets, and every variant wires it in (551-618). `-Ptune13.bundleWear=false` skips it.
- Release signing comes from `keystore.properties` (gitignored, see `keystore.properties.example`);
  without it the release build still completes, unsigned (18-21, 158-175).
- BuildConfig fields that come from `local.properties`/CI secrets: `LASTFM_API_KEY`,
  `LASTFM_SECRET`, `LISTEN_TOGETHER_SERVER` (default
  `https://bitchord-listen-together.onrender.com`), `ADDON_AUTH_URL`, `UPDATE_APK_PREFIX`
  ("TUNE-13-") (`app/build.gradle.kts:99-115`).
- `app`'s unit tests run with `isReturnDefaultValues = true` so `android.util.Log` calls in
  `TrackLog` do not fail the source-layer tests (248-258).

### CI (`.github/workflows`)

**STATIC-ONLY** — eleven workflows: `check.yml`, `debug-apk.yml`, `desktop.yml`, `web.yml`,
`deploy-backend.yml`, `extractor-drill.yml`, `extractor-versions.yml`, `upstream-sync.yml`,
`contributors-image.yml`, `update-contributors.yml`, `close-issue.yml`.

- `check.yml` runs on every push to `main` and on PRs: `./gradlew testDevDebugUnitTest`, then
  `./gradlew :shared:jvmTest`, plus a Go job (`go build`, `go vet`, `go test` in `backend/`).
  It does **not** run lint, does not build a release APK, and does not run the instrumented tests.
- `debug-apk.yml` has two jobs: a single debug APK, and `build-release-apk` (line 86) which builds
  the signed prod release APK, verifies it with `apksigner`, compares its version against the
  published `version.json`, and then publishes or replaces the `release-latest` GitHub release in
  place (lines 86-300). There is no separate "release" workflow: this is the release path.
- `desktop.yml` and `web.yml` cover `web/` only; `deploy-backend.yml` ships `backend/` to Render
  on changes under `backend/`.

---

## 3. Runtime entry points

### 3.1 Application class and startup order

**STATIC-ONLY** — `app/src/main/java/khaled/hassan/tune13/Tune13Application.kt` (435 lines),
registered as `android:name=".Tune13Application"` (`app/src/main/AndroidManifest.xml:102`).
`onCreate` is `Tune13Application.kt:69-298` and runs, in this order:

1. `AppIcon.migrateLegacy(this)` (75) — repairs the launcher alias state (one PackageManager read).
2. `AndroidStreamHooks.installEarly()`, `PlayerPlatform.install(AndroidPlayerHost(this))`,
   `AppUi.install(AndroidAppUiHost)` (78-80) — the platform hooks the shared UI module reads.
3. Logging policy (82-100): `DebugLog` sink to logcat on debug; on release Media3 logging is
   turned off, `android.util.Log` is stripped by R8, and `java.util.logging` is muted.
4. `ComposeUiFlags.isAdaptiveRefreshRateEnabled = false` (105) — a Samsung-specific workaround.
5. Shared-layer hooks: `SpotifyLibrary.auth`, `Innertube.appLanguage` (per-app locale),
   `LyricsTranslation.cacheDir` (107-115).
6. `authStore = AuthStore(this)` (120) — the encrypted cookie store; then the restored session is
   selected and pushed into `Innertube` (140-159).
7. `AppSettings.init(this, authStore)` (162), then `AddonAuth.init`, `LosslessOutput.init`,
   `ListenTogether.init` (168-176). These are on the main thread on purpose: they touch the same
   Keystore master key and must not race.
8. Two background threads opened and **joined before `onCreate` returns**:
   - `startup-init` (128-140): `SourceRegistry.init`, `FeedStore.init`, `AndroidStreamHooks.initInnerTubeX`,
     `CanvasCache.init`.
   - `startup-stores` (188-225): eleven stores, each wrapped in `StartupSteps.run(name) { }` so one
     failing store does not stop the rest — `ScrobbleRetry`, `KaraokeDevice`, `AutomixModels`,
     `SearchHistory`, `LastPlayed`, `BoundedContextPersistence`, `PartyPersonalQueueStash`,
     `OriginalVersion`, `AudioCache`, `SpotifyToken`.
   - `startup-records` (237-239): `Downloads.init(this)`.
9. `ListeningStats.init` and `ArtistFacts.init` (243-245), then a version-gated image-cache wipe
   (256-261).
10. `PlaylistSync.init` and `DriveBackup.init` (268, 276) — deliberately on the main thread because
    both register lifecycle observers, and `addObserver` off the main thread is what crashed
    1.18.12 on launch (comment at 269-275).
11. `initLastfm()` (278), `AndroidPresence.install` (280), `backgroundInit.join()` (281).
12. Off-thread fire-and-forget: orphaned download package/artwork reclamation (289-292) and
    `ScrobbleRetry.flushAsync()` (296).

`StartupSteps` is `app/src/main/java/khaled/hassan/tune13/StartupSteps.kt` (43 lines): catches
`Exception` per step, logs, and continues; deliberately not `Throwable`.

**NOT-TESTED** — the real cost of this sequence on a cold start (it is one of the things phase 2's
baseline and phase 5's emulator run should measure).

### 3.2 Activities

**STATIC-ONLY**, from the manifest.

| Component | Where | Notes |
|---|---|---|
| `MainActivity` | `.MainActivity`, `AndroidManifest.xml:214-399` | `exported=true`, `launchMode=singleTask`, config changes handled in-process. 12 intent filters: launcher/MAIN (220), `MUSIC_PLAYER` (239), `MEDIA_PLAY_FROM_SEARCH` (251), `music.youtube.com` links (277), `youtu.be` links (295), two `autoVerify` App Links on `khaledhassan12.github.io/invite/...` (307, 320), a legacy `bitchord.kushagrasingh.in` invite link (334), the `tune13://party` deep link (345) and its NFC twin (362), `SEND text/plain` share (376), and `VIEW` of audio files (389). |
| `LockScreenActivity` | `.ui.lockscreen.LockScreenActivity`, `AndroidManifest.xml:203-212` | `exported=false`, `showWhenLocked`, `singleInstance`, own task affinity, excluded from recents. |
| 34 `activity-alias` entries | `AndroidManifest.xml:418-895` | One enabled alias (`LauncherDefault`) plus 33 disabled ones, one per icon style; they are the icon picker's mechanism, all targeting `MainActivity`. |

`MainActivity` code (`MainActivity.kt`, 7,141 lines): class at 503, `onCreate` at 504-574
(edge-to-edge, three deep-link consumers before composition, `setContent { Tune13Theme { ... } }`),
`dispatchKeyEvent` at 584 (USB DAC volume keys), `applyPerformanceMode` at 592,
`onNewIntent` at 612-620 (re-consumes the three deep links). The whole UI tree is the
`Tune13App` composable at 625-4691, which draws the tabs, the routes and the player sheet.

### 3.3 Services

**STATIC-ONLY**, from the manifest plus the class headers.

| Service | Manifest | Type | Role |
|---|---|---|---|
| `.playback.PlaybackService` | 898-907 | `mediaPlayback`, exported, `MediaLibraryService` + `MediaSessionService` + legacy `MediaBrowserService` filters | The player. 13,126 lines. |
| `.download.DownloadService` | 946-949 | `dataSync`, not exported | Foreground service that drains the download queue; owns no state (queue lives in `Downloads`), stops itself via `DrainSupervisor`. |
| `.wear.WearCommandService` | 914-932 | exported | Wearable Data Layer message/channel receiver for the watch (`/tune13/command`, `/tune13/stream`). |
| `.data.listentogether.JamTapHostService` | 155-165 | exported, guarded by `BIND_NFC_SERVICE` | NFC Host Card Emulation so a tap joins a party. |
| `.widget.PlaybackTile` | 1027-1036 | exported, guarded by `BIND_QUICK_SETTINGS_TILE` | Quick-settings tile. |
| `androidx.work.impl.foreground.SystemForegroundService` | 954-957 | `dataSync` | WorkManager's own foreground service (used by `DownloadRecoveryWorker`, `PlaylistSync`). |

### 3.4 Receivers and providers

**STATIC-ONLY**, from the manifest.

- Receivers: `androidx.media3.session.MediaButtonReceiver` (934-940, exported),
  `.download.PlaylistSyncApproval` (960-962), `.widget.MediaWidgetSquare` (989-999),
  `.widget.MediaWidgetWide` (1001-1011), `.widget.MediaWidgetPill` (1014-1024),
  `.widget.MediaWidgetActions` (1039-1041). Debug builds add `.download.DownloadTestReceiver`,
  exported but guarded by `android.permission.DUMP` (`app/src/debug/AndroidManifest.xml`).
- Providers: `androidx.startup.InitializationProvider` with WorkManager's default initializer
  removed (968-977), `androidx.core.content.FileProvider` (1058-1066),
  `.playback.CarArtworkProvider` (1073-1076, exported, serves notification artwork to Android Auto).
- Other meta-data: Samsung ongoing-activity flag (131), Android Auto app descriptor (168-170),
  Car theme (171), Cast `OPTIONS_PROVIDER_CLASS_NAME` → `playback.cast.CastOptionsProvider` (1079-1081).

### 3.5 Permissions

**STATIC-ONLY** — `app/src/main/AndroidManifest.xml:5-94`, with the stated reason from the
surrounding comments:

| Permission | Line | Purpose in this app |
|---|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | 5, 7 | streaming, artwork, per-network quality ceiling |
| `WAKE_LOCK` | 8 | playback with the screen off |
| `SYSTEM_ALERT_WINDOW` | 10 | lock-screen player starting from the background |
| `FOREGROUND_SERVICE`, `..._MEDIA_PLAYBACK`, `..._DATA_SYNC` | 11, 12, 14 | player and download services |
| `POST_NOTIFICATIONS` | 15 | media notification, downloads |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 21 | Settings → Performance, asks Android's own battery question |
| `VIBRATE` | 25 | haptics |
| `MODIFY_AUDIO_SETTINGS` | 29 | audio focus/effects |
| `RECORD_AUDIO` | 32 | song recognition and voice search |
| `NFC` (+ optional `nfc`, `nfc.hce` features) | 42-47 | party join by tap |
| `BLUETOOTH_CONNECT` (and `BLUETOOTH` capped at API 30) | 56-64 | Bluetooth output state readout |
| `REQUEST_INSTALL_PACKAGES` | 71 | installing/updating the watch app from the phone |
| `READ_MEDIA_AUDIO` (and `READ_EXTERNAL_STORAGE` ≤32, `WRITE_EXTERNAL_STORAGE` ≤28) | 74-86 | local music library and saving downloads to Music |
| `READ_PHONE_STATE` | 92-94 | **explicitly removed** with `tools:node="remove"` |

`android:usesCleartextTraffic="true"` is set in the main manifest (105) and again in the dev
flavor (`app/src/dev/AndroidManifest.xml`). **STATIC-ONLY** — the runtime policy that keeps this
from meaning "HTTP anywhere" is `data/sources/CleartextPolicy.kt`: prod builds allow cleartext only
to localhost, private ranges (192.168/16, 10/8, 172.16/12, 100.64/10, IPv6 ULA) and `.local`
names; dev builds allow any host. Every user-typed server address (addons, WebDAV, party server)
is checked through it. There is no `network_security_config.xml`; the check is in code.

Other application attributes worth knowing (`AndroidManifest.xml:101-114`): `allowBackup=true`
with `backup_rules.xml` + `data_extraction_rules.xml`, `localeConfig`, `supportsRtl=true`,
`appCategory="audio"`, and a `profileable` element for release profiling.

---

## 4. UI layer

### 4.1 Navigation

**STATIC-ONLY** — `app/src/main/java/khaled/hassan/tune13/ui/navigation/`.

- `AppNavigator.kt` (188 lines) holds the single back stack. `AppRoute` (18-73) is a sealed
  interface of 18 object routes (Settings, KhaLedHassan, AccountScrobbling, Sources,
  ListenTogether, WearOs, Connect, Equalizer, Replay, History, Discord, Spotify, Downloads,
  Audiobooks, DriveBackup, DriveDevices, Moods, EqualizerPresets) and 4 parameterised ones
  (`LibraryShowAll`, `ArtistShelf`, `SettingsSection`, `SettingsChoice`). `RouteEntry` (75) records
  a route with the depth of the album/artist/playlist stack at push time; `class AppNavigator`
  (92-170) interleaves that stack with the detail stack so back closes exactly the page on top.
  `AppDestination` (172-188) is the key the page switcher animates between.
- Album, artist and playlist pages are **not** routes: they live on
  `MainViewModel.detailStack` and are loaded/updated in place (comment at `AppNavigator.kt:10-16`).
- Bottom bar: six possible tabs, defined once in `data/settings/BottomTabs.kt` (HOME, EXPLORE,
  RADIO, LIBRARY, BOOKS, SEARCH with fixed numbers 0-5 and an `ORDER` that puts BOOKS before
  SEARCH). `ui/navigation/BottomTabCatalog.kt` maps each to its label resource and icon;
  `ui/navigation/BarTabs.kt` turns the enabled set into the bar and keeps the selected tab on it.
  Tab numbers are constants in `MainActivity.kt:5140-5145`.
- The page switch itself is a `when (selectedTab)` inside `Tune13App`
  (`MainActivity.kt:3637-3990`): HOME → `HomeScreen`, EXPLORE → `ExploreScreen` or
  `MoodGenrePlaylistsScreen`, SEARCH → `SearchScreen`, RADIO → `MixesScreen`, BOOKS →
  `AudiobooksScreen`, LIBRARY → `LibraryScreen`.

### 4.2 Screens and routes

**STATIC-ONLY** — `app/src/main/java/khaled/hassan/tune13/ui/screens/` (24 files, 19,249 lines) and
the route switch in `Tune13App` (`MainActivity.kt:3125-3340`).

| Screen file (lines) | Opened as | Drawn at |
|---|---|---|
| `HomeScreen` (inside MainActivity) | HOME tab | `MainActivity.kt:3637` |
| `ExploreScreen` (in MainActivity) | EXPLORE tab | 3759 |
| `MixesScreen` (in MainActivity) | RADIO tab | 3955 |
| `SearchScreen` (in MainActivity) | SEARCH tab | 3769 |
| `LibraryScreen` (in MainActivity) | LIBRARY tab | 3990 |
| `DetailScreen.kt` (2,581) | album / artist / playlist / remote library page | 3520 |
| `AudiobooksScreen.kt` (2,075) | BOOKS tab and the Audiobooks route | 3980, 3260 |
| `SettingsSheet.kt` (3,969) | Settings route | 3340 |
| `EqualizerScreen.kt` (939) | Equalizer route | 3321 |
| `ListenTogetherScreen.kt` (1,356) + `ListenTogetherSheets.kt` (1,131) | party route | 3305 |
| `SourcesScreen.kt` (1,242) | Sources route | 3272 |
| `AccountAndScrobblingScreen.kt` (462) | account route | 3231 |
| `WearOsSettings.kt` (346) | Wear OS route | 3287 |
| `ConnectSettings.kt` (199) | Connect route | 3289 |
| `DriveBackupScreen.kt` (465), `DriveDevicesScreen.kt` (114) | backup routes | 3291, 3299 |
| `DiscordScreen.kt` (884) | Discord route | 3222 |
| `SpotifyLibraryScreen.kt` (191), `SpotifyCanvasAuthScreen.kt` (180) | Spotify route / canvas sign-in | 3207 |
| `FeedsScreens.kt` (771) | podcast feeds inside the books area | — |
| `HistoryScreen.kt` (164), `KhaLedHassanScreen.kt` (408) | history route, profile route | 3138, 3125 |
| `LocalFolder.kt` (964) | device-folder pages | — |
| `KaraokeAlert.kt`, `DriveBackupAlerts.kt`, `SignatureApiEditor.kt`, `PartyServerEditor.kt`, `LibraryPhoneParts.kt` | alert/dialog hosts used by the screens above | — |

The player is not a route. `PlayerSheet` (`MainActivity.kt:5554-5887`) and `PlayerSheetHost`
(`6768-6986`) present `NowPlayingScreen` (from `:sharedUi`) as a bottom sheet over whatever is on
screen, driven by `MediaController` state rather than by navigation.

**Overlays.** `AppOverlays.kt` (1,623 lines) holds the app-level host (`internal fun AppOverlays`
at 616) plus the state object that tracks every open dialog and sheet: song actions, browse
actions, addon/source editors, proxy editor, playlist pickers, download manager, song info, cast
dialog, DAC volume HUD, update dialog, account alerts, language dialogs, home-layout editor and
more. `MainActivity` also defines the hosts for sign-in (`SignInAndStorageHost` 4693, Google
sign-in WebView 6362, Last.fm 5320), the update dialog (5203), artist picker (5292), home layout
editor (5404) and song recognition (7127).

### 4.3 Design system and shared UI

**STATIC-ONLY**

- `app/ui/components/` — 47 files, 17,275 lines: frosted/glass chrome (`FrostedTopBar`,
  `GlassNavBar`, `FloatingBottomBar`, `LiquidGlass`, `BottomFadeScrim`, `TopFadeBlur`), iOS-style
  controls (`IosSwitch`, `IosMenu`, `ContinuousCornerShape`, `HeldContextMenu`), the mini player,
  the luck card and its reveal, the recognition dialog, the audio-pipeline dialog, the queue and
  playlist pickers, and the download manager sheet.
- `app/ui/player/` — 14 files: `AndroidPlayerHost` (the Android implementation of the shared
  `PlayerPlatform`), `NowPlayingScreen` host glue, canvas artwork, lyrics share (card, video,
  sheet), music video, book player, audio output picker.
- `sharedUi/` — the Compose Multiplatform half: `ui/player/` (46 files, the player screen and its
  pieces), `ui/components/`, `ui/theme/`, `ui/icons/`, `ui/screens/` (10 files), `ui/haptics/`,
  `ui/text/`. Android-specific pieces live in `androidMain`, desktop ones in `jvmMain`.
- `app/ui/lockscreen/` — `LockScreenActivity`, `LockScreenPlayer` (1,148), `LockScreenController`,
  `LockScreenAccess` + policy.
- `app/ui/replay/` and `app/ui/replay/year/` — the Replay stories and their year variants.
- Theme: `app/ui/theme/` plus `res/values/themes.xml`, `colors.xml`, `dimens.xml`; per-locale
  `values-b+ar+EG`, `values-b+zh+Hant`, 20 more locale folders, `values-night`, `values-v31`.

---

## 5. View-model layer

**STATIC-ONLY** — `app/src/main/java/khaled/hassan/tune13/ui/MainViewModel.kt`, 4,445 lines,
`class MainViewModel(app: Application) : AndroidViewModel(app)` at 125.

It is one view model for the whole app, organised by feature block rather than by screen:

| Block | Representative members (line) |
|---|---|
| Sign-in state | `signedIn` (130-131), `loadChannels` (3853), `selectChannel` (3876), session/web-sign-in handoff `onWebSession` (3897), `prepareWebSession` (3926), `commitWebSession` (4034) |
| Home / Explore / Mixes | `home` (133), `loadHome` (1933), `refresh` (1799), `loadExplore` (1818), `loadMixes` (1835), `loadTopPicks` (2053), home chips (167-185, 2272-2380) |
| Search | `query` (230), `results` (233), `runSearch` (2747), typeahead (2930), suggestions (2904), addon search (2631), library search (2687), paging (2839) |
| Library and playlists | `loadLibrary` (2388), `loadLibrarySongs` (2687), playlist CRUD (1010-1634), like/dislike (775-873) |
| Detail stack | `openDetail` (3221), `retryDetail` (3216), `collectSongs` (3822), `closeDetail` (3839), `clearDetail` (1928), `takePlaybackContext` (3774) |
| Lyrics | `loadLyrics` (449), provider selection (551-632) |
| History | `loadHistory` (2442), `removeFromHistory` (2462) |

The view model owns the **detail stack** (album/artist/playlist pages) and the search pipeline; it
does not own playback. Playback state comes from the service through `MediaController`, wrapped by
`playback/PlayerConnection.kt` (1,106 lines), which exposes the controller, the queue snapshot and
the session-command plumbing to Compose and translates `SessionCommand`s such as queue refresh.

---

## 6. Playback subsystem

**STATIC-ONLY** — `app/src/main/java/khaled/hassan/tune13/playback/` (75 files including
subpackages, 35,783 lines at the top level alone). This is the largest and most stateful part of
the app.

### 6.1 The service and its session

- `class PlaybackService : MediaLibraryService()` at `playback/PlaybackService.kt:353`; `onCreate`
  at 1763; the session is built at 2458-2470 as a `MediaLibrarySession` over a
  `StableSessionPlayer` facade, with `setPeriodicPositionUpdateEnabled(false)` (Android Auto
  redraw) and reserved Previous/Next slots (2472-2498).
- `onGetSession` 9755, `onTaskRemoved` 9767 (honours the "stop on swipe away" setting),
  `onDestroy` 9783-9820 (releases receivers, cast, DLNA, Bluetooth tracker, audio-effect session).
- The media-session callback class starts at 10869 (`onConnect`), and the controller facade
  overrides playback state, device volume and commands at 10263-10425 (so Cast and USB DAC output
  look like a normal player to the system).
- Two `ExoPlayer` instances exist at all times — `player` (754) and `spare` (788) — with two of
  every audio processor (`SpatialAudioProcessor`, `EqualizerProcessor`, `TransitionFilterProcessor`,
  `LoudnessProcessor`, `KaraokeProcessor`, 810-829) so the next track can be prepared and
  crossfaded on the other deck. `CrossfadeController` (4,573 lines) drives that handover.
- `StableSessionPlayer.kt` (413) is the stable facade the session talks to; it survives deck
  swaps, Cast takeovers and player rebuilds.

### 6.2 Audio path

**STATIC-ONLY** — from imports and class names, not from a run.

- Media3 ExoPlayer with `DefaultMediaSourceFactory`, a custom `DefaultRenderersFactory` that adds
  `FfmpegAudioRenderer` last (so a platform codec always wins), `DefaultAudioSink` via
  `PrecisionAudioSink`, `SilenceSkippingAudioProcessor`, and a custom `LoadErrorHandlingPolicy`
  (5511).
- DSP chain in `playback/audio/` (9 files) + `playback/audio/bitperfect/` (11 + `usb/`): equalizer,
  spatial audio, loudness normalization, transition filter (crossfade filter), karaoke vocal cut,
  and the bit-perfect path — `BitPerfectOutput`, `BitPerfectAudioSink`, `BitPerfectRoutingSink`,
  a USB Audio Class driver over libusb (`app/src/main/cpp/bitperfect/`) and `DacVolume` with its
  own key handling in `MainActivity.dispatchKeyEvent` (584).
- Outputs: `AudioRouting.kt` (305) and `AudioOutputStatus.kt` (597) track the route (speaker,
  wired, Bluetooth, USB DAC); `playback/audio/bluetooth/` reads codec telemetry; `playback/cast/`
  (Cast controller, sink, stream) and `playback/dlna/` provide remote speakers; `playback/dsd/`
  adds DSF/DFF extraction.
- `playback/smart/` (6 files in `app`, 6 more in `:shared`) is Automix: beat/downbeat analysis,
  `LoopMix`, `TransitionPlanner` (1,868 in `:shared`), `TransitionPolicy`; the ONNX models are
  `app/src/main/assets/beat_this_final0_q8.onnx` and `vocals_umxhq_int8.onnx`, deliberately **not**
  packaged (`ignoreAssetsPattern` excludes `*.onnx`, `app/build.gradle.kts:85`) and downloaded on
  first use by `AutomixModels`.
- `playback/karaoke/` — vocal/stem separation (`StemSeparator`, `VocalCut`, `KaraokeFft`) with the
  four-stem engine chosen per device by `KaraokeDevice`.

### 6.3 Queue, buffering and caching

| Concern | Files (lines) |
|---|---|
| Queue construction and context | `:shared` `playback/QueueBuilder.kt` (130), `QueueTimeline.kt` (317), `QueueWindow.kt` (649), `ContextRegistry.kt` (492); `app` `QueueCoordinator.kt` (204), `QueueShuffle.kt` (564), `BoundedQueuePlanner.kt` (167), `BoundedQueueEdits.kt` (115), `QueueHistory.kt` (45) |
| Queue persistence / restore | `BoundedContextPersistence.kt` (664), `BoundedContextRequests.kt` (198), `StandbyQueueTransfer.kt` (62), `PartyPersonalQueueStash.kt` (189) |
| Read-ahead and cache | `AudioCache.kt` (2,477) — a Media3 `SimpleCache` plus read-ahead; `SmartTrackBuffer.kt` (2,442) and `SmartBufferFetcher/Handover/Protocol` for partial-range buffering; `DynamicLruCacheEvictor.kt` (149); `ChunkedDataSource.kt` (211) |
| Stream choice and fallback | `StreamChoice.kt` (206), `StreamContainer.kt` (177), `PlaybackFallback.kt` (86), `DirectSourceGate.kt` (282), `QualityUpgrade.kt` (865) |
| Party sync | `PartySync.kt` (1,185), `data/listentogether/` (9 files, 2,688 lines), `:shared` party models and `ServerClock` |
| Extras | `SponsorBlockClient.kt` (142), `SleepTimer.kt` (94), `Autoplay.kt` (120), `MusicOnlyPlayback.kt` (198), `LastPlayed.kt` (209), `OriginalVersion.kt` (86), `MusicLink.kt` (176), `PlaybackTracker` in `data/innertube/` (287) |

### 6.4 Downloads

**STATIC-ONLY** — `app/src/main/java/khaled/hassan/tune13/download/` (22 files, 6,878 lines).

- `Downloads.kt` (2,234) is the queue and the record: `init` (194), `enqueue` (409), `cancel`
  (523), `cancelAll` (546), `delete` (701), `getDownloadedSongs` (1060), plus the saved-collection
  model and orphan reclamation. State is in `SharedPreferences("tune13_settings")` plus JSON blobs,
  files under `filesDir/downloads` (`DownloadStore.kt:542`).
- `DownloadService.kt` (301) is a `dataSync` foreground service that owns no state; `DrainSupervisor`
  (142) decides when it stops; `DownloadRecoveryWorker` (87) + `RecoveryScheduleState` (30) +
  `DownloadRequestRules` (28) are the recovery path added in 1.18.15.
- Offline packaging: `OfflineDash.kt` (327), `OfflineHls.kt` (91), `ManifestFile.kt` (201),
  `Mp4Boxes.kt` (112), `Mp4Sidx.kt` (101), `DownloadSession.kt` (249), `Downloader.kt` (392),
  `PendingDownload.kt` (100), and the taggers `MediaTagger.kt` (493), `Mp4Tagger.kt` (263),
  `FlacTagger.kt` (252), `WebmTagger.kt` (194), `LyricsTag.kt` (163).
- `PlaylistSync.kt` (512) is the scheduled "keep playlists updated" job (WorkManager, initialised
  in `Tune13Application`, approved through `PlaylistSyncApproval` receiver).

---

## 7. Data layer and the end-to-end data flow

### 7.1 Models

**STATIC-ONLY** — `:shared` `commonMain/.../data/model/`: `Models.kt` (815 lines: `Song`,
`HomeShelf`, `SearchResult`, `ArtistRef`, `QueueEntryIdentity`, `PlaybackSourceType`, artwork
helpers), `HomeLayout.kt` (107), `PlaylistOrder.kt` (69), `SpotifyMatch.kt` (18), `TopPicks.kt`
(155), `VersionTimeMap.kt` (47). These are the types both the phone and the desktop use, and they
have no Android dependency by design (`shared/build.gradle.kts` comment).

### 7.2 YouTube Music client (the primary catalogue)

**STATIC-ONLY** — `:shared` `jvmSharedMain/.../data/`:

- `Innertube.kt` (1,390) — the youtubei client. `WEB_REMIX` against
  `https://music.youtube.com/youtubei/v1` for browse, search, library and playlist mutation;
  authenticated calls are signed with Google's SAPISIDHASH derived from the stored cookie (no
  long-lived token). Language and region come from the app locale
  (`Innertube.appLanguage`, `LocaleTags.ytHl/ytGl`).
- `InnertubeParser.kt` (1,958) — response parsing into the app's models.
- `StreamResolver.kt` (1,345) — turns a video id into a playable URL, including the cipher and
  `n`-throttling problem; `InnerTubeXResolver.kt` (559) is the InnerTubeX path (client catalog,
  cipher tiers) and `PlayerClient.kt` (161) the player-request side; `potoken/` (5 files) mints a
  PoToken (a JS VM on the phone is `app/data/innertube/potoken/PoTokenWebView.kt`, 491).
- `YtMusicRepository.kt` (1,341) — the repository the app actually calls: home feed, search,
  browse, library, playlists, like/dislike, subscriptions, moods/genres, history, queue sources.
- `TrackMatcher.kt` (1,028) — decides whether another source has "the same recording", used by
  source substitution and quality upgrade.

### 7.3 Other sources

**STATIC-ONLY** — `app/data/sources/` (14 files, 4,532 lines):

- `SourceKind.kt` (202) — the closed set of source kinds with their rank: `ADDON` (rank 0),
  `CUSTOM_MODULE` (0), `MODULE`, `JIOSAAVN`, `YOUTUBE`; each carries whether it needs a server,
  can serve lossless, and is worth prefetching.
- `MusicSource.kt` (162) — the interface: `health()`, `search()`, `stream(trackId, StreamRequest)`;
  `StreamRequest` is `Lossless` / `Capped(maxKbps)` / `Best`.
- `SourceRegistry.kt` (678) — stored `SourceConfig` list in an encrypted store, `init` (158),
  `active()` (237), `activeForPlayback()` (361), `identify(url)` (536), add/update/remove/reorder.
- `SourceResolver.kt` (1,639) — the one place a track becomes an openable stream: quality tier from
  the connection (`requestForNow` 55, `requestForDownload` 96), source order, substitution
  (`substituteForYouTube` 286), YouTube fallback (492), prefetch (533) and upgrade (598, 750).
- Implementations: `AddonSource.kt` (550, plain-HTTP addon servers, `addon/` 5 files for auth and
  manifest), `ModuleSource.kt` (602 + `module/` 8 files: QuickJS sandboxed JS module indexes),
  `JioSaavnSource.kt` (109 + `data/jiosaavn/JioSaavnService.kt` 250), `YouTubeSource.kt` (75),
  `FeedSource.kt` (75, podcasts/audiobooks), `LibriVoxSource.kt` (104).
- `DeviceCodecs.kt` (168) asks the device which codecs it can decode, so a source is only asked for
  something this phone can play.

### 7.4 End-to-end flow

**STATIC-ONLY** — traced through the call sites named above.

1. **Catalogue.** `MainViewModel` calls `YtMusicRepository` (search, home, browse, library) and
   `SourceRegistry`/`AddonSource` for user sources; rows land in `StateFlow`s that the screens
   collect. Search paging and caching live in the view model (2747-3038).
2. **Queue.** A play action goes to `PlaybackService` through `MediaController`/session commands.
   The service builds a queue from `QueueBuilder`/`QueueTimeline`/`ContextRegistry` (shared), keeps
   a bounded window (`BoundedContextRequests`/`Persistence`), and stores each track as a `Song`
   serialized into the `MediaItem`.
3. **Resolution.** When a `MediaItem` is opened, the player's `ResolvingDataSource` asks
   `AudioCache` for bytes; `AudioCache` asks `SourceResolver` (and through it `StreamResolver` for
   YouTube) for a `SourceStream`, writes the bytes to the `SimpleCache`, and hands them to
   ExoPlayer. Quality upgrade and cross-source substitution happen at this layer, not in the UI.
4. **Download.** `Downloads.enqueue` puts the song in the queue; `DownloadService` drains it,
   resolving through `SourceResolver.forDownload`, writing the file with the right tagger, and
   recording it in `Downloads`. `AudioCache` and `Downloads` know about each other so a downloaded
   copy is preferred over the network.
5. **Sign-in.** `YtMusicLoginScreen` (WebView) → `MainViewModel.prepareWebSession`/`commitWebSession`
   → `AuthStore` (encrypted prefs) → `Innertube.cookie`, which the service also restores at
   `PlaybackService.onCreate` (1766-1768).

### 7.5 Feature data modules

**STATIC-ONLY**, sizes from `wc -l`:

| Module | Files | What it holds |
|---|---|---|
| `data/settings/` | 5 (3,775) | `AppSettings.kt` (3,385) — every user setting, in `SharedPreferences("tune13_settings")` as `StateFlow`s; `BottomTabs`, `HiddenTabReminder`, `SearchHistory`, `SmartBufferingPreference` |
| `auth/` | 13 (1,725) | `AuthStore`, `EncryptedPrefs` (Android Keystore), `AccountSessions`, account-transition journal, the YouTube/Discord/Spotify sign-in WebViews |
| `data/lyrics/` (`:shared`) | 27 | provider clients (Genius, LrcLib, KuGou, LyricsPlus, Bini, SimpMusic, TTML, YouTube), `LyricsRepository`, translation, LRC writing; `app/data/lyrics/EmbeddedLyrics.kt` reads tags |
| `data/scrobbling/` | 7 (1,794) | Last.fm and ListenBrainz, with the durable retry queue (`ScrobbleRetry`) |
| `data/listentogether/` | 9 (2,688) | party client: socket, server clock, invite links, NFC taps; `:shared` models |
| `data/canvas/` | 11 (2,585) | Spotify Canvas fetch/cache and the token path |
| `data/stats/` | 6 (2,496) | listening statistics behind Replay and Nerd Stats |
| `data/backup/` | 4 (1,384) | Google Drive backup (`DriveAuth`, `DriveBackup`) |
| `data/webdav/` | 6 (1,124) | WebDAV server browser and streaming |
| `data/smb/` | 5 (467) | SMB2/3 shares via SMBJ (`SmbDataSource`, cover fetcher) |
| `data/audiobooks/`, `data/feeds/`, `data/podcasts/` | 9 + 2 + 2 (2,323) | LibriVox books, user podcast feeds, index search |
| `data/shazam/` | 6 (1,260) | song recognition against Shazam's public endpoint |
| `data/remote/`, `connect/` | 6 + 5 (800 + 1,394 in `connect`) | the desktop "Connect" WebSocket server and its protocol |
| `data/discord/` + `:shared` `com/my/kizzy/` | 3 + 20 | Discord Rich Presence over the gateway WebSocket |
| `data/proxy/` (`:shared`) | 2 (624) | proxy config and router used by all HTTP |
| `data/presence/`, `data/luck/`, `data/spotify/` | 1, 2, 1 | public "apps open now" count, the luck card, local Spotify playlist store |

---

## 8. Cross-cutting concerns

### 8.1 Threading

**STATIC-ONLY.** Three patterns coexist:

- **Coroutines** everywhere in the data layer and the service (`viewModelScope`, a service
  `scope`, `Dispatchers.IO`), with `Mutex`/`StateFlow` for shared state.
- **Plain threads at startup only**: `startup-init`, `startup-stores`, `startup-records`
  (`Tune13Application.kt:128, 188, 237`), joined before `onCreate` returns.
- **Two raw `Thread`s or handlers** would be an audit finding; the 1.18.15 notes say no new raw
  thread or lifecycle observer was added. That is a claim to verify in phase 3, not something this
  document establishes.

`StartupSteps` isolates each store's initialisation; `DrainSupervisor` closes the
enqueue-during-shutdown race in downloads; `QueueCoordinator`/`QueueShuffle` serialise queue edits
on the service side.

### 8.2 Persistence

**STATIC-ONLY**, from `getSharedPreferences` call sites and directory construction:

| Store | Where |
|---|---|
| Settings, search history, downloads record | `SharedPreferences("tune13_settings")` (`data/settings/AppSettings.kt`, `SearchHistory.kt`, `download/Downloads.kt`) |
| Session cookies / accounts | encrypted preferences (`auth/EncryptedPrefs.kt`, Android Keystore) |
| Music video, Replay, widget snapshot, USB volume, InnerTubeX player config | `music_video`, `replay_year`, `tune13_widget`, `tune13_usb_volume`, `innertubex_player_config` |
| Downloaded audio | `filesDir/downloads` (`download/DownloadStore.kt:542`) |
| Artwork cache | `cacheDir/image_cache` (`Tune13Application.kt:302-305`, 100 MB) |
| Canvas clips | `cacheDir/canvas` (`data/canvas/CanvasCache.kt:48`) |
| Song cache | `AudioCache`'s own Media3 `SimpleCache` directory (initialised in `Tune13Application`) |
| Queue snapshot, last played, party stash, original-version marks | their own stores, each `init`-ed at startup |

### 8.3 Updates and releases

**STATIC-ONLY** — `data/AppUpdateChecker.kt` (559) reads the GitHub `release-latest` release,
picks the asset by `BuildConfig.UPDATE_APK_PREFIX` ("TUNE-13-"), compares against `version.json`,
and treats a `-suffix` version as a pre-release. `data/ReleaseNotes.kt` (72) renders the notes.
The APK is installed through `REQUEST_INSTALL_PACKAGES` (and on a watch through `libadb-android`
over Wireless debugging, `wear/WatchInstaller.kt`, 420 lines).

### 8.4 Logging and diagnostics

`data/DebugLog.kt` (`:shared`) with a sink installed only on debug; `data/TrackLog.kt` (321) logs
every source-layer decision; `:shared` `data/NerdStats.kt` (472) collects the audio pipeline
readout shown in `ui/components/AudioPipelineDialog.kt` (1,040); `TelemetryProvenance` marks
measured vs derived values.

---

## 9. Dependencies

**STATIC-ONLY** — `app/build.gradle.kts:301-502`, grouped as the file groups them:

- **Compose**: BOM 2024.12.01, `foundation` pinned to 1.10.0 (needed by the iOS-style overscroll),
  material3, material-icons-extended, activity-compose 1.9.3, navigation-compose 2.8.5,
  lifecycle 2.8.7 (+ `lifecycle-process`), `work-runtime-ktx` 2.10.1, core-ktx 1.15.0,
  appcompat 1.7.0, webkit 1.14.0.
- **Media3 1.11.1**: exoplayer, session, common, datasource-okhttp, transformer, effect,
  exoplayer-hls, exoplayer-dash.
- **Images**: Coil 3.0.4 (compose, network-okhttp, svg), `androidx.palette`, Jetpack SF Symbols
  1.1.1 (transitive off).
- **UI effects**: Haze 1.3.1 (+ materials), `richtext-ui-material3` 0.20.0 for release notes,
  zxing core 3.5.3 for the party QR.
- **Network**: Ktor 3.5.2 (client core/okhttp/content-negotiation/json/websockets, server cio +
  websockets for Connect), kotlinx-serialization-json 1.11.0.
- **YouTube**: `innertubex-android:v0.14.0` (MetrolistGroup), NewPipeExtractor v0.26.3 as a
  **stripped jar** with its `Utils` removed (a patched copy lives at
  `app/src/main/java/org/schabi/newpipe/extractor/utils/`), plus nanojson, jsoup 1.22.2, jsr305,
  protobuf-javalite, rhino 1.8.1 + rhino-engine.
- **Security/storage**: `security-crypto` 1.1.0-alpha06, `smbj` 0.15.0, `quickjs-kt-android`
  1.0.14.
- **On-device ML**: a locally rebuilt `onnxruntime-android-1.28.0-automix.aar`
  (`app/libs/`, built by `native/onnxruntime/build.sh`).
- **Casting/wear/Drive**: play-services-cast-framework 22.2.0, mediarouter 1.8.1,
  play-services-wearable 20.0.1, play-services-auth 21.3.0, wear-remote-interactions 1.1.0,
  `libadb-android` 3.1.1 (BouncyCastle excluded), conscrypt 2.5.3, bcpkix-jdk18on 1.85.
- **Tests**: junit 4.13.2, mockwebserver 5.3.2, coroutines-test 1.10.2, org.json 20250517,
  androidx.test.ext:junit 1.3.0, espresso 3.7.0.
- **Native libs in the APK**: `libffmpegJNI.so` per ABI (`app/src/main/jniLibs/{arm64-v8a,
  armeabi-v7a,x86_64}`), plus whatever onnxruntime and libusb link. The 16 KB page-size
  requirement for those is phase 4's question, not this document's.

---

## 10. Companion modules

**STATIC-ONLY.**

- **`:tv`** — Android TV app, `applicationId khaled.hassan.tune13.tv`, versionCode 42
  (`tv/build.gradle.kts:88-93`), 40 Kotlin files. Its manifest reuses `.Tune13Application`,
  `MainActivity`, `TvActivity`, `playback.PlaybackService`, `download.DownloadService`, the three
  widget receivers and `MediaWidgetActions` (`tv/src/main/AndroidManifest.xml`).
- **`:wearos`** — Wear OS remote, `applicationId` identical to the phone's on purpose (the
  Wearable Data Layer requires matching id and signature), `namespace
  khaled.hassan.tune13.wear`, minSdk 30. `WearActivity`, `data/NowPlayingListener` (data-changed +
  message receivers for `/tune13/speaker`, `/tune13/watch`, `/tune13/watch/apk`),
  `data/InstallResultReceiver`, `playback.WatchPlaybackService` (Media3, `mediaPlayback`). The
  phone↔watch protocol is one source file shared by both modules (`wearos/protocol/.../WearProtocol.kt`,
  added to `:app` at `app/build.gradle.kts:131-133`). Phone side: `wear/WearBridge.kt` (1,188),
  `wear/WatchInstaller.kt` (420).
- **`web/`** — pnpm workspace: `app` (React 19 + Vite player, `youtubei.js` 18, shaka-player,
  essentia.js, onnxruntime-web), `extension` (browser extension, WXT), `desktop` (Electron),
  `shared`. Built by `web.yml`, packaged by `desktop.yml`.
- **`backend/`** — Go party server: `hub/`, `party/`, `codes/`, `clock/`, `presence/`,
  `protocol/`, `config/`, with tests next to each package; deployed by `deploy-backend.yml`
  (`backend/render.yaml`, `backend/deploy/`).
- **`deploy/party-server-cf/`** — the same server as a Cloudflare Worker (TypeScript, Durable
  Objects), with its own switch script.

---

## 11. Tests in the tree

**VERIFIED** (counts only; nothing was run):

| Source set | Files | Lines |
|---|---|---|
| `app/src/test` (JVM unit tests) | 262 | 41,984 |
| `app/src/androidTest` (instrumented) | 9 | — |
| `shared/src/commonTest` | 9 | — |
| `shared/src/jvmTest` | 34 | — |
| `sharedUi/src/jvmTest` | 20 | — |

The app's unit tests are concentrated in `khaled/hassan/tune13` (160 files), `playback` (44),
`download` (10), `playback/audio` (8), `playback/audio/bitperfect` (7), `playback/karaoke` (5),
`luck` (5), `audiobooks` (4), `data/settings` (3). The instrumented tests are
`AutoQueueChurnTest`, `AndroidAutoMediaLibraryTest`, `StableSessionControllerTest`,
`StableSessionDispatchTest`, `SmartBufferPlayerIntegrationTest`, `CarArtworkProviderTest`,
`StandbyQueueTransferBenchmark`, `KaraokeInferenceBenchmark`, `ExampleInstrumentedTest`.

**STATIC-ONLY**: CI runs only the JVM unit tests (`check.yml`), so the nine instrumented tests are
not part of any automated gate today.

---

## 12. File:line map of the main subsystems

For the other audit slices: start here rather than from the tree. Paths are relative to the repo
root; `…/` abbreviates `app/src/main/java/khaled/hassan/tune13/`.

| Subsystem | Entry point | Supporting files |
|---|---|---|
| App startup | `Tune13Application.kt:69-298` (`onCreate`), `StartupSteps.kt:28-42` | `AppIcon.kt` (130) |
| Main activity / UI root | `MainActivity.kt:503` (class), `504-574` (`onCreate`), `612-620` (`onNewIntent`), `625-4691` (`Tune13App`) | `AppOverlays.kt:616` |
| Navigation | `ui/navigation/AppNavigator.kt:18` (routes), `92-170` (stack), `172-188` (destinations) | `ui/navigation/BarTabs.kt`, `BottomTabCatalog.kt`, `data/settings/BottomTabs.kt` |
| Tabs / screens | `MainActivity.kt:3637-3990` (tab switch), `3125-3340` (routes) | `ui/screens/*` (24 files) |
| Player UI | `MainActivity.kt:5554-5887` (`PlayerSheet`), `6768-6986` (`PlayerSheetHost`) | `ui/player/*`, `:sharedUi` `ui/player/*` |
| Lock screen | `ui/lockscreen/LockScreenActivity.kt`, `LockScreenPlayer.kt` (1,148) | `LockScreenAccess.kt`, `LockScreenAccessPolicy.kt` |
| View model | `ui/MainViewModel.kt:125` | `playback/PlayerConnection.kt:1-1106` |
| Playback service | `playback/PlaybackService.kt:353` (class), `1763` (`onCreate`), `2458-2498` (session), `9755-9820` (lifecycle), `10869` (callback) | `StableSessionPlayer.kt` (413), `CrossfadeController.kt` (4,573) |
| Audio path | `playback/audio/*` (9), `playback/audio/bitperfect/*` (11 + `usb/` 5), `app/src/main/cpp/bitperfect/*` | `SpatialAudioProcessor.kt` (619), `EqualizerProcessor.kt` (436), `TransitionFilterProcessor.kt` (587), `LoudnessProcessor.kt` (217), `AudioRouting.kt` (305) |
| Queue | `:shared` `playback/QueueBuilder.kt`, `QueueTimeline.kt`, `QueueWindow.kt`, `ContextRegistry.kt` | `playback/QueueCoordinator.kt` (204), `QueueShuffle.kt` (564), `BoundedQueuePlanner.kt` (167) |
| Cache / read-ahead | `playback/AudioCache.kt` (2,477) | `SmartTrackBuffer.kt` (2,442), `SmartBufferFetcher.kt` (808), `ChunkedDataSource.kt` (211) |
| Quality / fallback | `playback/QualityUpgrade.kt` (865), `StreamChoice.kt` (206), `DirectSourceGate.kt` (282) | `PlaybackFallback.kt` (86), `data/sources/SourceResolver.kt:598-1000` |
| Automix | `:shared` `playback/smart/TransitionPlanner.kt` (1,868), `TransitionPolicy.kt` (514), `LoopMix.kt` (560) | `app/playback/smart/*` (6), `native/analyzer/*` |
| Karaoke | `playback/KaraokeProcessor.kt` (117), `:shared` `playback/karaoke/*` (5) | `app/playback/karaoke/KaraokeMasks`, `native/analyzer/vocal_spectrogram.cpp` |
| Cast / DLNA | `playback/cast/*` (4), `playback/dlna/*` (4) | `PlaybackService.kt:2472-2475` (controller attach) |
| Downloads | `download/Downloads.kt:194` (init), `409` (enqueue), `523` (cancel), `701` (delete), `1060` (songs) | `DownloadService.kt` (301), `DrainSupervisor.kt` (142), `DownloadRecoveryWorker.kt` (87), `DownloadStore.kt` (543) |
| Download file writing | `download/Downloader.kt` (392), `DownloadSession.kt` (249) | `OfflineDash.kt` (327), `OfflineHls.kt` (91), `MediaTagger.kt` (493) + Mp4/Flac/Webm taggers |
| Sources | `data/sources/SourceRegistry.kt:158` (`init`), `237` (`active`), `361` (`activeForPlayback`), `536` (`identify`) | `SourceResolver.kt:42`, `MusicSource.kt:112`, `SourceKind.kt:16`, `AddonSource.kt` (550), `ModuleSource.kt` (602) |
| YouTube client | `:shared` `data/innertube/Innertube.kt` (1,390), `InnertubeParser.kt` (1,958) | `YtMusicRepository.kt` (1,341), `StreamResolver.kt` (1,345), `InnerTubeXResolver.kt` (559), `TrackMatcher.kt` (1,028) |
| Auth | `auth/AuthStore.kt` (290), `auth/EncryptedPrefs.kt` (133) | `auth/AccountSessions.kt`, `MainActivity.kt:6362` (sign-in WebView), `ui/MainViewModel.kt:3897-4095` |
| Settings | `data/settings/AppSettings.kt:215` (object), `1239` (`init`) | `BottomTabs.kt`, `SearchHistory.kt` |
| Lyrics | `:shared` `data/lyrics/LyricsRepository.kt` (372) + 26 providers | `ui/MainViewModel.kt:449` (`loadLyrics`) |
| Party (Listen Together) | `data/listentogether/` (9, 2,688) | `playback/PartySync.kt` (1,185), `backend/`, `deploy/party-server-cf/` |
| Backup | `data/backup/DriveAuth.kt`, `DriveBackup.kt` (4 files, 1,384) | `ui/screens/DriveBackupScreen.kt` (465) |
| Scrobbling | `data/scrobbling/` (7, 1,794) | `data/settings/AppSettings.kt` (Last.fm keys), `Tune13Application.initLastfm` |
| Widgets / tile | `widget/MediaWidget.kt` (480), `MediaWidgetArt.kt` (747), `MediaWidgetPill.kt` (267), `PlaybackTile.kt` (48) | `res/xml/widget_media_*.xml` |
| Watch | `wear/WearBridge.kt` (1,188), `wear/WatchInstaller.kt` (420) | `wearos/src/main/java/...` (15 files), `wearos/protocol/` |
| Updates | `data/AppUpdateChecker.kt` (559), `data/ReleaseNotes.kt` (72) | `ui/components/UpdateAvailableDialog.kt` (348), `MainActivity.kt:5203` |

---

## 13. Facts the later audit slices should start from

These are observations from the map, not findings or verdicts. Phase 3 decides whether each is a
problem.

1. **Very large single classes.** `PlaybackService.kt` is 13,126 lines, `MainActivity.kt` 7,141,
   `CrossfadeController.kt` 4,573, `SettingsSheet.kt` 3,969, `AppSettings.kt` 3,385,
   `DetailScreen.kt` 2,581, `AudioCache.kt` 2,477, `SmartTrackBuffer.kt` 2,442. Whatever their
   internal structure, they are the files a lifecycle/leak/threading review will spend its time in.
2. **Two activities and 34 launcher aliases.** Only `MainActivity` and `LockScreenActivity` are
   activities; the icon picker works by enabling/disabling aliases.
3. **Exported components** (from the manifest): `MainActivity` (+ aliases),
   `PlaybackService` (`mediaPlayback`, with the Media3 browse/session filters),
   `WearCommandService` (exported, no permission attribute),
   `JamTapHostService` (`BIND_NFC_SERVICE`), `PlaybackTile` (`BIND_QUICK_SETTINGS_TILE`),
   `MediaButtonReceiver`, `CarArtworkProvider`. `DownloadService`, `PlaylistSyncApproval`, the
   widget receivers and both file providers are not exported. Debug builds add an exported
   `DownloadTestReceiver` guarded by `DUMP`.
4. **Cleartext HTTP is allowed at the manifest level** (main manifest line 105, dev flavor too) and
   restricted in code by `data/sources/CleartextPolicy.kt`; there is no network-security-config
   XML.
5. **Sensitive permissions in play**: `RECORD_AUDIO` (recognition, voice search),
   `REQUEST_INSTALL_PACKAGES` (watch app install and in-app updates), `SYSTEM_ALERT_WINDOW`
   (lock-screen player), `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
6. **The app installs code-adjacent artifacts**: it ships a watch APK inside itself and installs
   it over ADB (`libadb-android`), and it downloads/installs its own updates from GitHub. That is
   deliberate and documented in the build files, but it is the highest-risk surface in the app for
   the security slice.
7. **CI does not run lint, does not build a release APK on PRs, and does not run the nine
   instrumented tests.** `check.yml` is unit tests + Go tests only.
8. **No `versionName` in the APK is derived from git**; it comes from `build.gradle.kts:44-45`, so
   the tag and the APK can disagree only if someone forgets to bump. (The release workflow compares
   `version.json` before publishing — `debug-apk.yml:177-256`.)
9. **The `web/`, `backend/` and `deploy/` trees are separate products** sharing the repo. They are
   out of scope for the Android audit except where the phone talks to them (party server, Connect).

---

## 14. What this document does not establish

- **NOT-TESTED** — that the project builds at this commit, that lint passes, that the unit tests
  pass, and that the APK installs and runs. Phase 2 (baseline) owns all of that.
- **NOT-TESTED** — any runtime behaviour: playback, downloads, background survival, lock screen,
  cast, watch pairing, party sync. Everything above about them is read from code.
- **NOT-TESTED** — the desktop (`web/desktop`) and web player, and the Go/Cloudflare party servers,
  beyond their file inventory.
- **STATIC-ONLY** — the dependency list is what Gradle declares, not what actually resolves; a
  resolved graph (`./gradlew :app:dependencies`) is phase 2 evidence.
- Line numbers are from commit `c2f56e0` and will drift with the next commit.

## 15. Skills used for this phase

- **`codebase-onboarding`** (from Khaled's library,
  `engineering/claude-skills/claude-skills-main/engineering/skills/codebase-onboarding/SKILL.md`)
  — its "gather codebase facts, then fill the onboarding/architecture template" workflow, and its
  `scripts/codebase_analyzer.py`, which produced the file/language counts in section 1 and the
  largest-file list that pointed at the ONNX models and the AAR. Nothing else in the library
  matched "map an existing Android app for an audit": the closest neighbours are
  `improve-codebase-architecture` (which proposes changes, and this phase must not) and
  `code-to-prd` (product requirements, not architecture).
- The library's `android/INDEX.md` was read for routing only; its per-topic skills
  (`android-permissions-security`, `android-intent-security`, `anr-audit-and-fix`,
  `jetpack-compose-performance`, `r8-analyzer`) belong to phases 3-4, not to the map.
- No platform skill applies to a read-only architecture map; the platform skills that will matter
  later are `deep-research`-style sourcing for the Play-policy slice and `files` if the audit
  documents are delivered as Files.
