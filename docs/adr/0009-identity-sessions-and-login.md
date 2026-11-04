# ADR-0009: 로그인 세션, 쿠키, CSRF, 온보딩 게이트, 개발용 로그인

- Status: Accepted (2026-11-04)
- 근거: 설계 문서 §7, §10.3, M1 계획(`docs/superpowers/plans/2026-11-04-m1-identity.md`) Global Constraints·Review Focus, 오케스트레이터 판단 R1–R8·R16·R19

## Context

M1 에서 Google 로그인으로 누구나 가입하고, 첫 로그인 때 닉네임을 정하고, 로그인한 사람만 앱(`/api/**`)과 실시간(`/ws`)에 들어오게 했다. 정해야 했던 것:

- 로그인 상태를 어디에 두는가. 서버는 하나(ADR-0002)지만 배포(ADR-0008)마다 재시작한다. 재시작마다 모두 로그아웃되면 안 된다.
- SPA 는 같은 출처(`loft.jeeklee.com`)에서 `fetch` 로 API 를 부르고 같은 쿠키로 WebSocket 을 연다. 쿠키 인증이면 CSRF 를 막아야 한다.
- 닉네임이 없는 계정이 앱을 쓰지 못하게 하는 위치(화면, API, 소켓).
- Google 없이 로컬·e2e 에서 로그인하는 방법, 그리고 그것이 운영에 절대 노출되지 않게 하는 방법.
- 서버가 nginx 뒤에서 `X-Forwarded-*` 를 믿으므로(`SERVER_FORWARD_HEADERS_STRATEGY=framework`), 로그인 리다이렉트가 위조된 헤더로 다른 호스트를 가리키지 않게 하는 방법.
- 로그아웃·탈퇴 때 이미 열린 소켓을 어떻게 끊고, 클라이언트가 그것을 어떻게 알아듣는가.

## Decision

**세션과 쿠키**
- 서버 세션 + 쿠키. 토큰(JWT)을 브라우저에 두지 않는다. 세션은 **Spring Session JDBC** 로 PostgreSQL `loft.spring_session`(Flyway `V3`)에 저장해 재배포해도 유지된다.
- 쿠키 `LOFT_SESSION`: `HttpOnly`, `SameSite=Lax`, `Secure`(기본값. `dev`/`e2e` 프로필만 끈다 — 운영에는 프로필이 없으므로 안전한 쪽이 기본). 유효 기간은 **비활동 30일**(`spring.session.timeout`). 로그인 전 OAuth 상태만 담은 익명 세션은 10분(`ShortLivedAuthorizationRequestRepository`).
- 세션 주체 이름 = `UserId` 문자열. 그래서 한 사용자의 모든 세션을 `FindByIndexNameSessionRepository.findByPrincipalName` 으로 찾는다.
- Google 액세스 토큰은 저장하지 않는다(`DiscardingAuthorizedClientRepository`). 필요한 것은 OIDC ID 토큰의 `sub`, `email`, `email_verified` 뿐이다.
- 로그인 성공 시 세션 id 를 바꾼다(세션 고정 방지). 성공 후 이동은 고정 경로 두 개뿐: 닉네임이 없으면 `/onboarding`, 있으면 `/`. 저장된 요청이나 `continue` 매개변수는 쓰지 않는다. 실패는 `/login?error=<코드>`(코드가 `^[a-z_]{1,64}$` 일 때만, 아니면 `/login?error`. 설명 문구는 되돌려 주지 않는다, R16).

**리다이렉트는 상대 경로** (Review Focus 5)
- `server.tomcat.use-relative-redirects: true`: 로그인 후·실패 리다이렉트의 `Location` 은 `/`, `/onboarding`, `/login?error…` 같은 상대 경로다. 그래서 `X-Forwarded-Host` 를 위조해도 다른 호스트로 보낼 수 없다(`ForwardedHeadersIT`). 응답 코드는 302 대신 303 이 될 수 있다(브라우저 동작은 같다).
- Google `redirect_uri` 는 여전히 전달 헤더로 만든다(`{baseUrl}/login/oauth2/code/google`). 방어는 두 겹: nginx 가 전달 헤더를 직접 정하고(loft-infra), Google 은 콘솔에 등록한 URI 만 받는다. 운영 스모크(`infra/scripts/smoke.sh`)가 위조 헤더로 둘 다 확인한다.

**CSRF**
- 쿠키 `XSRF-TOKEN`(HttpOnly 아님, SameSite=Lax) + 헤더 `X-XSRF-TOKEN` 이중 제출. GET/HEAD/OPTIONS 를 뺀 모든 요청에 필요하다(로그아웃·개발용 로그인 포함).
- 토큰은 지연시키지 않고 모든 응답(401 포함)에 심는다(R6). 처음 온 SPA 도 `GET /api/me` 의 401 응답으로 토큰을 받아 바로 POST 할 수 있다. 처리기는 마스킹 없는 기본(`CsrfTokenRequestAttributeHandler`): 같은 출처 SPA 이고 응답에 비밀을 반사하지 않아 BREACH 마스킹이 얻는 것이 없다.

**인증 실패는 JSON**
- 미인증 `/api/**`·`/ws` → 401 `COM-401` JSON(로그인 페이지 리다이렉트 없음, 세션도 만들지 않음). 권한 없음·CSRF 실패 → 403 `COM-403`. 익명 사용자의 메서드 보안 거부도 401.
- 화면은 서버가 지키지 않는다(R8). SPA 정적 파일은 nginx 가 주고 데이터가 없다. 클라이언트 가드(`features/auth-guard`)가 `/api/me` 로 `/login`·`/onboarding`·`/` 를 고른다.

**온보딩 게이트**
- 온보딩 = 닉네임 **그리고** 아바타(M2 W4, `User.onboarded()`). 온보딩이 끝나지 않은 로그인 사용자는 `GET /api/me`, `PUT /api/me/nickname`, `PUT /api/me/avatar`, `DELETE /api/me`, `POST /api/logout` 만 쓸 수 있다. 나머지 `/api/**` 와 `/ws` 는 403 `IDN-004`(`OnboardingGuardFilter`, WebSocket 핸드셰이크에서 한 번 더). `Viewer.onboarding`(`NICKNAME`·`AVATAR`·`COMPLETE`)이 다음 단계를 알려 준다. M1 에서 닉네임만 정한 사용자는 아바타 단계를 거친다(M2 계획 P10).
- 게이트는 세션의 스냅샷이 아니라 **요청마다 `UserRepository` 를 읽는다**(R5, PK 조회 하나). 닉네임·아바타를 정한 그 세션에서 바로 풀리고, 탈퇴한 계정의 남은 세션은 무효화하고 401 이다. 역할(`ADMIN`)은 로그인 시점 스냅샷이므로 관리자 검사도 DB 를 읽는다(KI-005).
- 첫 관리자: `LOFT_ADMIN_BOOTSTRAP_EMAIL` 과 Google 이메일이 대소문자 무시로 같고 `email_verified=true` 일 때 `ADMIN`(R1). 비우면 아무도 아니다.

**로그아웃과 탈퇴**
- 세션 끝내기는 `SessionLogout` 하나가 정의하고 `POST /api/logout` 과 `DELETE /api/me` 가 함께 쓴다. 순서: CSRF 토큰 제거 → 다른 `LogoutHandler` 빈(세션과 인증을 아직 본다) → 세션 무효화·컨텍스트 비우기·쿠키 삭제 → **`SessionLogoutListener` 빈**(identity 의 인터페이스, 무효화된 세션 id 를 받는다. 멱등). 세션에 기대는 정리는 `LogoutHandler`, 세션이 사라진 뒤 해야 하는 정리(소켓 닫기)는 `SessionLogoutListener` 로 끼운다. 체인에 직접 넣지 않는다.
- `POST /api/logout` → 204: 세션 무효화, 쿠키 삭제, 그다음 그 세션으로 연 소켓을 닫는다(`RealtimeLoginRevocation`, 리스너). 무효화 **뒤에** 닫아야 같은 쿠키로 들어오던 핸드셰이크가 재확인을 통과해 살아남지 못한다.
- `DELETE /api/me` → 204: 계정 삭제, 이 세션 로그아웃(같은 `SessionLogout`, 리스너가 이 세션의 소켓을 닫는다), 커밋 뒤(`UserDeletedEvent`, AFTER_COMMIT) 그 사용자의 **다른 모든 세션 행 삭제**와 **모든 소켓 닫기**(R4, Review Focus 2). 같은 Google 계정으로 다시 로그인하면 새 계정이다.

**WebSocket 인증과 종료 코드 4401**
- 인증은 핸드셰이크에서, 업그레이드 **전에** HTTP 401/403 으로 거절한다(`onopen` 뒤에 끊으면 클라이언트가 재연결을 반복한다). 보안 필터 체인이 먼저 막고 `RealtimeHandshakeInterceptor` 가 같은 규칙을 다시 본다. 소켓 세션에 `UserId` 와 HTTP 세션 id 를 묶는다.
- 열린 소켓은 `RealtimeConnections` 에 **먼저 등록한 뒤** 계정과 HTTP 세션을 다시 확인한다(`RealtimeLoginCheck`, 아니면 4401). 핸드셰이크 검사와 등록 사이에 끝난 로그아웃·탈퇴도 놓치지 않는다.
- 서버가 인증 때문에 끊을 때(로그아웃, 탈퇴)는 종료 코드 **4401 `unauthenticated`**(애플리케이션 범위 4000–4999, HTTP 401 에 대응). 클라이언트는 4401 이면 바로 재연결하지 않고 viewer 를 다시 확인한다: 401 이면 `/login`, 아직 유효하면 보통 재연결 백오프를 거쳐 다시 연결한다. 프로토콜 세부는 ADR-0004 와 loft-realtime.

**개발용 로그인 격리** (Review Focus 1)
- `POST /api/dev/login {email, name?}` 는 Google 대신 그 이메일로 로그인한다(가짜 subject `dev:<email>`, 이후 경로는 운영과 같은 `GoogleLoginService` 와 주체 타입). 로컬 개발과 Playwright 라이브 e2e(`corepack pnpm e2e:live`)가 쓴다.
- 세 겹으로 운영에서 막는다: 컨트롤러 빈은 `@Profile({"dev","e2e"})` 에만 생긴다. `permitAll` 규칙도 그 프로필에서만 붙는다. 운영에는 프로필이 없다(`compose.prod.yml` 이 `SPRING_PROFILES_ACTIVE` 를 두지 않는다). 그래서 운영에서 익명 호출은 다른 `/api/**` 처럼 401, 로그인한 호출은 404 다(R19, `DevLoginProfileIT`, 운영 스모크).
- Google 클라이언트 값(`LOFT_GOOGLE_CLIENT_ID`/`SECRET`)은 운영에 기본값이 없다. 빠지면 compose 가 메시지와 함께 멈추고, 서버도 시작하지 않는다. `dev`/`e2e` 프로필만 자리표시자를 쓴다.

## Consequences

- 재배포해도 로그인이 유지된다. 대가로 세션에 JDK 직렬화한 Spring Security 객체가 들어가므로, Spring Security/Session 을 올릴 때 `loft.spring_session` 을 비운다(KI-004).
- 요청마다 사용자 PK 조회가 하나 늘어난다. 동시 접속 50명 규모(ADR-0002)에서는 문제가 없다. 커지면 짧은 캐시를 검토한다.
- 같은 출처 + SameSite=Lax + CSRF 토큰이라 다른 사이트에서 상태를 바꾸는 요청은 통하지 않는다. 다른 출처에서 API 를 열 계획이 생기면 이 ADR 을 다시 본다.
- 세션 만료는 열린 소켓을 닫지 않는다(KI-006). 다음 재연결에서 401 로 정리된다. M2 액터의 주기 점검에서 다룬다.
- 화면 보호가 클라이언트에만 있으므로, 화면에 서버 데이터를 직접 심지 않는다(모든 데이터는 `/api/**` 를 거친다).
- Google 동의 화면이 Testing 인 동안은 테스트 사용자만 들어온다(KI-002).
