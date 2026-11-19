#!/usr/bin/env bash
# HTTP smoke test of a running prod stack (through nginx), e.g. after deploy or a loft-verify run.
#   bash infra/scripts/smoke.sh [base-url] [public-origin] [deploy|rollback]
# Defaults: http://127.0.0.1:8088 and https://loft.jeeklee.com (the public origin: OAuth redirect_uri host,
# WebSocket Origin). On a plain-http base (local nginx port) requests that depend on the public host carry
# what the Cloudflare tunnel adds (Host, CF-Connecting-IP, X-Forwarded-Proto: https).
# Needs curl and node >= 22. Nothing here logs in: production has no dev login (ADR-0009).
set -euo pipefail

base="${1:-http://127.0.0.1:8088}"
origin="${2:-https://loft.jeeklee.com}"
mode="${3:-deploy}"
case "$mode" in deploy | rollback) ;; *) echo "smoke: invalid mode $mode" >&2; exit 1 ;; esac
public_host="${origin#*://}"
failures=0

pass() { echo "ok   $*"; }
fail() { echo "FAIL $*" >&2; failures=$((failures + 1)); }

tunnel=()
case "$base" in
  http://*) tunnel=(-H "Host: $public_host" -H "CF-Connecting-IP: 203.0.113.7" -H "X-Forwarded-Proto: https") ;;
esac

status_of() { curl -s -o /dev/null --max-time 10 -w '%{http_code}' "$@"; }
headers_of() { curl -s -o /dev/null --max-time 10 -D - "$@" | tr -d '\r'; }
header_value() { { grep -i "^$1:" || true; } | head -n 1 | cut -d' ' -f2-; }
# Prints "<host> <redirect_uri> <client_id kind>" of an absolute URL, or "relative <url>". The client id itself
# is never printed: only "placeholder" (an example/dev value such as change-me…) or "set".
url_parts() {
  node -e 'const raw = process.argv[1];
    if (!/^[a-z]+:\/\//i.test(raw)) { console.log(`relative ${raw}`); process.exit(0); }
    const u = new URL(raw);
    const id = u.searchParams.get("client_id") ?? "";
    const kind = id === "" ? "missing" : /change-me|placeholder/i.test(id) ? "placeholder" : "set";
    console.log(`${u.host} ${u.searchParams.get("redirect_uri") ?? "-"} ${kind}`);' "$1"
}

expect_status() {
  local want="$1" path="$2"
  local got
  got="$(status_of "$base$path")"
  [ "$got" = "$want" ] && pass "$path -> $got" || fail "$path -> $got (want $want)"
}

expect_spa() {
  local path="$1" got body
  got="$(status_of "$base$path")"
  body="$(curl -s --max-time 10 "$base$path")"
  [ "$got" = 200 ] && grep -q '<div id="root">' <<<"$body" && pass "$path -> 200 SPA" || fail "$path -> $got, not the SPA"
}

expect_security_headers() {
  local path="$1" headers
  headers="$(headers_of "$base$path")"
  local h
  for h in \
    "strict-transport-security: max-age=" \
    "x-content-type-options: nosniff" \
    "x-frame-options: DENY" \
    "referrer-policy: strict-origin-when-cross-origin" \
    "content-security-policy: default-src 'self'" \
    "connect-src 'self' wss://loft.jeeklee.com wss://lk.loft.jeeklee.com https://lk.loft.jeeklee.com https://ax4yxkqaarae.objectstorage.ap-chuncheon-1.oci.customer-oci.com;" \
    "media-src 'self' blob: https://ax4yxkqaarae.objectstorage.ap-chuncheon-1.oci.customer-oci.com;" \
    "frame-src https://w.soundcloud.com;" \
    "frame-ancestors 'none'"; do
    # Exactly one copy: nginx owns these headers and hides Spring Security's.
    [ "$(grep -ciF -- "$h" <<<"$headers")" = 1 ] && pass "$path has '$h'" || fail "$path: '$h' missing or duplicated"
  done
}

# --- SPA and actuator ---
expect_spa /
expect_spa /some/deep/link
expect_spa /login
expect_spa "/login?error=access_denied"
curl -s "$base/actuator/health" | grep -q '"status":"UP"' && pass "/actuator/health UP" || fail "/actuator/health not UP"
expect_status 404 /actuator/env
expect_status 404 /actuator/metrics

# --- API: anonymous callers get 401 JSON, never a login redirect ---
me_headers="$(headers_of "$base/api/me")"
me_body="$(curl -s --max-time 10 "$base/api/me")"
[ "$(head -n 1 <<<"$me_headers" | cut -d' ' -f2)" = 401 ] && pass "/api/me anonymous -> 401" || fail "/api/me anonymous: $(head -n 1 <<<"$me_headers")"
grep -q '"code":"COM-401"' <<<"$me_body" && pass "/api/me body has COM-401" || fail "/api/me body: $me_body"
header_value content-type <<<"$me_headers" | grep -qi 'application/json' && pass "/api/me 401 is JSON" || fail "/api/me 401 is not JSON"
grep -qi '^set-cookie: LOFT_SESSION=' <<<"$me_headers" && fail "/api/me anonymous created a session" || pass "/api/me anonymous creates no session"
xsrf="$(grep -i '^set-cookie: XSRF-TOKEN=' <<<"$me_headers" | head -n 1 | sed -e 's/^[^=]*=//' -e 's/;.*//' || true)"
[ -n "$xsrf" ] && pass "/api/me issues XSRF-TOKEN" || fail "/api/me did not issue XSRF-TOKEN"

# Dev login does not exist in production: anonymous (with a valid CSRF pair) -> 401 like any API path (R19).
dev="$(status_of -X POST -H 'Content-Type: application/json' -H "X-XSRF-TOKEN: $xsrf" -b "XSRF-TOKEN=$xsrf" \
  --data '{"email":"smoke@example.com"}' "$base/api/dev/login")"
[ "$dev" = 401 ] && pass "POST /api/dev/login anonymous -> 401" || fail "POST /api/dev/login anonymous -> $dev (want 401; never 2xx)"

# Voice join token (M3, VOC-): the security chain answers before routing, so an anonymous caller (valid CSRF pair)
# gets 401 COM-401 whether loft.features.voice is on (controller exists) or off (no controller; signed-in users
# would get 404). Never a token without a session. Verified on a local stack with both flag values (V10 report).
voice_body="$(curl -s --max-time 10 -w '\n%{http_code}' -X POST -H "X-XSRF-TOKEN: $xsrf" -b "XSRF-TOKEN=$xsrf" \
  "$base/api/voice/token")"
voice="$(tail -n 1 <<<"$voice_body")"
if [ "$voice" = 401 ] && grep -q '"code":"COM-401"' <<<"$voice_body"; then pass "POST /api/voice/token anonymous -> 401 COM-401"
else fail "POST /api/voice/token anonymous -> $voice (want 401 COM-401; never a token)"; fi

# Notifications: anonymous security boundary.
notifications="$(status_of "$base/api/me/notifications")"
[ "$notifications" = 401 ] && pass "GET /api/me/notifications anonymous -> 401" || fail "GET /api/me/notifications anonymous -> $notifications (want 401)"

# The API description is dev-only. nginx does not proxy /v3 or /swagger-ui at all (SPA fallback), and the
# server has no springdoc in production (anonymous 401, OpenApiProductionIT): never an OpenAPI document.
for path in /v3/api-docs /swagger-ui.html /api/v3/api-docs; do
  got="$(status_of "$base$path")"
  body="$(curl -s --max-time 10 "$base$path")"
  if grep -q '"openapi"' <<<"$body"; then fail "$path serves an OpenAPI document"
  elif [ "$got" = 404 ] || [ "$got" = 401 ] || { [ "$got" = 200 ] && grep -q '<div id="root">' <<<"$body"; }; then
    pass "$path -> $got (no API description)"
  else fail "$path -> $got (unexpected)"; fi
done

# --- Security headers on static, SPA fallback, proxied, error and nginx-generated responses ---
for path in / /index.html /some/deep/link /login /api/me /actuator/health /actuator/env; do
  expect_security_headers "$path"
done
asset="$(curl -s "$base/" | grep -o '/assets/[^"]*\.js' | head -n 1 || true)"
if [ -n "$asset" ]; then expect_security_headers "$asset"; else fail "no /assets/*.js in index.html"; fi

# --- Caching (final review I2, Ruling R35) ---
# Hashed Vite output may be cached forever; art and maps keep their names across changes, so they must revalidate.
if [ -n "$asset" ]; then
  header_value cache-control <<<"$(headers_of "$base$asset")" | grep -q immutable \
    && pass "$asset is immutable (hashed)" || fail "$asset is not immutable"
fi
for path in /assets/art/maps/hall-1f.json /assets/art/avatar/avatar-manifest.json; do
  art_headers="$(headers_of "$base$path")"
  art_status="$(head -n 1 <<<"$art_headers" | cut -d' ' -f2)"
  art_cache="$(header_value cache-control <<<"$art_headers")"
  [ "$art_status" = 200 ] && pass "$path -> 200" || fail "$path -> $art_status (want 200)"
  if grep -q immutable <<<"$art_cache" || ! grep -q no-cache <<<"$art_cache"; then
    fail "$path Cache-Control: ${art_cache:-none} (want no-cache, never immutable)"
  else pass "$path Cache-Control: $art_cache"; fi
  grep -qi '^etag:' <<<"$art_headers" && pass "$path has an ETag (revalidation)" || fail "$path has no ETag"
done

# --- Studio security boundary and retained feature gates ---
# Anonymous studio requests must return the JSON security response, never a page or 5xx.
studio_body="$(curl -s --max-time 10 -w '\n%{http_code}' "$base/api/me/studio")"
studio="$(tail -n 1 <<<"$studio_body")"
if [ "$studio" = 401 ] && grep -q '"code":"COM-401"' <<<"$studio_body"; then pass "GET /api/me/studio anonymous -> 401 COM-401"
else fail "GET /api/me/studio anonymous -> $studio (want 401 COM-401)"; fi
# M23 events route: anonymous callers hit the security boundary (the emitted flag and server env prove launch).
# Skip only on rollback, whose target may predate this route.
if [ "$mode" != rollback ]; then
  gathering_body="$(curl -s --max-time 10 -w '\n%{http_code}' "$base/api/gatherings")"
  gathering_status="$(tail -n 1 <<<"$gathering_body")"
  if [ "$gathering_status" = 401 ] && grep -q '"code":"COM-401"' <<<"$gathering_body"; then pass "GET /api/gatherings anonymous -> 401 COM-401"
  else fail "GET /api/gatherings anonymous -> $gathering_status (want 401 COM-401)"; fi
fi
# Voice/perform/messages/events/neon are build-time gates (Dockerfile ARG/ENV; .dockerignore excludes .env.production).
# The voice token path also occurs in off builds, so check the emitted flag value too.
if [ -n "$asset" ]; then
  # Fetch entry and modulepreloaded shared chunks: Vite can move the inlined flags into a shared chunk.
  entry=""
  while IFS= read -r script; do
    entry+="$(curl -s --max-time 10 "$base$script")"
  done < <(curl -s --max-time 10 "$base/" | grep -o '/assets/[^"]*\.js' | sort -u)
  # End emitted bundle fetch
  if grep -q '/api/admin/studio-applications' <<<"$entry"; then pass "$asset has the admin studio screens"
  else fail "$asset lacks the admin studio screens"; fi
  if grep -Eq 'VITE_FEATURE_VOICE:[`"'"'"']true[`"'"'"']' <<<"$entry"; then pass "$asset is built with VITE_FEATURE_VOICE=true"
  else fail "$asset is built with voice off (want VITE_FEATURE_VOICE=true)"; fi
  for flag in PERFORM MESSAGES STUDIO_EVENTS; do
    if grep -Eq "VITE_FEATURE_$flag:"'[`"'"'"']true[`"'"'"']' <<<"$entry"; then pass "$asset is built with VITE_FEATURE_$flag=true"
    elif [ "$flag" = PERFORM ] && [ "$mode" = rollback ] && ! grep -q 'VITE_FEATURE_PERFORM:' <<<"$entry"; then
      pass "rollback: VITE_FEATURE_PERFORM absent in pre-M6 bundle; skipping only perform flag check"
    elif [ "$flag" = MESSAGES ] && [ "$mode" = rollback ] && ! grep -q 'VITE_FEATURE_MESSAGES:' <<<"$entry"; then
      pass "rollback: VITE_FEATURE_MESSAGES absent in pre-M22 bundle; skipping only messages flag check"
    elif [ "$flag" = STUDIO_EVENTS ] && [ "$mode" = rollback ] && ! grep -q 'VITE_FEATURE_STUDIO_EVENTS:' <<<"$entry"; then
      pass "rollback: VITE_FEATURE_STUDIO_EVENTS absent in pre-M23 bundle; skipping only studio_events flag check"
    else fail "$asset is built with $flag off (want VITE_FEATURE_$flag=true)"; fi
  done
  # Neon may be true or false; old rollback bundles may omit its flag entirely.
  if grep -Eq 'VITE_FEATURE_STUDIO_NEON:[`"'"'"'](true|false)[`"'"'"']' <<<"$entry"; then
    pass "$asset has an independently configured VITE_FEATURE_STUDIO_NEON"
  elif [ "$mode" = rollback ] && ! grep -q 'VITE_FEATURE_STUDIO_NEON:' <<<"$entry"; then
    pass "rollback: VITE_FEATURE_STUDIO_NEON absent in pre-M23 bundle; skipping neon flag check"
  else fail "$asset lacks a valid VITE_FEATURE_STUDIO_NEON value"; fi
  if grep -q '/api/voice/token' <<<"$entry"; then pass "$asset has the voice client (/api/voice/token)"
  else fail "$asset lacks the voice client (/api/voice/token)"; fi
fi

# --- WebSocket: no session, no upgrade (even from the accepted origin) ---
ws="$(status_of -H 'Connection: Upgrade' -H 'Upgrade: websocket' -H 'Sec-WebSocket-Version: 13' \
  -H 'Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==' -H "Origin: $origin" "$base/ws" || true)"
[ "$ws" = 401 ] && pass "/ws without a session -> 401 (no 101)" || fail "/ws without a session -> $ws (want 401)"
# A foreign Origin is refused before the login is looked at (RealtimeOriginFilter, final review Minor 5): this checks
# the deployed LOFT_WS_ALLOWED_ORIGINS through nginx without a session.
ws="$(status_of "${tunnel[@]}" -H 'Connection: Upgrade' -H 'Upgrade: websocket' -H 'Sec-WebSocket-Version: 13' \
  -H 'Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==' -H "Origin: https://evil.example" "$base/ws" || true)"
[ "$ws" = 403 ] && pass "/ws from a foreign Origin -> 403" || fail "/ws from a foreign Origin -> $ws (want 403)"

# --- Google login ---
oauth="$(headers_of "${tunnel[@]}" "$base/oauth2/authorization/google")"
oauth_status="$(head -n 1 <<<"$oauth" | cut -d' ' -f2)"
location="$(header_value location <<<"$oauth")"
want_redirect="$origin/login/oauth2/code/google"
# 302 or 303: server.tomcat.use-relative-redirects answers redirects with 303 (same for a GET navigation).
case "$oauth_status" in
  302 | 303) pass "/oauth2/authorization/google -> $oauth_status" ;;
  *) fail "/oauth2/authorization/google -> $oauth_status (want 302/303)" ;;
esac
if [ -n "$location" ]; then
  read -r host redirect_uri client_id <<<"$(url_parts "$location")"
  [ "$host" = accounts.google.com ] && pass "authorization redirect goes to accounts.google.com" || fail "authorization redirect host: $host"
  [ "$redirect_uri" = "$want_redirect" ] && pass "redirect_uri = $want_redirect" || fail "redirect_uri = $redirect_uri (want $want_redirect)"
  # A placeholder client id starts the server and builds a valid-looking redirect, but Google rejects it.
  # Local verify stacks (placeholder values on purpose) set LOFT_SMOKE_ALLOW_PLACEHOLDER_CLIENT=1.
  case "$client_id" in
    set) pass "client_id is a real value (not printed)" ;;
    placeholder) if [ "${LOFT_SMOKE_ALLOW_PLACEHOLDER_CLIENT:-0}" = 1 ]; then pass "client_id is a placeholder (allowed for this run)"
      else fail "client_id is still a placeholder (change-me/placeholder); set LOFT_GOOGLE_CLIENT_ID"; fi ;;
    *) fail "client_id missing from the authorization redirect" ;;
  esac
else
  fail "/oauth2/authorization/google has no Location"
fi
cookie="$(grep -i '^set-cookie: LOFT_SESSION=' <<<"$oauth" | head -n 1 || true)"
for attr in HttpOnly Secure "SameSite=Lax"; do
  grep -qi "; *$attr" <<<"$cookie" && pass "LOFT_SESSION has $attr" || fail "LOFT_SESSION lacks $attr: ${cookie:-no cookie}"
done

# Review Focus 5: forged forwarding headers do not move the redirect_uri or the post-login redirects.
forged=(-H 'X-Forwarded-Host: evil.example' -H 'Forwarded: for=6.6.6.6;host=evil.example;proto=https'
  -H 'X-Forwarded-Prefix: /evil' -H 'X-Forwarded-Port: 444')
location="$(headers_of "${tunnel[@]}" "${forged[@]}" "$base/oauth2/authorization/google" | header_value location)"
read -r host redirect_uri _ <<<"$(url_parts "${location:-missing}")"
[ "$redirect_uri" = "$want_redirect" ] && pass "forged X-Forwarded-Host: redirect_uri unchanged" \
  || fail "forged X-Forwarded-Host: redirect_uri = $redirect_uri"
location="$(headers_of "${tunnel[@]}" "${forged[@]}" "$base/login/oauth2/code/google?error=access_denied&state=smoke" \
  | header_value location)"
case "$location" in
  /login\?error*) pass "forged X-Forwarded-Host: login failure redirect stays relative ($location)" ;;
  *) fail "forged X-Forwarded-Host: login failure redirect = ${location:-none} (want /login?error...)" ;;
esac

if [ "$failures" -gt 0 ]; then
  echo "smoke: $failures check(s) failed" >&2
  exit 1
fi
echo "smoke: all checks passed ($base)"
