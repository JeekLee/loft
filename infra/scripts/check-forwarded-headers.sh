#!/usr/bin/env bash
# Checks which forwarding headers the web image's nginx sends upstream, whatever the client sends.
# Runs the image against an echo upstream (aliased `server`) on a throwaway network, so it needs no
# database or Spring server and never touches a running stack.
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

cat >"$tmp/echo.conf" <<'NGINX'
server {
  listen 8080;
  location / {
    default_type text/plain;
    return 200 "host=$http_host\nxfh=$http_x_forwarded_host\nxfp=$http_x_forwarded_proto\nxff=$http_x_forwarded_for\nxri=$http_x_real_ip\nforwarded=$http_forwarded\nprefix=$http_x_forwarded_prefix\nport=$http_x_forwarded_port\nssl=$http_x_forwarded_ssl\nupgrade=$http_upgrade\n";
  }
}
NGINX

docker network create "$tag" >/dev/null
docker run -d --name "$tag-echo" --network "$tag" --network-alias server \
  -v "$tmp/echo.conf:/etc/nginx/conf.d/default.conf:ro" nginx:alpine >/dev/null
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

# Only /ws forwards Upgrade.
body="$(curl -s -H 'Upgrade: websocket' -H 'Connection: Upgrade' "http://127.0.0.1:$port/ws")"
expect ws "$body" "upgrade=websocket"

if [ "$failures" -gt 0 ]; then
  echo "check-forwarded-headers: $failures check(s) failed" >&2
  exit 1
fi
echo "check-forwarded-headers: all checks passed ($image)"
