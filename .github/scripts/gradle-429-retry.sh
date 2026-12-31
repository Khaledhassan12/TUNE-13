#!/usr/bin/env bash
#
# Run Gradle, and retry only when the failure is Maven Central rate-limiting us.
#
# Maven Central answers 429 when one address asks for too much, and Gradle does
# not retry it: the artifact a run needs fails to download and the build goes red
# for a reason no commit caused. On 31 Dec 2026 that reddened two pull requests
# in a row (runs 53022256611 and 53022455565), both on
# org.robolectric:nativeruntime-dist-compat, which the unit-test runtime
# classpath carries and `lintDevDebug` resolves.
#
# Three attempts at most, and a retry only when the log says 429. Anything else -
# a missing artifact, a compile error, a lint error, a failing test - ends here on
# the first attempt with its own message. Retrying those would only make the same
# failure slower and quieter, which is the opposite of what a gate is for.
#
# Usage, from the repository root:
#   .github/scripts/gradle-429-retry.sh [gradle arguments]
#
# Every attempt prints which of the two it took, so a log shows whether a retry
# happened and why.

set +e
set -uo pipefail

attempt=1
while true; do
  log="$(mktemp)"
  ./gradlew "$@" 2>&1 | tee "$log"
  status="${PIPESTATUS[0]}"

  if [ "$status" -eq 0 ]; then
    exit 0
  fi

  if ! grep -qE 'status code 429|Too Many Requests' "$log"; then
    echo "Gradle failed on something that is not a rate limit; not retrying."
    exit "$status"
  fi

  if [ "$attempt" -ge 3 ]; then
    echo "Still rate-limited after $attempt attempts; giving up and leaving the 429 above as the failure."
    exit "$status"
  fi

  pause=$(( attempt * 20 ))
  echo "Maven Central answered 429 on attempt $attempt and nothing else failed; retrying in ${pause}s."
  sleep "$pause"
  attempt=$(( attempt + 1 ))
done
