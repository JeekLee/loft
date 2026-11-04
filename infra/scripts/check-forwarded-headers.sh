#!/usr/bin/env bash
# Checks which forwarding headers the web image's nginx sends upstream, whatever the client sends.
# Runs the image against a Node echo/WebSocket upstream (aliased `server`) on a throwaway network, so it needs
# no database, Spring server or login and never touches a running stack.
#   bash infra/scripts/check-forwarded-headers.sh [web-image]   (default: loft-web:local)
set -euo pipefail

image="${1:-loft-web:local}"
tag="loft-fwd-check-$$"
port=18099
failures=0

cleanup() {
  docker rm -f "$tag-web" "$tag-echo" >/dev/null 2>&1 || true
  docker network rm "$tag" >/dev/null 2>&1 || true
  rm -rf "$tmp"
}
tmp="$(mktemp -d)"
trap cleanup EXIT

# Upstream (aliased `server`, port 8080): echoes the forwarding headers it received, and completes a real
# WebSocket handshake (101 + Sec-WebSocket-Accept) when Upgrade/Connection arrive, so /ws proxying is proven
# end to end without a Spring server or a login.
cat >"$tmp/upstream.mjs" <<'NODE'
import { createHash } from "node:crypto";
import { createServer } from "node:http";

const h = (headers, name) => headers[name] ?? "";
const fields = [["host", "host"], ["xfh", "x-forwarded-host"], ["xfp", "x-forwarded-proto"],
  ["xff", "x-forwarded-for"], ["xri", "x-real-ip"], ["forwarded", "forwarded"], ["prefix", "x-forwarded-prefix"],
  ["port", "x-forwarded-port"], ["ssl", "x-forwarded-ssl"], ["upgrade", "upgrade"]];
const echo = (headers) => fields.map(([label, name]) => `${label}=${h(headers, name)}`).join("\n") + "\n";

const server = createServer((req, res) => {
  res.writeHead(200, { "content-type": "text/plain" });
  res.end(echo(req.headers));
});
// Node emits `upgrade` only when both Upgrade and Connection: upgrade reached it.
server.on("upgrade", (req, socket) => {
  const key = h(req.headers, "sec-websocket-key");
  if (req.url === "/ws" && key) {
    const accept = createHash("sha1").update(key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").digest("base64");
    socket.end(`HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${accept}\r\n\r\n`);
  } else {
    const body = echo(req.headers);
    socket.end(`HTTP/1.1 200 OK\r\ncontent-type: text/plain\r\ncontent-length: ${Buffer.byteLength(body)}\r\nconnection: close\r\n\r\n${body}`);
  }
});
server.listen(8080);
NODE

docker network create "$tag" >/dev/null
docker run -d --name "$tag-echo" --network "$tag" --network-alias server \
  -v "$tmp/upstream.mjs:/upstream.mjs:ro" node:24-alpine node /upstream.mjs >/dev/null
docker run -d --name "$tag-web" --network "$tag" -p "127.0.0.1:$port:80" "$image" >/dev/null
for _ in $(seq 1 30); do
  curl -sf -o /dev/null "http://127.0.0.1:$port/api/ready" && break
  sleep 0.5
done

expect() {
  local label="$1" body="$2" line="$3"
  grep -qx -- "$line" <<<"$body" && echo "ok   $label: $line" \
    || { echo "FAIL $label: want '$line'" >&2; echo "$body" | sed 's/^/     /' >&2; failures=$((failures + 1)); }
}

spoof=(
  -H 'Forwarded: for=6.6.6.6;host=evil.example;proto=http'
  -H 'X-Forwarded-Host: evil.example'
  -H 'X-Forwarded-For: 6.6.6.6'
  -H 'X-Forwarded-Prefix: /evil'
  -H 'X-Forwarded-Port: 444'
  -H 'X-Forwarded-Ssl: on'
  -H 'X-Real-IP: 6.6.6.6'
)

# Direct request (no Cloudflare): every forwarding header comes from nginx itself.
body="$(curl -s "${spoof[@]}" -H 'X-Forwarded-Proto: https' -H 'Upgrade: h2c' -H 'Connection: Upgrade' \
  "http://127.0.0.1:$port/api/echo")"
expect direct "$body" "host=127.0.0.1:$port"
expect direct "$body" "xfh=127.0.0.1:$port"
expect direct "$body" "xfp=http"
expect direct "$body" "forwarded="
expect direct "$body" "prefix="
expect direct "$body" "port="
expect direct "$body" "ssl="
expect direct "$body" "upgrade="
grep -q '6\.6\.6\.6' <<<"$body" && { echo "FAIL direct: spoofed client IP reached upstream" >&2; failures=$((failures + 1)); } \
  || echo "ok   direct: spoofed client IP dropped"

# Through the tunnel: Cloudflare sets CF-Connecting-IP and X-Forwarded-Proto: https.
body="$(curl -s "${spoof[@]}" -H 'CF-Connecting-IP: 203.0.113.7' -H 'X-Forwarded-Proto: https' \
  "http://127.0.0.1:$port/api/echo")"
expect tunnel "$body" "xfp=https"
expect tunnel "$body" "xff=203.0.113.7"
expect tunnel "$body" "xri=203.0.113.7"
expect tunnel "$body" "forwarded="
expect tunnel "$body" "prefix="
expect tunnel "$body" "port="

# Only /ws forwards Upgrade/Connection, and a real handshake through nginx ends in 101 with the upstream's
# Sec-WebSocket-Accept (RFC 6455 sample key -> s3pPLMBiTxaQ9kYGzzhZRbK+xOo=).
ws_headers="$(curl -s -o /dev/null -D - --max-time 5 -H 'Connection: Upgrade' -H 'Upgrade: websocket' \
  -H 'Sec-WebSocket-Version: 13' -H 'Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==' "http://127.0.0.1:$port/ws" | tr -d '\r' || true)"
expect ws "$(head -n 1 <<<"$ws_headers" | cut -d' ' -f2)" "101"
expect ws "$(grep -i '^sec-websocket-accept:' <<<"$ws_headers" | sed 's/^[^:]*: */sec-websocket-accept: /')" \
  "sec-websocket-accept: s3pPLMBiTxaQ9kYGzzhZRbK+xOo="

if [ "$failures" -gt 0 ]; then
  echo "check-forwarded-headers: $failures check(s) failed" >&2
  exit 1
fi
echo "check-forwarded-headers: all checks passed ($image)"
