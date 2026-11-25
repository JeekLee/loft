# ADR-0047: support/security: caller and authority annotations

## Status

Accepted — 2026-11-25.

## Decision

Add `:shared:support:security`, package `com.jeeklee.loft.shared.support.security`, following
Connectors' annotation/dto/enums/config/handler roles. It may depend only on kernel and setting
modules; BC API modules and the composition root may consume it. Domain/app may not.

`dto.UserPrincipal` is the authenticated caller contract: String `getUserId()` and Spring authorities.
Identity's `LoftOidcUser` implements it while retaining its original class name, `DefaultOidcUser`
superclass, `serialVersionUID = 1L`, and sole serialized String `userId` field. Adding an interface
and getter changes no serialized state: existing JDBC sessions survive deployment without a forced logout.
The provider subject remains distinct from identity UserId (ADR-0009).

HTTP handlers use `@CurrentUserId String callerId`, including API interfaces. The annotation is
`@AuthenticationPrincipal(expression = "userId")`; springdoc ignores it globally, preserving the
wire contract. Subject ids retain their existing names; `*Ids` helpers still parse Strings into BC ids.

`@RequireAuthority` accepts support `Authority.USER("ROLE_USER")` and `ADMIN("ROLE_ADMIN")`.
Its aspect checks authentication, the session snapshot, and `spi.AuthorityVerifier` current state.
The identity implementation reads `UserRepository` every time, refusing deleted accounts, malformed ids,
and demoted admins immediately (KI-005); a newly promoted user still needs a fresh login.
All-admin controllers carry a class guard. Controllers that also serve ordinary users carry method
guards only on admin methods. The chain retains a pre-MVC `/api/admin/**` authorization rule delegating to support
AuthorityChecks and its identity AuthorityVerifier, alongside the controller aspect. Spring's security
request matcher supplies the same normalized path matching as the original URL rule, including encoded
segments such as `/api/%61dmin/notices`; no raw-URI comparison or custom URL decoding is used.
The existing MVC exception handler turns aspect denial into the same COM-403 JSON body.
The authorization filter runs before onboarding and MVC argument binding, preserving COM-403 for
non-admin, incomplete-member, demoted-session and deleted-account callers even when an encoded admin
request has an invalid body or names an unknown endpoint. Anonymous denial remains COM-401 through
the existing exception translation. OnboardingGuardFilter only handles identity existence/onboarding;
controller guards independently enforce the same support authority policy as defense in depth.
ArchUnit resolves Spring's combined class/method/interface mappings and rejects unguarded admin routes.

## Placement

| Class | Destination / retained location | Reason |
|---|---|---|
| ErrorResponseAuthenticationEntryPoint | support/security/handler (from runnable/api/error) | Generic COM-401 entry point |
| ErrorResponseAccessDeniedHandler | support/security/handler (from runnable/api/error) | Generic COM-403 / caused domain-error handler |
| CSRF cookie bean | support/security/config/SecuritySupportConfig (from identity SecurityConfig) | Generic readable XSRF-TOKEN cookie with SameSite=Lax |
| SecurityConfig | identity-api/security | Chain composes identity repositories, login service, onboarding filter, session timeout and logout; moving it would require support → identity |
| LoftOidcUser | identity-api/security | OIDC account mapping and serialized session type must retain their identity and hierarchy |
| LoftOidcUserService | identity-api/security | Google login maps provider claims to identity accounts |
| IdentityAuthorityVerifier | identity-api/security | Current stored roles belong to identity; implements a support SPI |
| CurrentAdminAuthorizationManager | removed | Aspect plus identity SPI replaces its snapshot/current-role check |
| OnboardingGuardFilter | identity-api/security | Identity account existence and onboarding policy |
| LoginSuccessHandler | identity-api/security | Identity onboarding redirect and authenticated-session lifetime |
| LoginFailureHandler | identity-api/security | Google OAuth login error redirect and sanitized provider logging |
| ShortLivedAuthorizationRequestRepository | identity-api/security | OAuth state session lifecycle |
| DiscardingAuthorizedClientRepository | identity-api/security | Google authorized-client retention policy |
| SessionLogout | identity-api/session | Shared identity logout/account-deletion lifecycle |
| SessionLogoutListener | identity-api/session | Identity session teardown extension point |
| AccountSessionsRevoker | identity-api/session | Identity account deletion revokes sessions |
| DevLoginController / DevLoginRequest | identity-api/dev | Profile-specific identity login adapter |
| ErrorResponse / ErrorResponses / ErrorResponseWriter / GlobalExceptionHandler | runnable/api/error | Application-wide error contract and logging, including non-security errors; writer implements support SecurityErrorWriter SPI |

The support error handlers depend on `spi.SecurityErrorWriter`, so they retain the exact common
serialization/logging implementation without depending on runnable or an identity module.
WebSocket remains plain Spring WebSocket with Protobuf, not STOMP. Handshake identity reads the
UserPrincipal id when present, retaining Authentication-name compatibility; message handlers keep
the established session attributes and never change message principals or payloads.

## Consequences

Google oauth2Login, Spring Session JDBC, CSRF cookie/header, onboarding, logout, and dev/e2e profile
behavior remain in place. No JWT, refresh tokens, PKCE, Redis, or BC dependency cuts are introduced.
The later JWT PR must revisit the UserPrincipal producer and AuthorityVerifier current-state policy;
it must explicitly preserve or replace KI-005 rather than silently trusting token claims.
