The app's YouTube support rests on three third-party pieces that ship fixes for YouTube's changes on their own schedule, and at least one of them now has a newer release than this repository pins. This is the routine update, not an emergency: nothing has broken yet.

<!--TABLE-->

**Nothing here has been changed.** A bump needs a build, a device and a look at the Check run:

1. **innertubex** — `app/build.gradle.kts` (`innertubex-android`) and `shared/build.gradle.kts` (`innertubex`). If its release notes move the Ktor or kotlinx.serialization floor, the versions beside it in both files move with it.
2. **NewPipeExtractor** — `app/build.gradle.kts`, `tv/build.gradle.kts` and `shared/build.gradle.kts`. The phone and TV modules re-jar it to drop its own `Utils` class, so the version also appears in the strip task's file name.
3. **youtubei.js / googlevideo / bgutils-js** — `web/app/package.json`, pinned exactly. Then `pnpm install` in `web/` so `web/pnpm-lock.yaml` records the same specifier; the `--frozen-lockfile` install in the Web and Desktop workflows fails if it does not.

Then run the **Extractor drill** workflow: it extracts a track through the fallback path for real, which is the only check that says whether a new version still works against today's YouTube. Play one track and save one download on a device before cutting a release.

A row marked `quiet for Nd` is a library with no release in over 180 days. That is worth knowing before YouTube changes: if it has stopped shipping, the maintained alternative belongs in its place rather than an old pin.

_Opened and updated by the Extractor versions workflow. It closes this issue once everything pinned is current again._
