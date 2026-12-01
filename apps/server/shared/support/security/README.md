# Security support

HTTP와 WebSocket 요청의 인증·인가를 처리합니다. identity나 다른 BC는 호출하지 않습니다.

- JWT cookie 검증
- CSRF
- authority 검사
- WebSocket 인증 hook

Google 로그인, token 발급, refresh rotation은 identity에 있습니다.

## Filter chain

요청이 controller에 도달하기 전에 거치는 filter입니다. Spring Security filter 중 이 module과 관련된 것만 그렸습니다.

```mermaid
flowchart TD
    Request[HTTP request] --> Error[SecurityExceptionHandlerFilter]
    Error --> Context[SecurityContextHolderFilter]
    Context --> JWT[JwtAuthenticationFilter]
    JWT --> Public{"명시적 public route?"}
    Public -->|yes| CSRF[CsrfFilter]
    Public -->|no| Verify["ACCESS 우선, 없으면 TEMP 검증"]
    Verify --> CSRF
    CSRF --> Authority["경로 authority 검사"]
    Authority --> Controller["Controller / RequireAuthority"]
    Verify -. AbstractException .-> Writer["SecurityErrorWriter → HTTP status / error code"]
    Error -. catches .-> Writer
```

[SecurityConfig](src/main/java/com/jeeklee/loft/shared/support/security/config/SecurityConfig.java)은 stateless chain과 public route 목록을 등록합니다. refresh·logout은 ACCESS 없이 refresh cookie와 CSRF만으로 호출할 수 있습니다. 잘못된 JWT를 익명 요청으로 처리하지 않고, [SecurityExceptionHandlerFilter](src/main/java/com/jeeklee/loft/shared/support/security/filter/SecurityExceptionHandlerFilter.java)가 보안 예외를 공통 오류 응답으로 바꿉니다. 응답이 이미 커밋된 경우에는 body를 다시 쓰지 않고 원래 예외를 그대로 던집니다.

## ACCESS와 TEMP token

ACCESS는 일반 사용자, TEMP는 닉네임·아바타를 설정 중인 사용자의 token입니다. filter는 token kind, 서명, claim을 검증하고, 경로별 authority는 그다음 단계에서 검사합니다.

```mermaid
flowchart LR
    Cookie[Cookie] --> Choice{ACCESS 존재?}
    Choice -->|yes| Access["TokenKind.ACCESS"]
    Choice -->|no| Temp["TEMP 있으면 TokenKind.TEMP"]
    Access --> Resolve["kid / HS256 / issuer / audience / time / claims"]
    Temp --> Resolve
    Resolve --> Principal[JwtPrincipal]
    Principal --> Gate{TEMP 경로인가?}
    Gate -->|"GET me / PUT nickname, avatar"| Allow["TEMP 또는 USER"]
    Gate -->|그 외| User[ROLE_USER 필요]
    Resolve -->|invalid / expired| Failure["SEC 오류 → 401"]
```

[JwtResolver](src/main/java/com/jeeklee/loft/shared/support/security/jwt/JwtResolver.java)는 canonical UUID, role과 authVersion, issuer `loft`, audience `loft-web`, ACCESS/TEMP 종류, 최대 수명을 검사합니다. key와 token의 `toString`은 원문을 노출하지 않습니다. runnable의 clock skew 설정은 30초입니다. TEMP는 refresh로 ACCESS가 되지 않습니다.

| 오류 | HTTP status / 처리 |
|---|---|
| ACCESS 없음·만료 | 401 `SEC-901` / `SEC-903`; 필터가 판별한 경우 `X-Loft-Auth-Failure: pre-controller` |
| ACCESS 형식·서명 등 오류 | 401 `SEC-902`; 자동 refresh 대상 아님 |
| TEMP 없음·오류·만료 | 401 `SEC-907`–`SEC-909`; 온보딩 인증 문제 |
| CSRF·권한 실패 | 403; refresh로 권한을 우회하지 않음 |
| Redis 등 저장소 실패 | ServiceUnavailableException으로 분류되면 503 |

## 사용 방법

BC api는 `@RequireAuthority`와 `CurrentUserId`를 쓰고, identity api는 `SecurityChainCustomizer`로 OAuth 흐름을 추가합니다. runnable은 `SecurityErrorWriter`와 JWT 설정을 제공합니다. 아래는 chain에 예외 처리 filter를 등록하는 코드입니다([SecurityConfig](src/main/java/com/jeeklee/loft/shared/support/security/config/SecurityConfig.java) 일부).

```java
.addFilterBefore(
        new SecurityExceptionHandlerFilter(securityErrorWriter, securityExceptionObservers),
        org.springframework.security.web.context.SecurityContextHolderFilter.class);
```

[SecurityRealtimeHandshake](src/main/java/com/jeeklee/loft/shared/support/security/realtime/SecurityRealtimeHandshake.java)는 검증된 ACCESS principal의 user, family, authVersion, 만료 시각을 socket attribute에 넣습니다. 이후 만료는 timer, frame guard, sweep이 처리하고, logout이나 계정 삭제 시에는 해당 연결을 닫습니다. [realtime module](../realtime/README.md)의 hook을 구현하는 것으로, support module 간 의존의 예외입니다.

## 한계와 테스트

HTTP 요청마다 하는 JWT 검증은 DB를 조회하지 않습니다. 그래서 role을 강등해도 이미 발급된 access token에는 바로 반영되지 않고, 만료 후 refresh에서 다시 검사할 때 반영됩니다. Redis의 refresh family, OAuth 임시 상태와 그 원자성은 identity infra가 책임집니다.

[JwtResolverTest](src/test/java/com/jeeklee/loft/shared/support/security/jwt/JwtResolverTest.java)는 claim·시간·key 검사를, [JwtAuthenticationFilterTest](src/test/java/com/jeeklee/loft/shared/support/security/filter/JwtAuthenticationFilterTest.java)는 cookie 선택과 실패 header를, [SecurityExceptionHandlerFilterTest](src/test/java/com/jeeklee/loft/shared/support/security/filter/SecurityExceptionHandlerFilterTest.java)는 오류 매핑과 커밋된 응답 처리를 테스트합니다. runnable의 [SecurityConfigIT](../../../runnable/server/src/test/java/com/jeeklee/loft/identity/api/auth/SecurityConfigIT.java)는 실제 chain 전체를 검증합니다.

`apps/server`에서 `./gradlew :shared:support:security:test`로 실행합니다. chain 전체 integration test에는 Docker가 필요합니다. 관련 ADR은 [ADR-0047](../../../../../docs/adr/0047-support-security-caller-and-authority-annotations.md) · [ADR-0053](../../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md), module 경계는 [Shared README](../../README.md)에 있습니다.
