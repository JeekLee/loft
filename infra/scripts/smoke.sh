#!/usr/bin/env bash
# HTTP smoke test of a running prod stack (through nginx), e.g. after deploy or a loft-verify run.
#   bash infra/scripts/smoke.sh [base-url] [ws-origin]
# Defaults: http://127.0.0.1:8088 and https://loft.jeeklee.com (the origin the server must accept).
# Needs curl and node >= 22 (global WebSocket).
set -euo pipefail

base="${1:-http://127.0.0.1:8088}"
origin="${2:-https://loft.jeeklee.com}"
failures=0

pass() { echo "ok   $*"; }
fail() { echo "FAIL $*" >&2; failures=$((failures + 1)); }

status_of() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

expect_status() {
  local want="$1" path="$2"
  local got
  got="$(status_of "$base$path")"
  [ "$got" = "$want" ] && pass "$path -> $got" || fail "$path -> $got (want $want)"
}

expect_security_headers() {
  local path="$1" headers
  headers="$(curl -s -o /dev/null -D - "$base$path" | tr -d '\r')"
  local h
  for h in \
    "strict-transport-security: max-age=" \
    "x-content-type-options: nosniff" \
    "x-frame-options: DENY" \
    "referrer-policy: strict-origin-when-cross-origin" \
    "content-security-policy: default-src 'self'" \
    "frame-ancestors 'none'"; do
    grep -qiF -- "$h" <<<"$headers" && pass "$path has '$h'" || fail "$path missing '$h'"
  done
}

expect_status 200 /
expect_status 200 /some/deep/link
curl -s "$base/some/deep/link" | grep -q '<div id="root">' && pass "deep link serves index.html" \
  || fail "deep link does not serve index.html"
curl -s "$base/actuator/health" | grep -q '"status":"UP"' && pass "/actuator/health UP" || fail "/actuator/health not UP"
expect_status 404 /actuator/env
expect_status 404 /actuator/metrics

# Static, SPA fallback, proxied and nginx-generated error responses all carry the headers.
for path in / /index.html /some/deep/link /actuator/health /actuator/env; do
  expect_security_headers "$path"
done
asset="$(curl -s "$base/" | grep -o '/assets/[^"]*\.js' | head -n 1 || true)"
if [ -n "$asset" ]; then expect_security_headers "$asset"; else fail "no /assets/*.js in index.html"; fi

# WebSocket: ping/pong with the accepted origin, handshake refused for another one.
ws_url="$(sed -e 's#^http#ws#' <<<"$base")/ws"
if node - "$ws_url" "$origin" "https://evil.example" <<'JS'
const [url, good, evil] = process.argv.slice(2);
const timeout = (ms) => new Promise((_, reject) => setTimeout(() => reject(new Error("timeout")), ms));
const connect = (origin) => new Promise((resolve, reject) => {
  const ws = new WebSocket(url, { headers: { Origin: origin } });
  ws.binaryType = "arraybuffer";
  ws.onopen = () => resolve(ws);
  ws.onerror = () => reject(new Error(`handshake refused for ${origin}`));
});
// ClientMessage{ping{client_sent_at_ms=1234}}; the Pong echoes 1234 (field 10 -> field 1 = d2 09).
const ping = new Uint8Array([0x0a, 0x03, 0x08, 0xd2, 0x09]);
try {
  const ws = await Promise.race([connect(good), timeout(5000)]);
  const reply = await Promise.race([
    new Promise((resolve) => { ws.onmessage = (m) => resolve(Buffer.from(m.data).toString("hex")); ws.send(ping); }),
    timeout(5000),
  ]);
  ws.close();
  if (!reply.startsWith("52") || !reply.includes("08d209")) throw new Error(`unexpected reply ${reply}`);
  console.log(`ok   ws ping/pong with Origin ${good} (${reply})`);
} catch (e) {
  console.error(`FAIL ws with Origin ${good}: ${e.message}`);
  process.exit(1);
}
try {
  const ws = await Promise.race([connect(evil), timeout(5000)]);
  ws.close();
  console.error(`FAIL ws handshake accepted for Origin ${evil}`);
  process.exit(1);
} catch (e) {
  console.log(`ok   ws handshake refused for Origin ${evil}`);
}
JS
then :; else failures=$((failures + 1)); fi

if [ "$failures" -gt 0 ]; then
  echo "smoke: $failures check(s) failed" >&2
  exit 1
fi
echo "smoke: all checks passed ($base)"
