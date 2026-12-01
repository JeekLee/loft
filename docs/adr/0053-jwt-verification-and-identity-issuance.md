# ADR-0053: JWT verification and identity issuance

Status: accepted, 2026-11-30; J2 cutover complete in #682. The implementation is active.

Identity authenticates and signs; support/security verifies claims without calling a bounded context.
Identity's `api.auth.JwtProvider` implements the app-owned `AccessTokens` port. Its placement is an
explicit addition to ADR-0045's identity feature packages. The former `api.security`/`api.session` packages are removed; OAuth and JWT endpoint adapters live in `api.auth`.
The narrow API layout rule allows identity `.auth`; no dependency direction is relaxed.

`JwtResolver` accepts only kid-selected HS256, `loft` issuer, sole `loft-web` audience, canonical UUID
subject/family/jti, integer nonnegative authVersion, and known roles. Access requires ROLE_USER;
TEMP requires only ROLE_TEMP with a distinct `temp+jwt` type. The verifier requires
`0 < exp - iat <= 900 seconds` for both token kinds. Allowed skew is configurable from zero
through 30 seconds: effective validity is at most 15 minutes plus skew for either kind.
Future iat is accepted through the skew boundary; expiry is rejected exactly at exp + skew.
No email, nickname, provider subject, or onboarding snapshot is embedded.
Keys and token result objects redact their string representation; parser causes never escape.
The active key signs, while active and optional previous keys verify. Deploy verification keys first,
switch active kid, wait the last old issuance + 15 minutes + skew + deployment margin, then remove
the old key. Rollback must retain the verification set for all unexpired tokens.

Identity refresh rechecks account existence, current role and family authVersion against the database.
It does not turn TEMP into access; onboarding completion calls regular issuance.
The additive V38 auth_version column is independent of JPA optimistic version and is read-only in
current persistence mappings, so session-era saves cannot reset it. Future logout-all writes must
increment it monotonically through an identity-owned database operation.

Opaque refresh is canonical UUID family + decimal generation + 256-bit random base64url secret.
Redis stores SHA-256 digests only at `loft:auth:v1:family:<uuid>`. A single bounded JSON record holds
current generation/digest, previous digest, last rotation time, user/version and absolute expiry.
Creation uses SET NX PXAT; rotation checks and replaces the record with one Lua SET XX KEEPTTL.
Redis TIME determines the three-second grace: only the immediately previous matching digest gets
409, without tokens. A matching recorded predecessor outside grace deletes the family. Unverifiable older generations, future
generations and wrong current/previous digests fail without mutation. Logout uses the same proof/grace rules. No successor bearer is cached.
One mutation per successful rotation prevents partial multi-write state; storage failures become 503.
Lost successful responses require login if the browser never received the successor.
The family expires 30 days after initial issuance, never extended. Storage is O(1) per family.
Redis persistence remains none; restart removes refresh state and requires login.

TokenIssuance is a normal application service with registered signing/storage/account adapters and public API callers. There is no temporary service exception. J2 removes per-request account/authority DB calls: demotion/deletion takes effect on HTTP after access expiry, while the existing deletion event closes sockets. LiveKit tokens remain independent. Temporary tokens are an active onboarding token kind, not transitional wiring.

Keep session tables through at least one stable JWT release. J2 clears session rows using a new
migration, expires LOFT_SESSION, and deploys server plus web together. Verify old-image startup
against the additive schema before declaring rollback supported. Roll back both images together;
users log in again. Drop session tables only in a later release after session rollback candidates
are retired; never change historical Flyway migrations or restore the database for auth rollback.

## Session table removal (PR 5)

V45 drops `loft.spring_session_attributes` and `loft.spring_session`, including their indexes, after V44 cleared all session rows. No stabilization period is required. Images older than the JWT cutover `051bce05` can no longer boot against this schema: their `spring_session` access fails. Roll back only to JWT-capable images at `051bce05` or later; the historical pre-cutover rollback drill below applies only through V44 and must not run against V45. DB restoration is not an auth rollback procedure.
