# Pointing the app at this server, and pointing it back

`switch-server.sh` edits the value the app already reads. It changes no app
logic, adds no reference to this directory, and can be undone with one command.

```bash
./switch-server.sh --status          # every place an address is named, and what it says
./switch-server.sh --app  https://tune13-party.you.workers.dev   # local.properties only
./switch-server.sh --bake https://tune13-party.you.workers.dev   # also the two gradle fallbacks
./switch-server.sh --presence https://tune13-party.you.workers.dev  # also Presence.kt
./switch-server.sh --revert          # put all of it back
```

`--status` on the day upstream dies is the thing to run first: it prints the
current value in each of the four places in one screen.

## The four places, in the order a build reads them

1. `local.properties` (`LISTEN_TOGETHER_SERVER=...`, gitignored). Written by CI
   from the repository secret, or by hand for a local build. Wins over
   everything below.
2. `app/build.gradle.kts` and `tv/build.gradle.kts`, the `?: "https://..."` line.
   The fallback when neither the property nor the environment variable is set.
   Used only by a build made without either.
3. The GitHub Actions secret `LISTEN_TOGETHER_SERVER`. CI writes it into
   `local.properties`, so for a release build this is the one that matters.
4. `Presence.kt`, `const val ENDPOINT`. A separate hardcoded address for the
   open-app counter. Not part of the party protocol: leaving it alone keeps
   parties working and only leaves the "listening now" count on the old server.

And above all four: whatever is typed into the app's own **Party server** field,
which persists per device and needs no build at all.

## What `--bake` and `--presence` do to the repository

They edit three tracked files. That is a real change to app source, so it shows
up in `git diff` and you decide whether to commit it. `--revert` restores all
three to the strings they had, byte for byte, and clears the
`local.properties` line.

Nothing here is applied by default, and nothing outside this directory calls it.
