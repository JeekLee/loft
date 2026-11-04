# Known Issues

코드만 봐서는 안 보이는 함정과 그 근거 파일을 적는다. 고쳐야 할 빚은 `docs/TECH_DEBT.md` 에 적는다.

## 형식

항목마다 ID 를 붙이고, 해결돼도 지우지 않고 상태만 바꾼다(ID 재사용 금지).

```markdown
### KI-NNN: <한 줄 제목>

- 상태: Open | Resolved (YYYY-MM-DD, PR #N)
- 영역: backend | realtime | frontend | infra | art
- 근거 파일: `path/to/File.java:줄`, …
- 증상: 무엇이 어떻게 잘못 보이거나 동작하는가
- 원인: 왜 그런가
- 피하는 법: 이 코드를 만질 때 지켜야 할 것
```

## 항목

### KI-001: 대문자 이름 변수에 담은 JSX 문자열은 i18n 린트를 통과한다

- 상태: Open
- 영역: frontend
- 근거 파일: `apps/web/eslint.config.js` (`i18next/no-literal-string`), `apps/web/test/lint-boundaries.test.ts`
- 증상: `const BANNER = <p>안녕</p>` 이나 `const H = () => <p>안녕</p>` 는 오류가 나지 않는다. `const Hello = …` 는 오류가 난다.
- 원인: `eslint-plugin-i18next` 는 이름이 전부 대문자(`/^[A-Z_-]+$/`)인 변수 선언 안의 문자열을 상수로 보고 건너뛴다.
- 피하는 법: 컴포넌트는 PascalCase 로 짓고, 화면 문자열을 대문자 상수에 담지 않는다. 린트 테스트에서 컴포넌트 이름을 한 글자 대문자로 쓰지 않는다.

### KI-002: Google OAuth 앱이 Testing 상태라 테스트 사용자만 로그인한다

- 상태: Open
- 영역: infra
- 근거 파일: Google Cloud 콘솔(OAuth 동의 화면), `apps/web/src/pages/login/`(`?error=access_denied` 문구), `apps/server/identity/identity-api/src/main/java/com/jeeklee/loft/identity/api/security/LoginFailureHandler.java`
- 증상: 콘솔의 "테스트 사용자" 목록에 없는 Google 계정은 동의 화면에서 막히고 `/login?error=access_denied` 로 돌아온다. 사용자가 취소해도 같은 코드다.
- 원인: 동의 화면의 게시 상태가 Testing(사용자 결정, 2026-11-04). 설계상 가입 제한은 없지만(§7) Google 이 먼저 막는다.
- 피하는 법: 가입을 열려면 콘솔에서 동의 화면을 **게시(In production)** 한다(`openid email profile` 만 쓰므로 민감 범위 심사 없음). 그 전에는 새 사용자를 테스트 사용자로 추가한다. 로그인 화면은 이 경우를 "초대받은 Google 계정만" 문구로 설명한다.

### KI-003: 동의 화면의 앱 이름은 콘솔에서 사람이 바꾼다

- 상태: Open
- 영역: infra
- 근거 파일: Google Cloud 콘솔(OAuth 동의 화면 → 앱 이름), `apps/web/src/shared/lib/i18n/ko.json`(`app.name`)
- 증상: Google 동의 화면에 제품 이름이 아닌 다른 이름(프로젝트 기본값)이 보일 수 있다.
- 원인: 앱 이름은 레포가 아니라 콘솔 설정이다. 제품 이름은 "JeekLee's Loft"(사용자 결정, 설계 §8.1).
- 피하는 법: 콘솔에서 앱 이름을 **"JeekLee's Loft"** 로 둔다(사용자 작업). 제품 이름을 바꾸면 `ko.json` 의 `app.name`, `index.html` `<title>`, 콘솔 셋을 같이 바꾼다.

### KI-004: 세션에 JDK 직렬화한 보안 주체가 들어 있다 (Spring Security 업그레이드 때 세션 비우기)

- 상태: Open
- 영역: backend
- 근거 파일: `apps/server/identity/identity-api/src/main/java/com/jeeklee/loft/identity/api/security/LoftOidcUser.java:27`, `apps/server/runnable/server/src/main/resources/application.yml:43`(`loft.spring_session`), ADR-0009
- 증상: Spring Security(또는 Spring Session)를 올려 배포한 뒤, 기존 세션을 가진 사용자가 요청할 때 역직렬화 오류(500)나 이유 없는 로그아웃이 생길 수 있다.
- 원인: Spring Session JDBC 는 `SecurityContext`(`LoftOidcUser` 와 그 안의 Spring 클래스)를 JDK 직렬화로 `loft.spring_session_attributes` 에 저장한다. Spring Security 클래스의 `serialVersionUID` 는 마이너 버전마다 바뀐다.
- 피하는 법: 세션을 깨는 변경(Spring Security/Spring Session 버전 올림, `LoftOidcUser` 필드나 **패키지·클래스 이름** 변경)은 같은 PR 에 `DELETE FROM spring_session;`(속성 행은 `ON DELETE CASCADE` 로 함께 지워짐) 한 줄짜리 Flyway 마이그레이션을 넣는다. Flyway 가 서버가 요청을 받기 전에 돌므로 손으로 할 일이 없고 빈 틈도 없다. 사용자는 한 번 다시 로그인한다. 예: ADR-0011 의 패키지 루트 변경 → `apps/server/setting/database/src/main/resources/db/migration/V4__clear_sessions_after_package_rename.sql`, 검증 `SessionWipeMigrationIT`.

### KI-005: 역할(ADMIN)은 로그인 시점의 스냅샷이다

- 상태: Open
- 영역: backend
- 근거 파일: `apps/server/identity/identity-api/src/main/java/com/jeeklee/loft/identity/api/security/LoftOidcUser.java:49`, `apps/server/identity/identity-api/src/main/java/com/jeeklee/loft/identity/api/security/OnboardingGuardFilter.java`
- 증상: 관리자 권한을 주거나 뺏어도 그 사용자의 세션 권한(`ROLE_ADMIN`)은 다음 로그인 때까지 그대로다.
- 원인: 권한은 로그인할 때 `LoftOidcUser` 에 담겨 세션에 저장된다. 온보딩 가드는 매 요청 사용자 존재와 온보딩만 DB 에서 다시 읽는다(R5).
- 피하는 법: 관리자 기능(M5 `admin`)의 권한 검사는 `@PreAuthorize("hasRole('ADMIN')")` 만 믿지 말고 유스케이스에서 `UserRepository` 로 현재 역할을 읽는다. 강등을 즉시 반영하려면 그 사용자의 세션을 지운다(`FindByIndexNameSessionRepository.findByPrincipalName`, `AccountSessionsRevoker` 참고).

### KI-006: 세션이 만료돼도 열린 소켓은 닫히지 않는다 (M1)

- 상태: Resolved (M2 W3)
- 영역: realtime
- 근거 파일: `apps/server/runnable/server/src/main/java/com/jeeklee/loft/api/realtime/`(`RealtimeSessionSweep`, `RealtimeLoginCheck`, `RealtimeConnections`), `apps/web/src/app/realtime-connection.ts`
- 증상: HTTP 세션이 비활동 30일로 만료돼도, 그때 열려 있던 WebSocket 은 끊길 때까지 계속 메시지를 주고받았다.
- 원인: 소켓은 핸드셰이크 때만 인증한다. 로그아웃(그 세션의 소켓)과 탈퇴(그 사용자의 모든 소켓)는 4401 로 닫지만, Spring Session JDBC 는 만료 이벤트를 내지 않는다.
- 해결: `RealtimeSessionSweep` 이 `loft.realtime.session-check-interval`(기본 60초)마다 열린 소켓 전부를 `RealtimeLoginCheck` 로 다시 확인한다. HTTP 세션 행이 없거나 주입한 `Clock` 기준으로 비활동 시간이 지났거나, 계정이 없으면 4401 로 닫는다. 조회가 실패하면(DB 장애) 닫지 않는다. 그러므로 만료 뒤 소켓이 닫히기까지 최대 한 주기(60초)가 걸린다. 소켓 활동은 HTTP 세션의 마지막 접근 시각을 갱신하지 않는다: 30일 동안 HTTP 요청 없이 소켓만 열려 있으면 그 세션도 만료된다.

### KI-007: 같은 계정의 동시 로그인·동시 저장은 드물게 로그인을 실패시킨다

- 상태: Open
- 영역: backend
- 근거 파일: `apps/server/identity/identity-api/src/main/java/com/jeeklee/loft/identity/api/security/LoftOidcUserService.java:49`, `apps/server/identity/identity-infra/src/main/java/com/jeeklee/loft/identity/infrastructure/persistence/UserRepositoryImpl.java:62`, `apps/server/setting/database/src/main/resources/db/migration/V2__identity_users.sql:16`
- 증상: (1) 같은 사용자가 로그인하는 동안 다른 요청이 같은 `User` 를 저장하면(낙관적 잠금 `@Version` 충돌, `COM-409`) 로그인이 `/login?error=server_error` 로 끝난다. (2) **처음** 로그인하는 같은 Google 계정의 콜백이 거의 동시에 두 번 오면(두 탭, 더블 클릭) 늦은 쪽이 `users_google_subject_uk` 위반으로 실패하고, 역시 `/login?error=server_error` 로 끝난다.
- 원인: (1) 로그인은 `GoogleLoginService.login` 이 사용자 전체를 저장한다. (2) 가입은 "없으면 만든다"라서 동시에 둘 다 "없음"을 본다. 유니크 제약이 최종 방어다. `UserRepositoryImpl.save` 가 이 위반을 `COM-409` 로 바꾸고(`UserRepositoryIT.sameGoogleSubjectTwiceIsConflict`), `LoftOidcUserService` 가 그것을 OAuth2 실패로 감싼다(M1 final fix m1, 이전에는 콜백이 500 이었다).
- 피하는 법: 다시 로그인하면 된다(먼저 가입한 계정이 남는다). 드물고 보안 영향이 없어 재시도 대신 실패 화면으로 둔다.

### KI-008: 통합 테스트 컨텍스트가 많아지면 PostgreSQL 연결이 바닥난다

- 상태: Open
- 영역: backend
- 근거 파일: `apps/server/runnable/server/src/test/java/com/jeeklee/loft/support/TestContainersConfig.java`(`max_connections=300`)
- 증상: 새 IT 를 추가했더니 상관없는 IT 들이 컨텍스트 시작 단계에서 `FATAL: sorry, too many clients already` 로 실패한다.
- 원인: Spring 은 구성이 다른 테스트 컨텍스트를 캐시해 둔 채 유지하고, 컨텍스트마다 Hikari 풀(기본 10개 연결)을 잡는다. 모든 IT 는 싱글턴 Testcontainers PostgreSQL 하나를 같이 쓴다. 기본 `max_connections=100` 이면 컨텍스트 약 9개에서 막혀서 300 으로 올렸다(약 29개).
- 피하는 법: IT 마다 `@MockitoBean`·프로필·`properties` 를 새로 조합하지 말고 기존 구성을 재사용한다(컨텍스트 수 = 서로 다른 구성 수). 그래도 모자라면 `max_connections` 를 올리거나 테스트 프로필에서 `spring.datasource.hikari.maximum-pool-size` 를 줄인다.
