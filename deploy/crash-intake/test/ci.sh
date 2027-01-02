#!/usr/bin/env bash
# The intake's own gate, run the way the party server's is.
#
# Five phases, because two of them need the store to start empty and one needs a
# retention of zero. Each gets its own server, its own port and its own
# persistence directory, and the directory is deleted before it starts: a phase
# that inherited the last one's reports would count them and pass or fail for a
# reason that has nothing to do with the code. Deleting a directory a server is
# still holding open does not clear it, which is why the directory is per phase
# rather than one shared and emptied.
#
#   cd deploy/crash-intake && bash test/ci.sh
#
# Nothing is skipped. A server that does not come up is a failure with its log,
# never a pass, and the script exits non-zero if any phase does.
set -uo pipefail

cd "$(dirname "$0")/.." || exit 1

BASE_PORT=${BASE_PORT:-8787}
FAILURES=0
SERVER_PID=""
PORT=0

stop_server() {
  if [ -n "${SERVER_PID}" ]; then
    # wrangler runs workerd as a child; the group is what has to go.
    kill -TERM -"${SERVER_PID}" 2>/dev/null || kill -TERM "${SERVER_PID}" 2>/dev/null
    wait "${SERVER_PID}" 2>/dev/null
    SERVER_PID=""
  fi
}

up() {
  curl -fsS -m 2 "http://127.0.0.1:${PORT}/health" >/dev/null 2>&1
}

run_phase() {
  local phase=$1
  local offset=$2
  shift 2
  PORT=$((BASE_PORT + offset))
  local state=".wrangler/ci-${phase}"
  rm -rf "${state}"
  npx wrangler dev --port "${PORT}" --persist-to "${state}" \
    --var READ_TOKEN:test-token "$@" > "ci-${phase}.log" 2>&1 &
  SERVER_PID=$!

  local started=0
  for _ in $(seq 1 60); do
    if up; then started=1; break; fi
    sleep 1
  done
  if [ "${started}" -ne 1 ]; then
    echo "FAILED: the server did not come up for ${phase}"
    cat "ci-${phase}.log"
    FAILURES=$((FAILURES + 1))
    stop_server
    return
  fi

  echo "=== ${phase} (port ${PORT})"
  BASE_URL="http://127.0.0.1:${PORT}" node test/intake.mjs "${phase}"
  if [ $? -ne 0 ]; then FAILURES=$((FAILURES + 1)); fi
  stop_server
}

run_phase shape 0
run_phase memory 1
run_phase stops 2
RATE_PER_MINUTE=10 run_phase rate 3 --var RATE_PER_MINUTE:10
run_phase retention 4 --var RETENTION_DAYS:0

if [ "${FAILURES}" -ne 0 ]; then
  echo "${FAILURES} phase(s) failed"
  exit 1
fi
echo "every phase passed"
