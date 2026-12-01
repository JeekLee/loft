# Security support

로그인 방법은 바뀌어도 HTTP·실시간 입력은 같은 검증·오류 규칙을 따라야 합니다. 이 모듈은 JWT cookie 검증, CSRF, 권한 검사와 WebSocket 인증 hook을 제공하며 identity나 다른 BC를 호출하지 않습니다. Google 로그인과 토큰 발급·refresh rotation은 identity가 담당합니다.

## 요청이 통과하는 순서

다음은 요청이 controller에 도달하기 전에 어떤 검사를 거치는지 보여 줍니다. Spring 전체 filter 목록 가운데 이 모듈의 보안 경계를 중심으로 그렸습니다.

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

[SecurityConfig](src/main/java/com/jeeklee/loft/shared/support/security/config/SecurityConfig.java)은 stateless chain과 정확한 public route를 등록합니다. refresh·logout은 ACCESS 없이도 refresh cookie와 CSRF로 호출할 수 있습니다. 잘못된 JWT를 임의로 정상 익명 요청으로 바꾸지 않으며, [SecurityExceptionHandlerFilter](src/main/java/com/jeeklee/loft/shared/support/security/filter/SecurityExceptionHandlerFilter.java)가 예상한 보안 예외를 공통 오류 writer로 변환합니다. 이미 응답이 커밋되었다면 본문을 다시 쓰지 않고 원래 실패를 전파합니다.

## JWT와 TEMP 판단

ACCESS는 일반 사용자, TEMP는 닉네임·아바타를 정하는 동안의 제한된 사용자입니다. 필터는 token kind·서명과 claim을 검증하고 경로별 authority는 다음 단계에서 검사합니다.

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

[JwtResolver](src/main/java/com/jeeklee/loft/shared/support/security/jwt/JwtResolver.java)는 canonical UUID, 역할과 authVersion, issuer `loft`, audience `loft-web`, access/TEMP 종류와 최대 수명을 검사합니다. key·token 문자열 표현은 원문을 숨깁니다. 현재 runnable은 30초 skew를 구성합니다. TEMP는 refresh 경로에서 일반 access로 승격하지 않습니다.

| 오류 | HTTP / 복구 의미 |
|---|---|
| ACCESS 없음·만료 | 401 `SEC-901` / `SEC-903`; 필터가 판별한 경우 `X-Loft-Auth-Failure: pre-controller` |
| ACCESS 형식·서명 등 오류 | 401 `SEC-902`; 자동 refresh 대상으로 분류하지 않음 |
| TEMP 없음·오류·만료 | 401 `SEC-907`–`SEC-909`; 온보딩 인증 문제 |
| CSRF·권한 실패 | 403; refresh로 업무 권한을 우회하지 않음 |
| Redis 등 저장소 실패 | 분류된 ServiceUnavailableException은 503 |

## Context가 연결하는 방법

BC API는 `@RequireAuthority`와 `CurrentUserId`를 사용하고, identity API는 `SecurityChainCustomizer`로 OAuth 흐름을 연결합니다. runnable은 `SecurityErrorWriter`와 JWT 설정을 제공합니다. 아래는 실제 chain에 등록하는 예외 경계 부분입니다([SecurityConfig](src/main/java/com/jeeklee/loft/shared/support/security/config/SecurityConfig.java) 발췌).

```java
.addFilterBefore(
        new SecurityExceptionHandlerFilter(securityErrorWriter, securityExceptionObservers),
        org.springframework.security.web.context.SecurityContextHolderFilter.class);
```

[SecurityRealtimeHandshake](src/main/java/com/jeeklee/loft/shared/support/security/realtime/SecurityRealtimeHandshake.java)는 검증된 ACCESS principal의 user·family·authVersion·만료 시각을 socket attribute로 전달합니다. 이후 타이머·frame guard와 sweep이 만료를 처리하며 로그인 취소·삭제는 해당 연결을 닫습니다. 이는 [realtime 모듈](../realtime/README.md)의 hook을 구현하는 예외적인 support 간 의존입니다.

## 보장과 검증

매 HTTP 요청의 JWT 검증은 DB를 조회하지 않습니다. 따라서 즉시 역할 강등을 모든 기존 access에 반영하는 구조는 아니며 만료·refresh 재검사의 영향을 받습니다. Redis refresh family 상태, OAuth 임시 상태와 그 원자성은 identity infra의 책임입니다.

[JwtResolverTest](src/test/java/com/jeeklee/loft/shared/support/security/jwt/JwtResolverTest.java)는 claim·시간·key 조건을, [JwtAuthenticationFilterTest](src/test/java/com/jeeklee/loft/shared/support/security/filter/JwtAuthenticationFilterTest.java)는 cookie 선택·실패 헤더를, [SecurityExceptionHandlerFilterTest](src/test/java/com/jeeklee/loft/shared/support/security/filter/SecurityExceptionHandlerFilterTest.java)는 오류 매핑·커밋된 응답을 확인합니다. runnable의 [SecurityConfigIT](../../../runnable/server/src/test/java/com/jeeklee/loft/identity/api/auth/SecurityConfigIT.java)가 실제 chain을 조립합니다.

서버 디렉터리에서 `./gradlew :shared:support:security:test`를 실행합니다. 전체 chain 통합 검증에는 Docker가 필요합니다. 설계 근거는 [ADR-0047](../../../../../docs/adr/0047-support-security-caller-and-authority-annotations.md) · [ADR-0053](../../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md), 전체 경계는 [Shared README](../../README.md)에 있습니다.
