#!/usr/bin/env bash
# The real app against the real connector, on this machine: starts `wrangler dev` (server/)
# with a throwaway key and runs LiveServerTest, which links, asks for a page and marks it as
# Claude would. Needs the toolchain in the environment (CLAUDE.md) and server/node_modules.
# Extra arguments go to gradle (e.g. -I an init script).
set -euo pipefail
cd "$(dirname "$0")/.."
PORT=$((9000 + RANDOM % 500))
KEY="live-check-$RANDOM$RANDOM"
printf 'CONECTOR_KEY=%s\n' "$KEY" > server/.dev.vars
rm -rf server/.wrangler/state
( cd server && exec setsid npx wrangler dev --port "$PORT" --ip 127.0.0.1 > /dev/null 2>&1 ) &
DEV=$!
trap 'kill -- -$DEV 2>/dev/null || kill $DEV 2>/dev/null; rm -f server/.dev.vars' EXIT
for _ in $(seq 120); do curl -sf "http://127.0.0.1:$PORT/" > /dev/null && break; sleep 0.5; done
CUADERNO_LIVE="http://127.0.0.1:$PORT|$KEY" gradle "$@" :app:testDebugUnitTest --tests 'com.cuaderno.app.LiveServerTest' -i \
    | grep -E "live check ok|LiveServerTest > |FAILED|AssertionError" || true
grep -q 'failures="0"' app/build/test-results/testDebugUnitTest/TEST-com.cuaderno.app.LiveServerTest.xml
grep -q 'skipped="0"' app/build/test-results/testDebugUnitTest/TEST-com.cuaderno.app.LiveServerTest.xml
echo "live check passed"
