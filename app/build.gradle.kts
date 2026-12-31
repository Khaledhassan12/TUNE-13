import java.util.Properties
import java.security.MessageDigest
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/**
 * Signing details, kept out of the repository in `keystore.properties`
 * (see keystore.properties.example). Absent on a fresh checkout, in which case
 * the release build still runs and simply comes out unsigned rather than
 * failing — only whoever holds the key can produce a shippable APK.
 */
val signing = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val lastfmApiKey: String = (
    localProps.getProperty("LASTFM_API_KEY")
        ?: System.getenv("LASTFM_API_KEY")
        ?: ""
    ).trim()
val lastfmSecret: String = (
    localProps.getProperty("LASTFM_SECRET")
        ?: System.getenv("LASTFM_SECRET")
        ?: ""
    ).trim()

/*
 * Borrowed client constants: the InnerTube web key and BotGuard request key
 * that YouTube's own web client ships, and the token Tidal's public embed
 * player uses. None of them is this project's credential, so nothing of
 * anyone's leaks when one is read out of the APK, and the risk runs the other
 * way round. Whoever owns them can rotate or rate-limit them at any time, and
 * when they do, poToken minting or Tidal canvas art stops working with no
 * warning and no code change to blame it on.
 *
 * They live here, beside Last.fm's pair, so rotating one is a change to
 * local.properties (or the matching CI secret) rather than a code change and a
 * release, and so the fact that they are borrowed is written down where the
 * next reader of the build file will see it. The values below are the ones
 * that work today and are used when nothing is set, so a fresh checkout builds
 * and behaves exactly as it did before.
 */
val innertubeApiKey: String = (
    localProps.getProperty("INNERTUBE_API_KEY")
        ?: System.getenv("INNERTUBE_API_KEY")
        ?: "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
    ).trim()
val innertubeRequestKey: String = (
    localProps.getProperty("INNERTUBE_REQUEST_KEY")
        ?: System.getenv("INNERTUBE_REQUEST_KEY")
        ?: "O43z0dpjhgX20SCx4KAo"
    ).trim()
val tidalEmbedToken: String = (
    localProps.getProperty("TIDAL_EMBED_TOKEN")
        ?: System.getenv("TIDAL_EMBED_TOKEN")
        ?: "vNVdglQOjFJJGG2U"
    ).trim()

/*
 * Where Listen Together's party server lives. Not a credential — it is a public
 * URL, and every device in a party has to be pointed at the same one — but it is
 * deployment-specific rather than a property of the source, which is what puts
 * it here beside the others instead of in a constant.
 *
 * A key that is present but empty counts as not set and falls back to the
 * built-in address below. It did not always: an empty value used to win, and
 * because CI writes this key from a secret whether or not that secret exists, a
 * repository without it compiled an empty address into every build. An empty
 * address is valid as far as the app is concerned, so nothing failed - Listen
 * Together simply disabled every control on its page and said nothing about
 * why. See ListenTogether.hasServer.
 */
val listenTogetherConfiguredServer: String = (
    localProps.getProperty("LISTEN_TOGETHER_SERVER")
        ?: System.getenv("LISTEN_TOGETHER_SERVER")
        ?: ""
    ).trim().trimEnd('/')
if (listenTogetherConfiguredServer.isEmpty()) {
    logger.warn("LISTEN_TOGETHER_SERVER is not set (or is empty): using the built-in default party server.")
}
val listenTogetherServer: String = listenTogetherConfiguredServer.ifEmpty {
    "https://tune13-party.khaledhassan12.workers.dev"
}

/*
 * The service that checks this app's hardware key attestation and issues addon
 * tokens. See AddonAuth. Set ADDON_AUTH_SERVER in local.properties (CI: the
 * ADDON_AUTH_SERVER secret); left out, addons that ask for Tune 13 auth don't
 * work in the build. A fork that points this at its own server gains nothing:
 * addons only trust tokens signed by the official service's key.
 */
val addonAuthServer: String = (
    localProps.getProperty("ADDON_AUTH_SERVER")
        ?: System.getenv("ADDON_AUTH_SERVER")
        ?: ""
    ).trim().trimEnd('/')
if (addonAuthServer.isEmpty()) {
    logger.warn("ADDON_AUTH_SERVER is not set (local.properties): addons that ask for Tune 13 auth won't work in this build.")
}

// See the root build.gradle.kts: one version for the phone and its watch app.
val betaSuffix = rootProject.extra["tune13BetaSuffix"] as String

android {
    namespace = "khaled.hassan.tune13"
    // InnerTubeX's AAR requires compiling against 37; targetSdk (runtime behaviour) stays 36.
    compileSdk = 37

    // Automix's models stay in src/main/assets (the desktop build and the
    // release that hosts them read them from there) but are not packaged: the
    // app downloads them on first use, see AutomixModels. The rest is AGP's
    // default pattern, which setting this replaces.
    androidResources {
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~:!*.onnx"
    }

    defaultConfig {
        applicationId = "khaled.hassan.tune13"
        // 26 keeps reach wide; real-time blur (RenderEffect) kicks in on API 31+,
        // Haze falls back to a translucent scrim below that.
        minSdk = 26
        targetSdk = 36
        versionCode = rootProject.extra["tune13VersionCode"] as Int
        versionName = rootProject.extra["tune13VersionName"] as String

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Last.fm credentials are supplied locally and never committed.
        //
        // The secret still ends up inside the APK, and it has to: Last.fm's API
        // has no public-client flow, so the client is the only thing that can
        // sign a scrobble. Anyone who unpacks a release can take the pair and
        // sign requests as Tune 13, or spend its quota. That is true of every
        // Last.fm client, and it cannot be fixed inside this one. Accepted
        // knowingly (ISSUES.md PB-03); the only real fix is to move scrobbling
        // behind the backend in `backend/` so the secret stays on the server,
        // which is a change to how accounts work rather than a build change.
        buildConfigField("String", "LASTFM_API_KEY", "\"${lastfmApiKey.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        buildConfigField("String", "LASTFM_SECRET", "\"${lastfmSecret.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        // Borrowed third-party client constants; see the properties above.
        buildConfigField("String", "INNERTUBE_API_KEY", "\"${innertubeApiKey.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        buildConfigField("String", "INNERTUBE_REQUEST_KEY", "\"${innertubeRequestKey.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        buildConfigField("String", "TIDAL_EMBED_TOKEN", "\"${tidalEmbedToken.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        buildConfigField(
            "String",
            "LISTEN_TOGETHER_SERVER",
            "\"${listenTogetherServer.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
        buildConfigField(
            "String",
            "ADDON_AUTH_URL",
            "\"${addonAuthServer.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
        // Which release assets are this app's: the phone and TV APKs ship in
        // the same GitHub release, told apart by file name. See
        // AppUpdateChecker.apkAssetUrl.
        buildConfigField("String", "UPDATE_APK_PREFIX", "\"TUNE-13-\"")
    }

    splits {
        abi {
            // The CI debug-only workflow opts into a single universal APK.
            // Normal local/release builds retain the existing ABI split outputs.
            isEnable = providers.gradleProperty("tune13.universalDebugOnly").orNull != "true"
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    // The phone <-> watch protocol, one file shared with the watch app so the
    // two cannot drift. See wearos/protocol/.../WearProtocol.kt.
    sourceSets {
        getByName("main") { java.srcDir("../wearos/protocol") }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // applicationId can only be overridden per flavor, not per build type, so a
    // dev/prod dimension exists purely to let both sit installed side by side
    // on the same device instead of the dev build overwriting the prod one.
    flavorDimensions += "env"
    productFlavors {
        create("dev") {
            dimension = "env"
            applicationId = "khaled.hassan.tune13.dev"
            resValue("string", "app_name", "TUNE 13")
        }
        create("prod") {
            dimension = "env"
            // Matches defaultConfig — this is the package already shipped/installed.
        }
    }

    signingConfigs {
        // Both halves have to be there, not just the properties file: it *names*
        // the keystore rather than containing it, and both are gitignored
        // separately, so a checkout can easily end up with the one and not the
        // other. A signing config pointing at a keystore that is not on disk
        // fails the release build outright at validateSigningRelease — which is
        // exactly the failure the unsigned fallback above exists to avoid, so
        // the keystore has to be looked for rather than assumed.
        val store = signing.getProperty("storeFile")?.let { rootProject.file(it) }
        if (store != null && store.exists()) {
            create("release") {
                storeFile = store
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (betaSuffix.isNotEmpty()) versionNameSuffix = "-$betaSuffix"
        }
        release {
            // Carried here too — see [betaSuffix]. A sideloaded beta is a
            // release build, and it is the one that most needs the marker.
            if (betaSuffix.isNotEmpty()) versionNameSuffix = "-$betaSuffix"
            /*
             * On for what it does to speed, not size. Compose is written to be
             * run through R8 — without it every composable keeps the debug-era
             * shape the compiler emits, and the whole UI runs measurably slower.
             *
             * Nothing is renamed (-dontobfuscate), and every library that reaches
             * for classes by name — Rhino running YouTube's player JavaScript,
             * NewPipe, InnerTubeX, QuickJS, SMBJ and BouncyCastle, ONNX's JNI,
             * protobuf-lite, Ktor — is kept whole: see proguard-rules.pro. What R8
             * is left to optimise is Compose, Media3, coroutines and our own
             * code, which is where the time goes. Checked on a device through the
             * `benchmark` build type below before it ships.
             */
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Null without a keystore to sign with: the build then produces
            // app-release-unsigned.apk instead of failing outright.
            signingConfig = signingConfigs.findByName("release")
        }
        /*
         * The release build, installable next to the dev and prod apps: same R8,
         * same non-debuggable runtime, signed with the debug key under its own
         * package so it never replaces either. For measuring startup the way
         * users get it and for checking that shrinking broke nothing — a debug
         * build is interpreted and verified at runtime and says little about
         * either. `./gradlew installDevBenchmark`.
         */
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".benchmark"
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources {
            // SMBJ's BouncyCastle and jspecify both ship this descriptor.
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            // The three BouncyCastle jars (bcprov, bcutil, bcpkix) ship one licence between them.
            pickFirsts += setOf("META-INF/LICENSE.md", "META-INF/LICENSE.txt", "META-INF/NOTICE.md")
            // BouncyCastle data nothing here reads (~1.2 MB): the Picnic
            // post-quantum signature tables and the certificate-path
            // reviewer's message bundles. SMBJ, libadb and the watch
            // installer only use digests, AES/GCM, HKDF and the X.509 builder.
            excludes += setOf(
                "org/bouncycastle/pqc/**",
                "org/bouncycastle/x509/CertPathReviewerMessages*.properties",
                "org/bouncycastle/pkix/CertPathReviewerMessages*.properties",
            )
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    /*
     * Lint is part of the CI gate (see .github/workflows/check.yml). The tree
     * predates that gate and carries a backlog, so the baseline records exactly
     * what exists today and lint fails on anything new. Regenerate it after
     * clearing a batch with ./gradlew :app:updateLintDevDebugBaseline.
     */
    lint {
        baseline = file("lint-baseline.xml")
        // The baseline is a record of deferred work, not a mute button: a new
        // error still fails the build, and a baseline entry that stops occurring
        // is reported so it can be deleted rather than kept forever.
        abortOnError = true
        warningsAsErrors = false
        checkDependencies = false
    }

    testOptions {
        unitTests {
            // Unit tests run against a stub android.jar whose methods throw
            // rather than return. That is the right default for anything whose
            // behaviour depends on the framework, and wrong for android.util.Log
            // — which [TrackLog] calls on every decision the source layer makes,
            // so a test of that layer fails on the logging rather than on the
            // logic it was written to check.
            isReturnDefaultValues = true
            // The RTL render test composes real composables against real
            // resources, so it needs them in the test APK rather than the stub.
            isIncludeAndroidResources = true
            // Roborazzi only writes an image in record mode; without the Gradle
            // plugin there is no task to set that for us.
            all {
                it.systemProperty("roborazzi.test.record", "true")
                // No network at test time: Robolectric takes its android-all jars
                // from the staged directory (stageRobolectricSdkJars, below)
                // instead of fetching them. A missing jar is then a failure on the
                // first test that needs that SDK, which is what the gate should
                // say, not a flaky download in the middle of an unrelated test.
                it.dependsOn(stageRobolectricSdkJars)
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty(
                    "robolectric.dependency.dir",
                    robolectricSdkDir.get().asFile.absolutePath,
                )
                // 4.14.1 asks for the -i7 instrumented jars by default; spelled
                // out because the pinned artifacts are named for that build.
                it.systemProperty("robolectric.usePreinstrumentedJars", "true")
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

/*
 * NewPipeExtractor ships its own org.schabi.newpipe.extractor.utils.Utils, and
 * app/src/main/java carries a patched copy at the same package path (see that
 * file for why it exists). A debug build keeps project and library dex separate,
 * so the project copy simply wins at class-load time and the two coexist; a
 * release build merges every input into one dex set, where D8 rejects the
 * duplicate type outright ("Utils is defined multiple times"). So the library's
 * copy is stripped from its jar before it reaches dexing, leaving exactly one
 * definition of the class in the build.
 *
 * The artifact is resolved on its own and non-transitive purely to re-jar it;
 * the transitive dependencies it would otherwise have carried are declared by
 * hand in the dependencies block below, since dropping the module drops them too.
 */
val newPipeExtractorRaw: Configuration by configurations.creating {
    isTransitive = false
    isCanBeConsumed = false
}
dependencies {
    newPipeExtractorRaw("com.github.TeamNewPipe:NewPipeExtractor:v0.26.3")
}
val newPipeExtractorStripped = tasks.register<org.gradle.api.tasks.bundling.Jar>(
    "stripNewPipeExtractorUtils"
) {
    archiveFileName.set("NewPipeExtractor-v0.26.3-noutils.jar")
    destinationDirectory.set(layout.buildDirectory.dir("stripped-libs"))
    from(provider { newPipeExtractorRaw.map { zipTree(it) } }) {
        // The class itself, plus any nested or synthetic siblings the upstream
        // compiler emitted alongside it, so nothing from the jar's Utils survives.
        exclude("org/schabi/newpipe/extractor/utils/Utils.class")
        exclude("org/schabi/newpipe/extractor/utils/Utils\$*.class")
    }
}

/*
 * Robolectric's Android SDK jars, pinned.
 *
 * Robolectric looks up the android-all jar for a test's SDK level when the test
 * starts, and unless told otherwise it fetches it from Maven Central at that
 * moment. That fetch is the only part of the unit-test gate that needs the
 * network mid-run: when it stalls, tests that have nothing to do with it fail
 * inside the sandbox's dependency resolver (MavenArtifactFetcher, an IOException
 * on the download), and the gate goes red for a reason no commit caused.
 *
 * So the jars are declared here as ordinary Gradle dependencies, resolved and
 * cached like every other dependency, and handed to Robolectric as a directory
 * of files (see the test options above: robolectric.offline plus
 * robolectric.dependency.dir). Three SDK levels, because those are the ones a
 * run actually asks for:
 *
 *   35  the compile SDK Robolectric parses the app package against. compileSdk
 *       is 37 and 4.14.1 knows up to 35, so this is what the clamp lands on.
 *       Every Robolectric test needs it, whatever its own @Config says.
 *   34  @Config(sdk = [34]) in the render tests and the two playback tests
 *   30  @Config(sdk = [30]) in RtlSettingsBelowAndroid12RenderTest
 *
 * The version strings are Robolectric's own (DefaultSdkProvider in 4.14.1), and
 * the -i7 suffix is its preinstrumented-jar build. They move with the
 * robolectric dependency above: bump both together, and add a version here when
 * a test starts running on another SDK level. With offline mode on, a jar that
 * is missing fails loudly at the first test that needs that SDK rather than
 * quietly going to the network.
 *
 * One configuration per jar on purpose. They are all versions of the same
 * module, so a single configuration would resolve to whichever version Gradle
 * picked and silently drop the rest.
 */
val robolectricSdkVersions = listOf(
    "15-robolectric-12650502-i7",
    "14-robolectric-10818077-i7",
    "11-robolectric-6757853-i7",
)
val robolectricSdkJars: List<Configuration> = robolectricSdkVersions.map { version ->
    configurations.create("robolectricSdkJar-$version") {
        isTransitive = false
        isCanBeConsumed = false
        description = "Pinned Robolectric SDK jar $version."
        dependencies.add(
            project.dependencies.create("org.robolectric:android-all-instrumented:$version"),
        )
    }
}

/*
 * Robolectric's offline resolver reads jars from one directory, naming each one
 * after the SDK it wants (LocalDependencyResolver), so the dependencies above
 * are copied into build/robolectric-sdk before any unit test runs. Everything
 * still comes from the Gradle dependency cache: this task only reshapes what
 * Gradle already resolved.
 */
val robolectricSdkDir = layout.buildDirectory.dir("robolectric-sdk")
val stageRobolectricSdkJars = tasks.register<Copy>("stageRobolectricSdkJars") {
    group = "verification"
    description = "Stages the pinned Robolectric SDK jars so the unit tests need no download."
    robolectricSdkJars.forEach { from(it) }
    into(robolectricSdkDir)
    doLast {
        val staged = robolectricSdkDir.get().asFile.listFiles()?.sortedBy { it.name }.orEmpty()
        val expected = robolectricSdkVersions.map { "android-all-instrumented-$it.jar" }
        val missing = expected - staged.map { it.name }.toSet()
        check(missing.isEmpty()) { "Robolectric SDK jars not staged: $missing" }
        staged.forEach {
            logger.lifecycle("Robolectric SDK jar staged: ${it.name} (${it.length() / (1024 * 1024)} MB)")
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":sharedUi"))

    // ---- Compose (Material 3) ----
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    // Pinned above the BOM's 1.7.6: [IosOverscroll] uses OverscrollFactory,
    // which that version doesn't have. Newer foundation alongside the BOM's
    // older ui/material3 is a combination Compose supports deliberately —
    // foundation depends on ui, not the reverse — and this exact pairing was
    // already in effect (foundation was reaching 1.10.0 transitively through
    // the liquid-glass library before that dependency was removed).
    implementation("androidx.compose.foundation:foundation:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    // ProcessLifecycleOwner: whether the app is on screen, for the open-app count.
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    // The scheduled check behind "Keep playlists updated"; see PlaylistSync.
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    // Spotify's sign-in: client hints, the X-Requested-With allowlist and a
    // document-start script, none of which the platform WebView API exposes.
    implementation("androidx.webkit:webkit:1.14.0")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // ---- Media playback: Media3 / ExoPlayer ----
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.media3:media3-common:1.11.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.1")
    // The lyrics share's video: a canvas clip, blurred, with the card laid over it.
    implementation("androidx.media3:media3-transformer:1.11.1")
    implementation("androidx.media3:media3-effect:1.11.1")
    // Audio is progressive, but Apple serves its motion artwork as HLS — this
    // is what lets the animated sleeve play it. See CanvasArtworkPlayer.
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    // Source modules hand back manifests rather than files, and which kind is
    // the backend's choice, not ours: the Tidal one served `.m3u8` until
    // September 2026 and `.mpd` after it, for the same track and the same
    // request. Without this artifact a DASH manifest is not merely unplayed —
    // DefaultMediaSourceFactory cannot build a source for it, falls back to
    // progressive, and the extractors try to sniff XML as audio
    // (ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED). See withResolvedStreamType.
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    // FFmpeg audio decoding for what the phone has no decoder of its own for:
    // ALAC on every phone, and AC-4, E-AC-3 / AC-3 (Dolby Atmos music),
    // TrueHD and DTS on phones without Dolby or DTS licensed in. Added as the
    // *last* audio renderer in silenceSkippingRenderers, so a platform decoder
    // still wins wherever one exists. No artifact: the extension's Java half is
    // vendored under app/src/main/java/androidx/media3/decoder/ffmpeg, and
    // libffmpegJNI.so under src/main/jniLibs is built from librempeg (the only
    // FFmpeg line with an AC-4 decoder) by native/ffmpeg/build.sh. It needs
    // media3-decoder, which media3-exoplayer already brings.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.9.0")

    // ---- Images: Coil 3 + Palette (dominant colors for the mesh gradient) ----
    implementation("io.coil-kt.coil3:coil-compose:3.4.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.4.0")
    // Title logos are PNG, but artist signatures are usually SVG — without
    // this Coil can't decode them (see ArtistSignatureRepository).
    implementation("io.coil-kt.coil3:coil-svg:3.4.0")
    // SF Symbols as Compose vectors, for the iOS-style settings and menus (as Convx uses).
    // Without its own dependencies: it asks for Compose 1.12, which needs a newer Android
    // Gradle plugin than this build, and the plain ImageVectors used here need nothing
    // the app's own Compose doesn't already have.
    implementation("com.github.cosmictaserdev-creator.Jetpack_SF_Symbols:sfsymbols-android:1.1.1") {
        isTransitive = false
    }
    implementation("androidx.palette:palette-ktx:1.0.0")

    // ---- Frosted glass / progressive blur (Telegram-style bars) ----
    implementation("dev.chrisbanes.haze:haze:1.6.10")
    implementation("dev.chrisbanes.haze:haze-materials:1.6.10")

    // ---- QR encoding, for the party invite ----
    // `core` only: the `android-core`/`zxing-android-embedded` artifacts bring
    // a camera scanner and an Activity with it, and nothing here reads a code —
    // a party is joined by tapping somebody else's link or typing six
    // characters. This produces the bit matrix; the drawing is ours, in
    // [khaled.hassan.tune13.ui.components.QrCode], so the result is styled like
    // the rest of the app rather than a stock black-and-white bitmap.
    implementation("com.google.zxing:core:3.5.3")

    // ---- Markdown rendering (release notes in the update dialog) ----
    // Pure Compose, not an AndroidView wrapper — needed so the text composes
    // correctly under the dialog's Haze blur.
    implementation("com.halilibo.compose-richtext:richtext-ui-material3:0.20.0")
    implementation("com.halilibo.compose-richtext:richtext-commonmark:0.20.0")

    // ---- Innertube (YouTube Music) client: Ktor + kotlinx.serialization ----
    // Ktor and serialization are held at InnerTubeX's versions (below) so the
    // upgrade it forces is explicit rather than resolved behind our backs.
    implementation("io.ktor:ktor-client-core:3.5.2")
    implementation("io.ktor:ktor-client-okhttp:3.5.2")
    implementation("io.ktor:ktor-client-content-negotiation:3.5.2")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.5.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    // ---- Discord Rich Presence: the gateway is a WebSocket, so Ktor needs the plugin ----
    implementation("io.ktor:ktor-client-websockets:3.5.2")

    // ---- Connect: the phone is the WebSocket server the desktop app dials ----
    implementation("io.ktor:ktor-server-cio:3.5.2")
    implementation("io.ktor:ktor-server-websockets:3.5.2")

    // ---- YouTube stream extraction: live-benchmarked client catalog + cipher tiers ----
    implementation("com.github.MetrolistGroup.innertubex:innertubex-android:v0.14.0")

    // ---- Stream resolution: NewPipe solves YouTube's signature + `n` throttling ----
    // Pinned to v0.26.3, not the newer v0.26.4: v0.26.4's player-JS parser fails with
    // "Could not parse deobfuscation function" on the current player build, which blocks
    // WEB_REMIX's ciphered formats entirely. v0.26.3 solves the same signatures cleanly
    // against the same player JS — confirmed side by side against PixelMusic-ref, which
    // pins v0.26.3 and doesn't hit the parse failure.
    //
    // Consumed as a stripped jar rather than as the module, so its own
    // Utils.class does not reach dexing. See newPipeExtractorStripped above; the
    // transitive dependencies the module would have brought are listed here
    // because dropping its artifact drops them too. If the version changes,
    // re-derive this list with
    //   ./gradlew :app:dependencies --configuration prodReleaseRuntimeClasspath
    implementation(files(newPipeExtractorStripped))
    implementation("com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996")
    implementation("org.jsoup:jsoup:1.23.2")
    implementation("com.google.code.findbugs:jsr305:3.0.2")
    implementation("com.google.protobuf:protobuf-javalite:4.35.0")
    implementation("org.mozilla:rhino:1.8.1")
    implementation("org.mozilla:rhino-engine:1.8.1")
    // The celebration's pieces, in the luck card and the year story: drag, a
    // real fade, and shapes that thin out instead of being cut off. ISC licence,
    // and it pulls konfetti-core and konfetti-image transitively.
    implementation("nl.dionsegijn:konfetti-compose:2.2.0")

    // ---- Auth/session storage ----
    // Stable since 1.1.0. The public API this uses (EncryptedSharedPreferences.create,
    // MasterKey.Builder, AES256_SIV/AES256_GCM) and the on-disk keyset entry are
    // identical between 1.1.0-alpha06 and 1.1.0, so stored credentials keep opening
    // without a re-login.
    implementation("androidx.security:security-crypto:1.1.0")

    // ---- JS module execution: QuickJS VM for style source plugins ----
    // Held at InnerTubeX's version; the same VM runs QuickJsExecutor's module sources.
    implementation("io.github.dokar3:quickjs-kt-android:1.0.14")

    // ---- SMB file shares: pure-Java SMB2/3 client (listing + streaming) ----
    implementation("com.hierynomus:smbj:0.15.0")

    // ---- Automix: on-device beat/downbeat model (Beat This!, MIT-licensed) ----
    // onnxruntime-android 1.28.0 with libonnxruntime.so rebuilt from the same
    // tag holding only the operators Automix's two models use: ~25 MB less per
    // ABI than the published AAR, which carries every operator plus the WebGPU,
    // NNAPI and XNNPACK providers. Its Java API and JNI library are the official
    // ones. Rebuilt by native/onnxruntime/build.sh; rerun it when a model changes.
    implementation(files("libs/onnxruntime-android-1.28.0-automix.aar"))

    // ---- Casting: Google Cast sender + the route discovery it sits on ----
    // The framework and the router only. media3-cast is left out on purpose:
    // its CastPlayer hands the receiver whatever URI a MediaItem carries, and
    // ours are `tune13://` addresses that only the service's resolver can
    // turn into a real stream — see [khaled.hassan.tune13.playback.cast.CastPlayback].
    implementation("com.google.android.gms:play-services-cast-framework:22.2.0")
    implementation("androidx.mediarouter:mediarouter:1.8.1")

    // ---- The watch app (wearos/): Data Layer state out, commands in ----
    // See khaled.hassan.tune13.wear.WearBridge. Rides on the Play services base
    // the Cast framework already brings, so it adds very little.
    implementation("com.google.android.gms:play-services-wearable:20.0.1")

    // ---- Google Drive backup: the device's own Google sign-in ----
    // See khaled.hassan.tune13.data.backup.DriveAuth. Only the authorization
    // client: Drive itself is three REST calls over OkHttp, which is far
    // lighter than the google-api-services-drive client and its HTTP stack.
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    // Opens the watch app after an update, so its install prompt is on screen.
    implementation("androidx.wear:wear-remote-interactions:1.1.0")

    // ---- "Tune 13 for Wear OS": the first install onto a watch ----
    // Without the Play Store only ADB can install on a watch, so this phone is
    // the ADB client, over the watch's Wireless debugging — see WatchInstaller.
    // GPL-3.0/Apache-2.0 dual-licensed. Its own BouncyCastle (jdk15to18) is the
    // same classes as the jdk18on one SMBJ already brings, so it is excluded;
    // bcpkix supplies the certificate the ADB client identifies itself with.
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1") {
        exclude(group = "org.bouncycastle")
    }
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.85")

    testImplementation("junit:junit:4.13.2")
    // A real HTTP server for the addon tests. The addon protocol is entirely
    // "what does this app send, and what does it do with what comes back", and
    // a hand-rolled fake of the client would be a test of the fake. Pinned to
    // the OkHttp version already on the runtime classpath.
    testImplementation("com.squareup.okhttp3:mockwebserver:5.3.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    // org.json is an Android stub in unit tests; the catalogue parsing is plain JSON, so the real
    // implementation is what those tests must run against.
    testImplementation("org.json:json:20250517")
    // A render on the JVM, no device: Robolectric draws the composable, the
    // Compose test rule captures it, and the PNG is the evidence. This exists
    // because a layout bug in Arabic shipped unseen once.
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.14.1")
    // Compose's own Android capture waits for a window redraw, which a
    // Robolectric compose rule never produces. Roborazzi reads the view
    // hierarchy directly, which is the path that works on the JVM.
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.84.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.84.0")
    // Robolectric installs Conscrypt as the JCE provider on the JVM, and the
    // Android build of it has no desktop natives: without this the render test
    // dies on "no conscrypt_jni in java.library.path" before it composes
    // anything.
    testImplementation("org.conscrypt:conscrypt-openjdk-uber:2.5.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}

/*
 * A debug APK lands on the device uncompiled — `dumpsys package dexopt` reports
 * it as run-from-apk — so every launch verifies the whole app's classes at
 * runtime before a line of our code runs. Measured on the BlueStacks box, that
 * was about two seconds of every cold start and most of why the dev build felt
 * so much slower than a release one. `verify` is the cheapest filter that
 * removes it (~15s once per install), and unlike `speed` it leaves the debug
 * build debuggable exactly as before.
 *
 * Runs after `installDevDebug` from the command line. Android Studio's Run
 * button deploys on its own and never reaches this task, so from there run
 * `./gradlew verifyDevInstall` after installing.
 */
val verifyDevInstall = tasks.register("verifyDevInstall") {
    group = "install"
    description = "Pre-verifies the installed dev build on every connected device."
    val adb = androidComponents.sdkComponents.adb
    doLast {
        val adbPath = adb.get().asFile.absolutePath
        val serials = ProcessBuilder(adbPath, "devices").start()
            .inputStream.bufferedReader().readLines()
            .drop(1)
            .mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[1] == "device" }?.get(0) }
        serials.forEach { serial ->
            logger.lifecycle("verifyDevInstall: compiling khaled.hassan.tune13.dev on $serial")
            ProcessBuilder(
                adbPath, "-s", serial, "shell", "cmd", "package", "compile",
                "-m", "verify", "-f", "khaled.hassan.tune13.dev",
            ).inheritIO().start().waitFor()
        }
    }
}
tasks.matching { it.name == "installDevDebug" }.configureEach { finalizedBy(verifyDevInstall) }

/*
 * The watch app rides inside the phone app, so "Tune 13 for Wear OS" in
 * Settings can put it on a watch — or update it — with no computer involved.
 *
 * Each phone variant carries the watch build of the same flavor *and* build
 * type: the same package (dev with dev, prod with prod) and the same signing
 * key, which is what the Wearable Data Layer needs before the two will talk at
 * all. A SHA-256 travels with it, so the phone can tell the watch's build from
 * the one it carries even when the version numbers match.
 *
 * Costs a watch build per phone build; -Ptune13.bundleWear=false skips it
 * for a quick local iteration (Settings then offers no install).
 */
abstract class BundleWearApk : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val apks: ConfigurableFileCollection

    @get:Input
    abstract val targetFlavor: Property<String>

    @get:Input
    abstract val targetBuildType: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun bundle() {
        val out = outputDir.get().asFile.resolve("wear")
        out.deleteRecursively()
        out.mkdirs()
        val flavor = targetFlavor.get()
        val type = targetBuildType.get()

        val allApks = apks.asFileTree.matching { include("**/*.apk") }.files
        val matchingApks = allApks.filter { file ->
            val path = file.absolutePath.lowercase()
            path.contains(flavor.lowercase()) && path.contains(type.lowercase())
        }

        val apk = when {
            matchingApks.size == 1 -> matchingApks.single()
            matchingApks.isNotEmpty() -> matchingApks.maxByOrNull { it.lastModified() } ?: matchingApks.first()
            allApks.size == 1 -> allApks.single()
            allApks.isNotEmpty() -> allApks.maxByOrNull { it.lastModified() } ?: allApks.first()
            else -> throw GradleException("Expected watch APK for flavor '$flavor' and build type '$type' in wearos/build/outputs/apk, but found 0.")
        }
        val target = out.resolve("Tune13Wear.apk")
        apk.copyTo(target, overwrite = true)
        val digest = MessageDigest.getInstance("SHA-256")
        target.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        out.resolve("Tune13Wear.sha256").writeText(digest.digest().joinToString("") { "%02x".format(it) })
    }
}

if (providers.gradleProperty("tune13.bundleWear").orNull != "false" && findProject(":wearos") != null) {
    evaluationDependsOn(":wearos")
    androidComponents.onVariants { variant ->
        val flavor = variant.productFlavors.firstOrNull { it.first == "env" }?.second ?: return@onVariants
        val type = variant.buildType ?: return@onVariants
        // The benchmark build has no watch counterpart.
        if (type != "debug" && type != "release") return@onVariants
        val cap = variant.name.replaceFirstChar { it.uppercase() }
        val wearAssemble = project(":wearos").tasks.named("assemble$cap")
        val bundle = tasks.register<BundleWearApk>("bundleWearApk$cap") {
            dependsOn(wearAssemble)
            apks.from(project(":wearos").layout.buildDirectory.dir("outputs/apk"))
            targetFlavor.set(flavor)
            targetBuildType.set(type)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(bundle, BundleWearApk::outputDir)
    }
}
