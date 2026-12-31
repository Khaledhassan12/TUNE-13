#!/usr/bin/env bash
# The Worker's own gate: the scripts package.json defines, each run the way it
# needs to be run.
#
#   npm test              two real clients against a live server
#   npm run test:rate-limit   the per-address allowances, one at a time and in a
#                             burst, plus the invite page's own bucket
#   npm run test:rate-window  the limiter's table: sweep, ceiling, counter
#   npm run test:surface      what a member can make other members' phones do,
#                             and what the invite page tells the site it links to
#
# The first two talk to a server over HTTP and WebSockets, so this script starts
# one for each of them, on its own port and its own persistence directory, and
# stops it afterwards. They cannot share state: the create ceiling is two
# parties a minute per address and it outlives a restart, so a second suite
# against the same state would be refused for a reason that has nothing to do
# with the code under test. The third starts and stops its own server, on a port
# it picks, so it is run on its own.
#
# Every failure is a non-zero exit and a named suite. Nothing is skipped: if a
# server does not come up, that is a failure with its log, not a pass.
#
#   cd deploy/party-server-cf && bash test/ci.sh
set -uo pipefail

cd "$(dirname "$0")/.." || exit 1

PORT_TWO_CLIENT=8787
PORT_RATE_LIMIT=8788
SERVER_PID=""
FAILURES=0

stop_server() {
  if [ -n "${SERVER_PID}" ]; then
    # wrangler runs workerd as a child; the group is what has to go.
    kill -TERM -"${SERVER_PID}" 2>/dev/null || kill -TERM "${SERVER_PID}" 2>/dev/null
    wait "${SERVER_PID}" 2>/dev/null
    SERVER_PID=""
  fi
}

# start_server <port> <persist-dir> [VAR:value ...]
start_server() {
  local port="$1" persist="$2"
  shift 2
  local args=(dev --port "${port}" --ip 127.0.0.1 --persist-to "${persist}" --log-level warn)
  local var
  for var in "$@"; do args+=(--var "${var}"); done

  rm -rf "${persist}"
  mkdir -p "$(dirname "${persist}")"
  setsid npx wrangler "${args[@]}" >"${persist}.log" 2>&1 &
  SERVER_PID=$!

  local deadline=$((SECONDS + 120))
  while [ "${SECONDS}" -lt "${deadline}" ]; do
    if curl -fsS -m 2 "http://127.0.0.1:${port}/healthz" >/dev/null 2>&1; then
      echo "-- server on ${port} answered /healthz"
      return 0
    fi
    if ! kill -0 "${SERVER_PID}" 2>/dev/null; then
      break
    fi
    sleep 1
  done

  echo "-- FAIL: the server on ${port} never answered /healthz; its log:" >&2
  tail -40 "${persist}.log" >&2
  stop_server
  return 1
}

# run <name> <command...>
run() {
  local name="$1"
  shift
  echo
  echo "== ${name}"
  if timeout 300 "$@"; then
    echo "== ${name}: PASS"
  else
    local status=$?
    echo "== ${name}: FAIL (exit ${status})" >&2
    FAILURES=$((FAILURES + 1))
  fi
}

# 1. Two real clients, on a server whose heartbeat is quick enough to observe
#    and whose origin list is the test's own. Both are the overrides the README
#    documents; neither changes what the app sees in production.
if start_server "${PORT_TWO_CLIENT}" "${PWD}/.wrangler/ci-two-client" \
  STATE_HEARTBEAT_MS:4000 \
  ALLOWED_ORIGINS:https://party.example.test; then
  run "test (two clients)" npm test -- "http://127.0.0.1:${PORT_TWO_CLIENT}"
else
  FAILURES=$((FAILURES + 1))
fi
stop_server

# 2. The per-address allowances, from a state of their own.
if start_server "${PORT_RATE_LIMIT}" "${PWD}/.wrangler/ci-rate-limit"; then
  PARTY_BASE_URL="http://127.0.0.1:${PORT_RATE_LIMIT}" \
    run "test:rate-limit" npm run test:rate-limit
else
  FAILURES=$((FAILURES + 1))
fi
stop_server

# 3. The limiter's table. It starts its own server and reads its SQLite between
#    phases, so it takes no address and no state from here.
run "test:rate-window" npm run test:rate-window

# 4. The public surface: a member's artwork URLs, the invite page's headers and
#    what the limiter keeps. It also starts and stops its own server, because it
#    reads the object's SQLite with the server stopped.
run "test:surface" npm run test:surface

echo
if [ "${FAILURES}" -ne 0 ]; then
  echo "-- ${FAILURES} suite(s) failed" >&2
  exit 1
fi
echo "-- all Worker suites passed"
