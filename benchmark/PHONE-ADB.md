# A real number, from Khaled's phone

The emulator route gives a direction on a free runner, but its frame times are
SwiftShader drawing every frame in software on two cores, and two runs of the
same code came out 19.5% apart. When a change is small enough that the emulator
cannot see it, the honest instrument is the phone the app actually ships to.

This is that procedure. It is for the day a number is worth asking him for, not
for routine work: it needs his phone plugged in for about ten minutes.

## What is needed, once

- `adb` on the laptop (Android platform tools, `adb version` works).
- The phone unlocked, Developer options on, USB debugging on.
- The USB cable. Wireless debugging works too, but the cable is steadier for a
  measurement.

Check the phone is visible before anything else:

```bash
adb devices -l
```

One line ending in `device` is what you want. `unauthorized` means the phone has
not accepted the computer yet: unlock it and tap Allow on the prompt.

## Measure a head

The benchmark module measures the app's `benchmark` build: the release build with
R8 on, debug-signed, under its own package, so it never replaces the app he uses.

```bash
# one checkout of the branch being measured
git clone --depth 1 --branch <branch> https://github.com/Khaledhassan12/TUNE-13.git tune13-bench
cd tune13-bench

# the app reads these from local.properties; empty values are fine for a
# measurement, nothing here needs the Last.fm keys
printf 'LASTFM_API_KEY=\nLASTFM_SECRET=\nLISTEN_TOGETHER_SERVER=\nADDON_AUTH_SERVER=\n' > local.properties
chmod +x gradlew

./gradlew :benchmark:connectedBenchmarkAndroidTest
```

It installs the benchmark build on the phone, cold-launches it five times, scrolls
once each time, and writes:

```
benchmark/build/outputs/connected_android_test_additional_output/benchmark/connected/<device>/<package>-benchmarkData.json
```

Read it with the same printer the workflow uses:

```bash
python3 benchmark/tools/print_metrics.py
```

## Compare two heads on the phone

Two numbers from two different sessions are not a comparison, for the same reason
they are not one on the emulator. Measure both heads in one sitting:

```bash
# terminal 1: the baseline checkout
cd tune13-bench-base && ./gradlew :benchmark:connectedBenchmarkAndroidTest
python3 benchmark/tools/print_metrics.py

# then the head, on the same phone, without unplugging anything
cd ../tune13-bench-head && ./gradlew :benchmark:connectedBenchmarkAndroidTest
python3 benchmark/tools/print_metrics.py
```

Then repeat the pair once more, in the reverse order, and treat the two baseline
numbers as the phone's own noise floor. A delta smaller than that floor is not a
win.

## What the numbers mean

- `frameDurationCpuMs` is how long the frames took on the CPU. On the phone this
  is the number that reflects the app; on the emulator it mostly reflects
  SwiftShader.
- `frameOverrunMs` is how late frames were against their deadline. Negative is
  early. This is the one that matches "it stutters".
- `frameCount` is how many frames the measured window produced. If it differs a
  lot between two runs, the app did different work, not faster work.

## Things that will waste the measurement

- The phone on battery saver, or hot from a previous run. Ten minutes idle first
  if it has been busy.
- A phone that is downloading updates, syncing photos, or on a weak network: the
  feed is YouTube's over the network, and a slow feed is a slow scroll.
- Animations switched off in Developer options. The benchmark sets nothing here;
  leave the phone as he uses it.
- Reading one run. Five iterations on a phone is steadier than on an emulator,
  but not steady enough to skip the second run.

## If it will not install

`INSTALL_FAILED_UPDATE_INCOMPATIBLE` or a signature error means an older debug
build of the benchmark package is on the phone from a previous session. Remove
it and run again:

```bash
adb uninstall khaled.hassan.tune13.benchmark
adb uninstall khaled.hassan.tune13.benchmarktests
```
