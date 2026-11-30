# ADR-0053: JWT verification and identity issuance

Status: accepted, 2026-11-30. J1 supplies dormant primitives; J2 owns the atomic server/web cutover.

Identity authenticates and signs; support/security verifies claims without calling a bounded context.
Identity's `api.auth.JwtProvider` implements the app-owned `AccessTokens` port. Its placement is an
explicit addition to ADR-0045's identity feature packages. Existing `api.security` session classes
stay in J1 to preserve serialized-principal compatibility and move to `api.auth` during J2.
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
It does not turn TEMP into access; onboarding completion must call regular issuance in J2.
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

The app issuance service has no public caller and is not a bean; signing and storage adapters are not beans
until J2 composition wiring. The exact TokenIssuance class is a temporary public-service exception:
EventRegistry eagerly resolves even lazy beans, so J1 cannot register this service with missing adapters.
Remove that exact exception when J2 supplies its dependencies. No endpoint, filter registration, required property, session removal or
wire contract is introduced in J1. Existing AccountStateFilter and authority/account SPIs remain until J2. J2 removes
their per-request DB calls: demotion/deletion take effect on HTTP after access expiry, while the
existing deletion event continues to close sockets. LiveKit tokens remain independent.

Keep session tables through at least one stable JWT release. J2 clears session rows using a new
migration, expires LOFT_SESSION, and deploys server plus web together. Verify old-image startup
against the additive schema before declaring rollback supported. Roll back both images together;
users log in again. Drop session tables only in a later release after session rollback candidates
are retired; never change historical Flyway migrations or restore the database for auth rollback.
