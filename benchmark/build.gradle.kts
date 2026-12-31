plugins {
    id("com.android.test")
    id("org.jetbrains.kotlin.android")
}

/*
 * The measurement side of Home: launch it cold, scroll it once, and report
 * frames instead of a feeling.
 *
 * A module of its own on purpose. Nothing here is part of the app, nothing here
 * ships, and the app's build does not know it exists — it only points at the
 * app's own `benchmark` build type, which is the release build with R8 on,
 * debug-signed and under its own package so it never replaces an installed app.
 *
 * Run it on a device or an emulator with:
 *   ./gradlew :benchmark:connectedBenchmarkAndroidTest
 * A number from an emulator says which way a change moved, not how the phone
 * feels; the phone is the judge of that.
 */
android {
    // The app's benchmark build installs as khaled.hassan.tune13.benchmark, so
    // this module's own APK cannot use that package: installing it over the app
    // is rejected as a version downgrade (this APK is version code 0, the app's
    // is 98). The Kotlin package of the tests is unchanged.
    namespace = "khaled.hassan.tune13.benchmarktests"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The app carries a dev and a prod flavour. The number worth having is
        // the one the app Khaled actually installs would show, so: prod.
        missingDimensionStrategy("env", "prod")
        // androidx.benchmark refuses to report from an emulator without this,
        // and the only device CI can reach is an emulator. On a phone it changes
        // nothing: there is no emulator error to suppress. Set here rather than
        // on the command line because a runner argument passed with -P is not
        // compatible with Gradle configuration caching.
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR"
    }

    targetProjectPath = ":app"
    // The variant measured is the app's own `benchmark` build type, matched by
    // name: this module's benchmark build type against the app's.
    experimentalProperties["android.experimental.self-instrumenting"] = true

    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    // The Java side of this module compiles at 17, and the Kotlin side follows
    // whatever JDK runs Gradle. CI runs 21, which makes the two disagree and
    // fails the build: keep both at 17, the same way :app does.
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

androidComponents {
    beforeVariants(selector().all()) { variant ->
        variant.enable = variant.buildType == "benchmark"
    }
}

dependencies {
    implementation("androidx.test.ext:junit:1.3.0")
    implementation("androidx.test.uiautomator:uiautomator:2.3.0")
    implementation("androidx.benchmark:benchmark-macro-junit4:1.3.4")
}
