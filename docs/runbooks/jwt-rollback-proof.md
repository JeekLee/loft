# JWT cutover rollback proof (historical, retired)

**Obsolete after V45: images older than 051bce05 cannot boot on this schema; see
[ADR-0053](../adr/0053-jwt-verification-and-identity-issuance.md).** The script now
exits immediately with this message, before Docker checks, scratch files, secrets,
or any other drill setup. The owner approved immediate table removal on 2026-12-01.
The procedure below is retained only as a historical record for schemas through V44;
it is not an executable rollback procedure or evidence of a completed drill.
Never run a rollback drill on a VM or against production.

## Session table removal (PR 5)

V45 drops `loft.spring_session_attributes` and `loft.spring_session`, including their indexes, after V44 cleared all session rows. No stabilization period is required. Images older than the JWT cutover `051bce05` can no longer boot against this schema: their `spring_session` access fails. Roll back only to JWT-capable images at `051bce05` or later; the historical pre-cutover rollback drill below applied only through V44 and is now retired. DB restoration is not an auth rollback procedure.

## Historical inputs and execution gate

Obtain separate authorization for this Docker/HTTP/WebSocket drill. Keep the exact
pre-cutover **server and web pair** intended for rollback, referenced by digest;
the candidate is now main `c1574922` (V39–V43) (reconfirm at cutover). Record full old/new Git
SHAs and all four image digests as `OLD_SHA`, `NEW_SHA`, `OLD_SERVER`, `OLD_WEB`,
`NEW_SERVER`, `NEW_WEB`. Load images locally first. Retain these digests/tags outside
deploy pruning; `deploy.sh --rollback` only accepts its retained deployed-tag list.
Use a local default Docker context and the repository's pinned Node/pnpm tooling.

The retired entry point `bash infra/scripts/jwt-rollback-proof.sh --disposable-drill`
now always exits before setup. The following describes its former behavior.
`PROOF_EVIDENCE` optionally names a new result file. The script creates an isolated
random Compose project/network, random loopback web port, fresh DB volume, private
Redis, local generated secrets, and e2e-profile login. Nothing uses production
Compose or inherited service secrets. The trap removes containers, volume, and
private cookie/key files even on failure. Evidence contains only SHAs/digests,
schema ranks, stage statuses, cleanup counts and the final PASS; failed steps never
get a PASS. Do not enable shell tracing or attach raw HTTP/container logs.
The host scratch directory is 0700 and cookie jars are 0600. Disposable secret
files are 0444 inside that private directory so Compose bind-mounted secrets can
be read by each image's distinct service UID; no real secret file is used or changed.

The e2e profile substitutes isolated dev login for Google, using the image's real
identity/onboarding code. It verifies HTTP cookie attributes under the HTTP dev
contract; PR 4 also needs the separate HTTPS production-cookie and real OAuth-stub
suite, browser/web-flow tests, and TEMP allowlist proof. This probe exercises the
web image's SPA/static assets and nginx HTTP/WS proxy, not browser JavaScript.

## Ordered evidence

1. Boot the old pair on the fresh DB with its real Flyway validation. Record schema
   rank (V38 or actual latest pre-cutover). Seed COMPLETE and NICKNAME users, create
   old JDBC sessions, verify CSRF login, `/api/me`, onboarding and WS upgrade. Hash
   all users including `auth_version` without outputting user data.
2. Stop old server/web and boot J2 on **the same volume**. Require both session
   tables to remain and both row counts to be zero after the new DELETE migration.
   Verify unchanged seeded user/business fields and auth versions. Verify old
   session rejection, TEMP → avatar completion → ACCESS/REFRESH, token-kind header,
   refresh, logout, symmetric auth cookie removal, CSRF bootstrap, and WS upgrade.
3. Stop J2. Purge only `loft:auth:v1:family:*` and `loft:auth:v1:oauth:*` in the
   disposable Redis, recording only removed counts. Boot the **exact old pair**
   against the upgraded DB. Do not disable validation or rewrite Flyway history,
   checksums or future-version settings. Failure means rollback is not proven;
   introduce a compatible additive release and rerun instead of bypassing it.
4. Require old-session and JWT-only clients to be anonymous, then create a fresh
   old session and verify `/api/me`, saved onboarding, WS upgrade. Restart old server
   and verify that persisted principal deserialization and the same cookie work.
   Require identical migration history before/after rollback.
5. Stop old pair. Run the explicit auditable session cleanup transaction while the
   server is stopped (attributes, then sessions). The already-run Flyway DELETE
   will **not** execute twice. Keep the SQL action in evidence; do not edit history.
   Replace active key contents with a newly generated key, disjoint from all old
   active/previous keys (the proof has no previous key), then boot J2 again.
   Reject rollback sessions and stale JWT/refresh cookies; verify a fresh JWT login
   and WS. Require unchanged migration history. Only then write final PASS.

JWT cookies may remain during rollback (ACCESS/TEMP up to 930 seconds, REFRESH up
to 30 days): old images ignore them and they grant no session authority. Namespace
purge plus a disjoint JWT key set before forward cutover prevents resurrection.
PR 4 must expire the original host/Path=/ session cookie on the first JWT response
and prove no localStorage tokens. Keep JWT/Redis environment and Compose settings
through the rollback period. DB restoration is not an auth rollback procedure.
After PR 5 drops session tables, session-image rollback is forbidden.

## Dormant wiring required in PR 4

Import the refresh coordinator into the HTTP client and adapt final 401 vs temporary
unavailability in query handling. Supply CSRF-aware, same-origin raw refresh,
`navigator.locks` when available, and `browserRefreshChannel()`; do not send tokens
through messages. Call `logout()` before the request; perform viewer/CSRF bootstrap
after logout and on focus, ending viewer/world/LiveKit in every same-cookie tab.
4410 uses refresh + transient reconnect, preserving LiveKit and mic; 4401 hard
closes. Normal logout closes only its family and never invokes user-wide
RemoveParticipant; deletion retains the existing user-wide behavior.

Capture an `AuthRegistrationFence.begin()` ticket before parsing/verifying claims,
then pass verified user/family to `register`; release on every
failure/close, and use its registration monitor for registry insertion/event close.
Pending tickets remember up to 64 intervening event subjects, matched only after
claims are verified; unrelated family/user events do not reject the handshake.
Event saturation fails closed for that pending handshake. Registered sockets
close only for the matching family/user. A handshake starting after the event may
still authenticate with a valid copied claim, within the accepted access TTL.
Callbacks only enqueue I/O. Arm `AuthSocketExpiry` after registration; cancel on
close, check `beforeFrame()` before processing every frame. Expiry is exact `exp`,
independent of DB/Redis and the auxiliary sweep.

Construct `AuthMetrics` with the private actuator registry and inject it at the
identity issuance/refresh/revoke/OAuth, JWT observer, realtime and cleanup boundaries.
Its typed enum APIs admit no user/family/token/state/IP/error-text labels. Wire the
unregistered admission filter ahead of OAuth entry points using the ORIGINAL socket
peer **before** forwarding-header wrappers; supply only known private nginx proxy
addresses. It trusts XFF only from those peers and walks right-to-left to the first
untrusted hop; nginx must replace client-supplied forwarding headers. Apply the
separate family budget only after digest/generation verification in identity, never
by parsing an unverified fid. Map family refusals to COM-429/Retry-After too.
Budgets per minute: Google start 10/IP, callback 20/IP, refresh 60/IP plus 10/verified
family. Capacity is explicit and bounded; full maps reject new keys. No bean,
configuration scan, filter registration or active client import exists in PR 3.

## Redis and auth alert acceptance (no infrastructure deployed here)

Dataset is 128 MiB, container 256 MiB, `noeviction`, no persistence, private network.
Alert on `used_memory/maxmemory >= 70%` for five minutes; at 85%, PR 4 must reject
**new OAuth contexts/families** with 503 while prioritizing existing refresh/revoke.
Alert on RSS/container limit >= 85% for five minutes; any OOM write error or increase
in `evicted_keys` alerts immediately (expected evictions: zero). Observe auth key
counts and Redis restarts. Never fold Redis availability into server liveness.

In the disposable environment measure `MEMORY USAGE` for representative family and
OAuth keys, record bytes/key and expected concurrency/headroom. Include up to about
300 orphan families per TEMP token after repeated lost avatar-completion responses
at the existing avatar rate limit. Keep current+previous digests only; do not retain
or reissue successor bearer values. Carry forward PR 2's OIDC nonce reconstruction
review and older-generation reuse threat decision before cutover.

Initial five-minute alerts: refresh dependency errors >= 1% or auth 503 count >= 5;
investigate races >= 5% or reused count >= 3; refresh p95 > 500 ms alerts. Prove every
fixed result counter/timer, bounded series count, secret-free output, alert firing
and clearing before release. Metrics stay on existing private actuator paths; no
public nginx exposure. Tune only using recorded load evidence.

Static gate only for this PR: `bash -n infra/scripts/jwt-rollback-proof.sh`,
`shellcheck infra/scripts/jwt-rollback-proof.sh`, and
`node --check infra/scripts/jwt-rollback-probe.mjs`. This PR did not execute the drill.


### Cutover implementation choices (PR 4)

Refresh/logout retain O(1) current/previous digests. A matching recorded previous digest within 3 seconds returns 409 without mutation; the same digest at or after 3 seconds proves reuse and revokes the family and its sockets. Wrong current/previous digests, future generations and all unverifiable older generations return invalid without mutation. Reuse detection therefore covers a stolen bearer presented after exactly one legitimate rotation; older stolen bearers cannot succeed but cannot be authenticated as reuse once their digest is no longer retained. Knowing fid alone cannot revoke a family. No lifetime digest history or signed refresh envelope is added.

Production admission trusts only web at its pinned auth_backend address 172.30.80.10; the bridge subnet is 172.30.80.0/24. The gateway, Redis, PostgreSQL and all other peers are untrusted for forwarded headers. Server has neither a published port nor a default/host/external-network attachment. Web bridges ingress to that backend and replaces X-Forwarded-For with nginx’s edge client IP (CF-Connecting-IP, or the trusted local ingress peer). Compose fixes both the web IP and trusted address; an external environment override cannot widen trust. The limiter still supports numeric IPv4/IPv6 CIDRs for other environments. Backend retains normal outbound routing for Google/OCI/LiveKit calls.

Before the configured image tag or any container changes, deploy runs the read-only check-auth-network.py on the target host. It fails closed on Docker/host/VCN-route overlap with 172.30.80.0/24, except the exact existing Loft-owned auth_backend bridge and its own routes. Python3, iproute2 and Docker inspection must be available. Resolve any overlap before deploying; do not widen trust or change the subnet independently of Compose’s pinned web address. This deployment recreates PostgreSQL and Redis once when moving them onto auth_backend; volumes remain, but plan for a short database/Redis restart and deploy server/web atomically. Reconfirm the digest-pinned pre-cutover server/web pair at c1574922 before the rollback drill; no old image digest is claimed verified here.

Dynamic auth_backend peers are allocated only from 172.30.80.128/25; web’s static 172.30.80.10 is outside that pool. The subnet preflight handles Docker host/none networks with null IPAM.Config as having no subnets and runs before rollback rewrites LOFT_IMAGE_TAG, so a rejected preflight preserves the configured tag.
