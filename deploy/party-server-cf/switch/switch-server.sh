#!/usr/bin/env bash
# Point TUNE-13's Listen Together at a different party server, or put it back.
#
# Nothing in the app references this script: it edits the value the app already
# reads, in the one place a build takes it from. It changes no app logic.
#
#   ./switch-server.sh --status
#       Show every place a server address is named, and what each says now.
#
#   ./switch-server.sh --app https://tune13-party.you.workers.dev
#       Write LISTEN_TOGETHER_SERVER into local.properties. This is the whole
#       switch for a local build; local.properties is gitignored, so no app
#       file changes and nothing to commit.
#
#   ./switch-server.sh --bake https://tune13-party.you.workers.dev
#       Also change the built-in fallback in app/build.gradle.kts and
#       tv/build.gradle.kts, for builds made without local.properties and
#       without the CI secret. This edits two app files: check `git diff`
#       afterwards, and commit it or throw it away.
#
#   ./switch-server.sh --presence https://tune13-party.you.workers.dev
#       Also point the open-app counter (Presence.kt) at the same server.
#       Cosmetic: it feeds /api/stats/live and the README badge only. Edits an
#       app file, so check `git diff`.
#
#   ./switch-server.sh --revert
#       Put all four back to the built-in addresses the tree ships: the
#       Cloudflare Worker in deploy/party-server-cf.
#
# Every mode prints the change it makes before making it.
set -uo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../../.." && pwd)"
LOCAL_PROPS="$ROOT/local.properties"
APP_GRADLE="$ROOT/app/build.gradle.kts"
TV_GRADLE="$ROOT/tv/build.gradle.kts"
PRESENCE="$ROOT/shared/src/jvmSharedMain/kotlin/khaled/hassan/tune13/data/presence/Presence.kt"

# What --revert restores: the addresses the tree actually ships, which is the
# Cloudflare Worker in deploy/party-server-cf.
#
# These used to be upstream's Render service and upstream's Go host. The Render
# one now answers 503 "This service has been suspended by its owner", so a
# revert to it pointed the app at a party server that could not answer, and
# those two gradle fallbacks are what a build with no local.properties and no
# CI secret compiles in. Restoring the Worker is the only revert that leaves the
# app pointed somewhere that exists.
BUILTIN_FALLBACK="https://tune13-party.khaledhassan12.workers.dev"
BUILTIN_PRESENCE="https://tune13-party.khaledhassan12.workers.dev/api/presence"

# Set by any write that could not be made, so a mode that half worked exits
# non-zero instead of printing advice that assumes it finished.
SWITCH_FAILED=0

usage() { sed -n '2,30p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }

finish() {
  if [ "$SWITCH_FAILED" -ne 0 ]; then
    echo "One or more of the writes above did not take; see the messages." >&2
    exit 1
  fi
}

require_url() {
  case "$1" in
    https://*) ;;
    *) echo "the address must start with https:// (the app refuses anything else)" >&2; exit 1 ;;
  esac
  case "$1" in
    */) echo "drop the trailing slash: ${1%/}" >&2; exit 1 ;;
  esac
}

# set_local_props VALUE : update the key in place, or append it.
set_local_props() {
  local value="$1"
  touch "$LOCAL_PROPS"
  if grep -q '^LISTEN_TOGETHER_SERVER=' "$LOCAL_PROPS"; then
    local current
    current="$(grep '^LISTEN_TOGETHER_SERVER=' "$LOCAL_PROPS" | head -1 | cut -d= -f2-)"
    echo "local.properties: $current  ->  $value"
    # A literal replacement, not a regex: the address has dots and slashes in it.
    awk -v v="$value" '
      /^LISTEN_TOGETHER_SERVER=/ && !done { print "LISTEN_TOGETHER_SERVER=" v; done=1; next }
      { print }
    ' "$LOCAL_PROPS" > "$LOCAL_PROPS.tmp" && mv "$LOCAL_PROPS.tmp" "$LOCAL_PROPS"
  else
    echo "local.properties: (absent)  ->  $value"
    printf 'LISTEN_TOGETHER_SERVER=%s\n' "$value" >> "$LOCAL_PROPS"
  fi
}

# The built-in fallback in a gradle file, in either shape the two modules write
# it: tv keeps it as `?: "https://..."` in a chain of `?:` fallbacks, and the
# phone writes it inside `ifEmpty { "https://..." }` on a line of its own.
#
# Both shapes have to be matched. They were not, and this script then reported
# a change it had not made: --bake edited only the TV file, and --revert only
# looked like it worked because the phone file already held the value it was
# restoring. A revert that half works is worse than none, so the reader and the
# writer below share one pattern and the writer fails loudly on a file it could
# not match.
FALLBACK_LINE_RE='^([[:space:]]*)(\?: )?"https?://[^"]*"[[:space:]]*$'

gradle_fallback() {
  grep -E "$FALLBACK_LINE_RE" "$1" | head -1 | sed -E 's/.*"(https?:\/\/[^"]*)".*/\1/'
}

# set_gradle_fallback FILE VALUE : replace that line, keeping its indentation.
set_gradle_fallback() {
  local file="$1" value="$2"
  [ -f "$file" ] || { echo "missing $file" >&2; exit 1; }
  local current
  current="$(gradle_fallback "$file")"
  if [ -z "$current" ]; then
    echo "$file: no built-in fallback line found, nothing changed" >&2
    SWITCH_FAILED=1
    return 1
  fi
  echo "$(basename "$(dirname "$file")")/$(basename "$file"): fallback $current  ->  $value"
  sed -i.bak-switch -E "s#^([[:space:]]*)(\?: )?\"https?://[^\"]*\"[[:space:]]*\$#\1\2\"$value\"#" "$file"
  rm -f "$file.bak-switch"
  local written
  written="$(gradle_fallback "$file")"
  if [ "$written" != "$value" ]; then
    echo "$file: the write did not take (still $written)" >&2
    SWITCH_FAILED=1
    return 1
  fi
}

set_presence() {
  local value="$1"
  [ -f "$PRESENCE" ] || { echo "missing $PRESENCE" >&2; exit 1; }
  local current
  current="$(grep -E 'const val ENDPOINT = "https?://[^"]*"' "$PRESENCE" | sed -E 's/.*"(https?:\/\/[^"]*)".*/\1/')"
  echo "Presence.kt: ENDPOINT $current  ->  $value/api/presence"
  sed -i.bak-switch -E "s#const val ENDPOINT = \"https?://[^\"]*\"#const val ENDPOINT = \"$value/api/presence\"#" "$PRESENCE"
  rm -f "$PRESENCE.bak-switch"
}

status() {
  echo "Every place a party server address is named:"
  echo
  printf '  1. local.properties            '
  if [ -f "$LOCAL_PROPS" ] && grep -q '^LISTEN_TOGETHER_SERVER=' "$LOCAL_PROPS"; then
    grep '^LISTEN_TOGETHER_SERVER=' "$LOCAL_PROPS" | head -1 | cut -d= -f2-
  else
    echo "(not set)"
  fi
  local app_fallback tv_fallback
  app_fallback="$(gradle_fallback "$APP_GRADLE")"
  tv_fallback="$(gradle_fallback "$TV_GRADLE")"
  printf '  2. app/build.gradle.kts        %s\n' "${app_fallback:-(no fallback line found)}"
  printf '     tv/build.gradle.kts         %s\n' "${tv_fallback:-(no fallback line found)}"
  printf '  3. Presence.kt ENDPOINT        '
  grep -E 'const val ENDPOINT = "https?://[^"]*"' "$PRESENCE" | sed -E 's/.*"(https?:\/\/[^"]*)".*/\1/'
  echo '  4. GitHub Actions secret       LISTEN_TOGETHER_SERVER (not readable from here:'
  echo '                                 Settings -> Secrets and variables -> Actions)'
  echo
  echo "A build takes 1 if present, else 2, else the secret in CI writes 1 for you."
  echo "Anything typed into the app's own Party server field beats all of them."
}

MODE="${1:-}"
case "$MODE" in
  --status|"") status ;;
  --app)
    [ $# -ge 2 ] || usage; require_url "$2"; set_local_props "$2"
    echo
    echo "Done. Build as usual (or just type the same address in the app's Party server field)."
    finish ;;
  --bake)
    [ $# -ge 2 ] || usage; require_url "$2"
    set_local_props "$2"
    set_gradle_fallback "$APP_GRADLE" "$2"
    set_gradle_fallback "$TV_GRADLE" "$2"
    echo
    echo "These two are app files. 'git diff' shows the change; commit it or discard it."
    finish ;;
  --presence)
    [ $# -ge 2 ] || usage; require_url "$2"; set_presence "$2"
    echo
    echo "Presence.kt is an app file. 'git diff' shows the change."
    finish ;;
  --revert)
    set_local_props ""
    awk '
      /^LISTEN_TOGETHER_SERVER=$/ { next }
      { print }
    ' "$LOCAL_PROPS" > "$LOCAL_PROPS.tmp" && mv "$LOCAL_PROPS.tmp" "$LOCAL_PROPS"
    set_gradle_fallback "$APP_GRADLE" "$BUILTIN_FALLBACK"
    set_gradle_fallback "$TV_GRADLE" "$BUILTIN_FALLBACK"
    sed -i.bak-switch -E "s#const val ENDPOINT = \"https?://[^\"]*\"#const val ENDPOINT = \"$BUILTIN_PRESENCE\"#" "$PRESENCE"
    rm -f "$PRESENCE.bak-switch"
    echo "Put back: local.properties cleared, both gradle fallbacks and Presence.kt restored."
    echo "Nothing to commit: 'git status' should show no change under app/, tv/ or shared/."
    finish ;;
  *) usage ;;
esac
