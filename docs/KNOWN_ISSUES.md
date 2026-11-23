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
- 근거 파일: Google Cloud 콘솔(OAuth 동의 화면), `apps/web/src/pages/login/`(`?error=access_denied` 문구), `apps/server/contexts/identity/identity-api/src/main/java/com/jeeklee/loft/identity/api/security/LoginFailureHandler.java`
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
- 근거 파일: `apps/server/contexts/identity/identity-api/src/main/java/com/jeeklee/loft/identity/api/security/LoftOidcUser.java:27`, `apps/server/runnable/server/src/main/resources/application.yml:43`(`loft.spring_session`), ADR-0009
- 증상: Spring Security(또는 Spring Session)를 올려 배포한 뒤, 기존 세션을 가진 사용자가 요청할 때 역직렬화 오류(500)나 이유 없는 로그아웃이 생길 수 있다.
- 원인: Spring Session JDBC 는 `SecurityContext`(`LoftOidcUser` 와 그 안의 Spring 클래스)를 JDK 직렬화로 `loft.spring_session_attributes` 에 저장한다. Spring Security 클래스의 `serialVersionUID` 는 마이너 버전마다 바뀐다.
- 피하는 법: 세션을 깨는 변경(Spring Security/Spring Session 버전 올림, `LoftOidcUser` 필드나 **패키지·클래스 이름** 변경)은 같은 PR 에 `DELETE FROM spring_session;`(속성 행은 `ON DELETE CASCADE` 로 함께 지워짐) 한 줄짜리 Flyway 마이그레이션을 넣는다. Flyway 가 서버가 요청을 받기 전에 돌므로 손으로 할 일이 없고 빈 틈도 없다. 사용자는 한 번 다시 로그인한다. 예: ADR-0011 의 패키지 루트 변경 → `apps/server/shared/setting/database/src/main/resources/db/migration/V4__clear_sessions_after_package_rename.sql`, 검증 `SessionWipeMigrationIT`.

### KI-005: 역할(ADMIN)은 로그인 시점의 스냅샷이다

- 상태: Open
- 영역: backend
- 근거 파일: `apps/server/contexts/identity/identity-api/src/main/java/com/jeeklee/loft/identity/api/security/LoftOidcUser.java:49`, `apps/server/contexts/identity/identity-api/src/main/java/com/jeeklee/loft/identity/api/security/OnboardingGuardFilter.java`
- 증상: 관리자 권한을 주거나 뺏어도 그 사용자의 세션 권한(`ROLE_ADMIN`)은 다음 로그인 때까지 그대로다.
- 원인: 권한은 로그인할 때 `LoftOidcUser` 에 담겨 세션에 저장된다. 온보딩 가드는 매 요청 사용자 존재와 온보딩만 DB 에서 다시 읽는다(R5).
- 피하는 법: 관리자 기능(M5 `admin`)의 권한 검사는 `@PreAuthorize("hasRole('ADMIN')")` 만 믿지 말고 유스케이스에서 `UserRepository` 로 현재 역할을 읽는다. 강등을 즉시 반영하려면 그 사용자의 세션을 지운다(`FindByIndexNameSessionRepository.findByPrincipalName`, `AccountSessionsRevoker` 참고).
- M4 S3: `/api/admin/**` 는 필터 체인(`identity.api.security.CurrentAdminAuthorizationManager`)이 매 요청 저장된 역할도 읽는다. 강등은 그 경로에서 바로 403 이고, 새로 승격된 사용자는 다시 로그인해야 한다(세션에 `ROLE_ADMIN` 이 없으므로).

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
- 근거 파일: `apps/server/contexts/identity/identity-api/src/main/java/com/jeeklee/loft/identity/api/security/LoftOidcUserService.java:49`, `apps/server/contexts/identity/identity-infra/src/main/java/com/jeeklee/loft/identity/infrastructure/persistence/UserRepositoryImpl.java:62`, `apps/server/shared/setting/database/src/main/resources/db/migration/V2__identity_users.sql:16`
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

### KI-009: 멈춘 클라이언트 격리는 단위 수준에서만 증명했다 (M2)

- 상태: Resolved (M3 V8, `StalledSocketIT.aStalledTcpClientDoesNotDelayOthersAndIsClosedWith4500`)
- 영역: realtime
- 근거 파일: `apps/server/runnable/server/src/test/java/com/jeeklee/loft/api/realtime/StalledSocketIT.java`, `WorldResyncWiringTest.java`, `WorldOutboundTest.java`, `apps/server/runnable/server/src/main/java/com/jeeklee/loft/api/realtime/WorldOutbound.java`
- 증상: "느린 클라이언트 하나가 액터나 다른 사람의 전송을 막지 않는다"(M2 Review Focus 4)를 진짜 TCP 소켓으로 보여 주는 IT 가 없었다.
- 원인: 읽지 않는 클라이언트는 OS 소켓 버퍼에 가려 IT 시간 안에 쓰기가 막히지 않는다(W3·W5). 루프백에서 Linux 는 서버 송신 버퍼를 4MB 까지 자동으로 키운다(받는 쪽 버퍼만 줄여서는 60초 동안 막히지 않았다).
- 해결: `StalledSocketIT` 가 raw `java.net.Socket`(수신 버퍼 1KB, 핸드셰이크를 직접 함)으로 입장한 뒤 읽기를 멈추고, 자기 IT 컨텍스트에서만 Tomcat `socket.txBufSize=4096`(SO_SNDBUF 고정 → 자동 조정 꺼짐)으로 서버 송신 버퍼를 묶는다. 멈춘 소켓이 `ListFloors` 를 40/s 보내 직접 응답(`WLD-004`, 버리지 않음)을 쌓으면 몇 초 안에 `world-out` 쓰기가 컨테이너 안에서 막히고 큐 깊이가 `resync-depth` 를 넘는다(멈춤의 증거). 그동안 같은 층의 건강한 두 클라이언트는 걸음마다 PositionsBatch 를 1초 안에(실측 최악 50ms) 받고, 큐가 `close-depth` 를 넘으면 `RealtimeConnections.close(…, 4500)` 로 닫히고 유예 뒤 `PresenceLeft(DISCONNECTED)`. 남은 차이: 읽지 않는 클라이언트에게는 4500 **닫기 프레임이 닿을 수 없다**(창이 가득 참). Tomcat 은 닫기 프레임 쓰기에 실패하면 연결을 끊고(클라이언트는 reset/EOF 를 본다), 서버 쪽 상태는 4500 이다. 브라우저는 이를 1006 으로 보고 보통 백오프로 재연결한다.
- 피하는 법: 송신 경로(`WorldOutbound`, `RealtimeConnections.send`, 데코레이터 한도, Tomcat 송신 시간 제한)를 바꾸면 `StalledSocketIT` 와 `WorldResyncWiringTest` 의 세 검사(빠른 소켓 연속 수신, 멈춘 소켓의 큐 ≤ resync-depth 후 스냅샷 재수화, 쓰기 스레드 이름 `world-out-*`)를 함께 돌린다. 액터나 틱 스레드에서 `send` 를 부르지 않는다(R19). "멈춘 클라이언트가 4500 프레임을 받는다"를 기대하는 테스트를 쓰지 않는다.

### KI-010: 타일 텍스처 404 는 맵 오류 화면으로 가지 않는다 (M2)

- 상태: Resolved (M3 V8)
- 영역: frontend
- 근거 파일: `apps/web/src/widgets/world-map/ui/engine.ts`(`loadTileTextures`), `apps/web/src/widgets/world-map/model/texture-load.ts`, `apps/web/src/widgets/world-map/model/map-session.ts`
- 증상: 타일셋·소품 PNG 하나가 404 면 맵이 빈 텍스처(Phaser 의 missing)로 그려지고, "맵을 불러오지 못했어요" 알림도 `world_map_load_failed` 기록도 없었다.
- 원인: Phaser 로더의 `COMPLETE` 는 `FILE_LOAD_ERROR` 뒤에도 온다. `loadTileTextures` 는 `COMPLETE` 만 기다렸다(W7 재리뷰 N1).
- 해결: `loadTileTextures` 는 `startLoading`(`model/texture-load.ts`)으로 `FILE_LOAD_ERROR` 를 함께 듣고, 실패한 파일이 있으면 `COMPLETE` 에서 reject 한다. 세션이 맵 JSON 실패와 같은 길(오류 상태 + 재시도, `world_map_load_failed`)로 보낸다. 실패한 텍스처는 등록되지 않으므로 재시도가 다시 받는다. `texture-load.test.ts` 가 FILE_LOAD_ERROR → COMPLETE 순서의 가짜 로더로 지킨다.

### KI-011: 키보드로 볼록한 모서리를 돌 때의 선분(chord)은 서버가 교정할 수 있다 (M2)

- 상태: Open (완화됨: R32)
- 영역: realtime, frontend
- 근거 파일: `apps/web/src/widgets/world-map/model/move-sender.ts`, `walk.ts`, `apps/server/contexts/world/world-domain/src/main/java/com/jeeklee/loft/world/domain/service/MovementValidator.java`
- 증상: Move 는 20Hz 로 표본을 보내므로 서버는 클라이언트가 프레임마다 지난 꺾인 선이 아니라 **보낸 두 위치 사이 선분**을 검사한다. 50ms 안에 모서리를 돌면 그 선분이 충돌 사각형 모서리를 스칠 수 있고, 그러면 서버가 몇 px 교정한다(장벽 규칙 덕에 해는 없지만 아바타가 튄다).
- 원인: 서버 검증은 연속 이동의 선분 검사다(R22). 클라이언트 예측은 프레임 단위다.
- 피하는 법: 보내는 쪽은 방향이 바뀌는 점을 바로 보내고, 보낼 선분이 `walk.canMove` 를 통과하지 못하면 통과하는 마지막 점으로 물러난다(R32). `walk.ts` 는 `MovementValidator` 의 정확한 포트이고 Java 벡터를 그대로 TS 테스트로 옮겨 두었다: 둘 중 하나를 바꾸면 다른 쪽과 그 벡터도 함께 바꾼다. 라이브 e2e(`e2e/live/world.spec.ts`)는 키보드·클릭·엘리베이터 걸음에서 진짜 서버의 교정이 0건인지(`world_position_corrected` 없음) 확인한다.

### KI-012: 유예 중인 사람이 다음 테스트의 같은 층에 남아 있다 (M2)

- 상태: Open
- 영역: realtime
- 근거 파일: `apps/web/e2e/live/world.spec.ts`, `apps/server/runnable/server/src/main/resources/application.yml`(`loft.world.grace`)
- 증상: 같은 서버로 라이브 e2e 를 여러 번(`--repeat-each`) 돌리면 앞 실행에서 컨텍스트를 닫은 사람이 10분 동안 층에 남아, "이 층에 정확히 A 와 B" 나 같은 닉네임 검색이 실패한다.
- 원인: 끊김 → 자리 비움·10분 유예 → 퇴장(ADR-0019). 의도한 동작이다.
- 피하는 법: 라이브 월드 시나리오는 실행마다 닉네임을 다르게 하고(실행 접미사), 층의 사람은 "같다"가 아니라 "포함한다"로 확인한다. 유예를 줄이는 설정을 e2e 프로필에 넣지 않는다(운영과 다른 동작을 시험하게 된다).

### KI-013: 맵 엔진이 막 뜨는 중에 페이지를 떠나면 WebGL 프레임버퍼 오류가 한 번 찍힐 수 있다 (M2)

- 상태: Open
- 영역: frontend
- 근거 파일: `apps/web/src/widgets/world-map/ui/engine.ts`(`startMapEngine`, `destroy`), `apps/web/src/widgets/world-map/ui/WorldMap.tsx`
- 증상: 라이브 e2e 로그(Vite)에 `[Unhandled error] Error: Framebuffer status: Incomplete Attachment`(Phaser `WebGLRenderer.boot`)가 한 번 찍혔다. 테스트는 모두 통과했고 화면에 보이는 영향은 없었다. 같은 실행을 다시 돌렸을 때는 나오지 않았다.
- 원인: 확인하지 않았다. 홈에서 맵이 뜨자마자 설정으로 이동하는 시나리오(identity 라이브 e2e)에서 Phaser 가 텍스처 준비 중에 파괴되거나 크기 0 인 캔버스로 부팅하는 경우로 보인다.
- 피하는 법: 재현되면 `startMapEngine` 이 부팅 완료 전 `destroy` 를 받는 경로와 컨테이너 크기 0 을 먼저 본다. 사용자 화면에서 맵이 비면 `world_map_load_failed` 와 콘솔을 확인한다.

### KI-014: prod-app-01 의 호스트 방화벽은 rules.v4 를 손으로 고친다 (`netfilter-persistent save` 금지) (M7)

- 상태: Open
- 영역: infra
- 근거 파일: `infra/oci/host-firewall.sh`, `infra/oci/README.md`
- 증상: NSG 를 열어도 `prod-app-01` 에 닿지 않는다(`No route to host` = `icmp-host-prohibited`). OCI 클라우드 이미지의 `INPUT` 이 마지막에 REJECT 한다.
- 원인: `/etc/iptables/rules.v4`(iptables-persistent)가 22 만 허용한다. `netfilter-persistent save` 로 저장하면 그 순간의 Docker(pfplay 포함) 동적 규칙까지 파일에 얼어붙는다.
- 피하는 법: 포트를 바꿀 때는 `host-firewall.sh` 의 `RULES` 를 고쳐 다시 돌린다(실행 중 `iptables -I` + 파일의 REJECT 앞 줄 삽입, 백업, 일치 확인). LiveKit·Caddy 는 host 네트워크라 `INPUT` 만 본다. Docker 로 포트를 게시하는 컨테이너는 `FORWARD` 를 거치므로 이 규칙과 상관없다.

### KI-015: OCI 권한 거절은 `404 BucketNotFound` 로 보인다 (M7)

- 상태: Open
- 영역: infra
- 근거 파일: `infra/oci/verify-instance-principal.sh`, `infra/oci/identity.sh`
- 증상: VM 의 인스턴스 주체로 `loft-backups-prod` 에 같은 이름을 두 번 put 하거나 delete 하면 `BucketNotFound` 가 난다. OCI CLI 의 multipart 업로드(`--file -` stdin 은 늘 multipart, 큰 파일도 기본은 multipart)도 `create_multipart_upload` 에서 같은 404 로 거절된다(M7 O2 에서 확인). 버킷은 있다.
- 원인: 정책이 `OBJECT_CREATE`·`OBJECT_INSPECT`·`OBJECT_READ` 만 준다(R7). 덮어쓰기(`OBJECT_OVERWRITE`)와 삭제는 없다. OCI 는 권한 없음을 404 로 숨긴다.
- 피하는 법: 백업 객체 이름은 매번 새로(타임스탬프) 짓고, 지우는 것은 14일 수명 주기에 맡긴다. 업로드는 파일 하나를 `--no-multipart` 로 한 번에 PUT 한다(`infra/scripts/backup-db.sh`, 단일 PUT 한도 50 GiB). 진짜로 버킷이 없는지는 사용자 자격 증명(`oci os bucket get`)으로 확인한다.

### KI-016: 무음만 내는 페이지는 AudioContext 시계가 흐른다 (S1)

- 상태: Open
- 영역: realtime
- 근거 파일: `docs/spikes/S1-perform-sync.md` §4.4, 브랜치 `spike/s1-perform-sync` 의 `spikes/s1-perform-sync/results/diagnostics/silent-sink-keepalive.json`, `spikes/s1-perform-sync/README.md`(keep-alive)
- 증상: 출력이 0 뿐인 페이지(반주 전의 공연자, 조용한 청중)에서 `getOutputTimestamp().contextTime` 이 실제 시간보다 약 +253ppm 빠르게 가고(잔차 ±4.7ms), 소리가 다시 나면 튄다. 서버 시각 ↔ 컨텍스트 시각 변환이 어긋난다.
- 원인: Chrome 이 무음 출력을 실제 장치 대신 타이머로 도는 가짜 sink 로 바꾼다.
- 피하는 법: 시계를 쓰는 페이지(perform 공연자·청중, 동기 재생)는 출력을 무음으로 두지 않는다. 시제품은 1e-6 크기 `ConstantSourceNode` 를 `destination` 에 이었다(이 상태에서 ≤ 2.4ppm). 아니면 소리가 다시 날 때 기준점을 다시 잡는다.

### KI-017: lamejs mp3 는 디코드하면 1105 샘플(23ms) 늦게 시작한다 (S1)

- 상태: Open
- 영역: realtime
- 근거 파일: `docs/spikes/S1-perform-sync.md` §3.1, 브랜치 `spike/s1-perform-sync` 의 `spikes/s1-perform-sync/harness/decode-check.mjs`, `results/decode-check.json`
- 증상: Chromium `decodeAudioData`(48kHz)에서 모든 소리가 1105 샘플(23.021ms) 늦다. 다른 엔진이나 gapless 태그가 있는 mp3 는 이 지연을 빼기도 해서 브라우저끼리 곡 위치가 11–50ms 다를 수 있다.
- 원인: LAME 인코더 지연(encoder delay). lamejs 는 gapless 태그(LAME/Xing)를 쓰지 않는다. 디코더마다 앞쪽 지연을 처리하는 방식이 다르다.
- 피하는 법: 곡 위치로 소리를 맞추는 기능(perform 싱크, 동기 재생)은 업로드 mp3 의 시작점을 정규화한다(서버에서 지연을 읽어 두거나 디코드한 PCM 기준으로 맞춤). 브라우저마다 결과를 확인한다.

- M13 WebCodecs 실측: Chromium 156·Firefox 157·WPE WebKit 27.2 모두 raw mp3 지연 1105 = LAME 576 + 디코더 529 샘플(44.1/48kHz). 정밀 플레이어는 작은 자체 펄스를 세션에서 한 번 디코드해 지연을 구하고 뺀다. 일반 `<audio>` 경로에는 적용하지 않는다. `playwright.decoder.config.ts` 참조.

### KI-018: 아무것도 흐르지 않는 MediaStreamDestination 트랙은 RTP 를 보내지 않는다 (S1)

- 상태: Open
- 영역: realtime
- 근거 파일: `docs/spikes/S1-perform-sync.md` §2(M6 선행 과제 5), 브랜치 `spike/s1-perform-sync` 의 `spikes/s1-perform-sync/approaches/_fd-common/common.js`
- 증상: Web Audio 로 만든 송출 트랙(`MediaStreamAudioDestinationNode`)에 아무것도 재생되지 않으면 RTP 프레임이 나가지 않는다(DTX 는 꺼져 있었다). 송신 쪽 보정·위치 표식이 비고, 수신 쪽은 끊김으로 본다.
- 원인: 확인하지 않았다. Chromium 이 입력이 없는 destination 의 트랙에 프레임을 만들지 않는 것으로 보인다.
- 피하는 법: perform 송출 트랙에는 들리지 않을 만큼 작은 소리(시제품은 −120dBFS)를 계속 흘린다.

### KI-019: Chromium 에서 livekit-client 송신기에 RTCRtpScriptTransform 을 걸면 무시되고, encodedInsertableStreams 는 PC 의 모든 트랙을 막는다 (S1)

- 상태: Open
- 영역: realtime
- 근거 파일: `docs/spikes/S1-perform-sync.md` §5.2(브라우저 API), 브랜치 `spike/s1-perform-sync` 의 `spikes/s1-perform-sync/approaches/fd-probe/`, `results/fixed-delay-caps.json`
- 증상: Chromium 156 에서 이미 보내고 있는 송신기에 `RTCRtpScriptTransform` 을 걸면 프레임이 하나도 오지 않는다(`replaceTrack`, `active` 토글도 소용없음). 대신 `rtcConfig.encodedInsertableStreams: true` 를 켜면, 같은 PeerConnection 에서 `createEncodedStreams` 를 부르지 않은 송신기는 패킷을 0개 보낸다.
- 원인: livekit-client 는 발행한 뒤에야 송신기를 내준다. Chromium 은 늦게 건 script transform 을 적용하지 않는다. 플래그는 PC 단위로 모든 송수신기에 변환을 요구한다.
- 피하는 법: perform 위치를 송수신 변환으로 다룰 때, Chromium 에서는 `createEncodedStreams` 를 쓰고 같은 PC 의 다른 트랙(음성 채팅)에도 통과 변환을 건다. Firefox 는 `RTCRtpScriptTransform` 을 늦게 걸어도 된다. LiveKit E2EE 와는 같은 자리를 다투므로 함께 쓰지 않거나 직접 만든 E2EE 워커에서 다룬다.

- M13: Chromium 송수신은 legacy 경로를 유지한다. `createEncodedStreams` 없는 수신기에는 `RTCRtpScriptTransform` 워커를 붙이고 PC 플래그는 생략한다. 워커는 원본을 NetEq 로 그대로 통과시키고 perform 페이로드·RTP 메타데이터의 복사본만 MessagePort 로 보낸다. WPE WebKit 은 변환 API 가 없어 일반 음성으로 대체하며, iOS 실기기 확인은 별도다.

- M13 실험: native `track` 에서 먼저 붙여도 Chromium 156 의 표준 수신 경로(PC 플래그 끔)는 RTP 384개를 받는 동안 복사본 0개였다. TrackSubscribed 에서 늦게 붙인 경우도 같다. 실제 표준 경로 정렬은 Firefox 157 로 증명(p95 ≤0.106ms, 끊김 0%). 표준 경로는 native track 에서 통과 변환을 먼저 준비하고 구독 메타데이터가 오면 perform 복사만 켠다.

### KI-020: 프로필이 꺼진 compose 서비스도 `${…:?}` 보간을 받는다 (M7)

- 상태: Open
- 영역: infra
- 근거 파일: `infra/compose.prod.yml`(`livekit` 서비스의 `environment`·`command`)
- 증상: 프로필 `livekit` 서비스에 `LIVEKIT_API_KEY: ${LIVEKIT_API_KEY:?…}` 를 쓰면, 그 프로필을 켜지 않은 `docker compose … up`(기본 스택, `tunnel`, 머지 전 검증의 임시 env)까지 `required variable … is missing a value` 로 멈춘다.
- 원인: Compose 는 프로필로 서비스를 고르기 전에 파일 전체를 보간한다(Compose v5 에서 확인).
- 피하는 법: 프로필 서비스의 필수 값은 `${VAR:-}` 로 받고 컨테이너 시작 명령에서 비었는지 확인해 메시지와 함께 멈춘다(`livekit` 이 그렇게 한다). 기본 스택 서비스만 `${VAR:?}` 를 쓴다.

### KI-021: LiveKit 은 VM NIC 이름 `enp0s6` 에서만 ICE 후보를 모은다 (M7)

- 상태: Open
- 영역: infra
- 근거 파일: `infra/livekit/livekit.yaml`(`rtc.interfaces.includes`), `infra/livekit/README.md`
- 증상: VM 을 다시 만들거나 shape 를 바꿔 NIC 이름이 달라지면 LiveKit 이 후보를 하나도 못 모아, 시그널링(`https://lk.loft.jeeklee.com/` = `OK`)은 되는데 미디어가 붙지 않는다.
- 원인: `network_mode: host` 라 LiveKit 이 Docker 브리지(pfplay 네트워크 포함)까지 보므로, 후보를 실제 NIC 하나로 좁혔다. TURN 릴레이 포트(기본 30000–40000)도 일부러 열지 않았다: 릴레이 상대가 같은 호스트의 SFU 라서다. LiveKit 을 다른 호스트로 떼어 내면 이 전제가 깨진다.
- 같은 전제: `turn.deny_peer_cidrs` 는 고정 IP `140.245.68.250` 하나만 릴레이 상대로 남긴다. 고정 IP 가 바뀌면 릴레이가 모두 거절된다(UDP 가 막힌 사용자만 음성이 안 된다).
- 피하는 법: 고정 IP 가 바뀌면 `livekit.yaml` 주석의 명령으로 목록을 다시 만든다. VM 이 바뀌면 `ip -br link` 로 NIC 이름을 확인해 `includes` 를 고치고 `bash infra/scripts/livekit-smoke.sh` 로 UDP·TURN 을 다시 확인한다. SFU 와 TURN 을 다른 호스트로 나누면 릴레이 범위를 NSG 에 연다.

### KI-022: 이 호스트에서 `cloudflared tunnel info loft` 는 다른 터널을 보여 준다 (M7)

- 상태: Open
- 영역: infra
- 근거 파일: `~/.cloudflared/config.yml`(`tunnel:` 이 다른 터널 `spark`), `infra/scripts/tunnel-connectors.sh`, `infra/cloudflared/loft.yml`
- 증상: `cloudflared tunnel info loft` 가 이름 `spark` 인 터널과 그 커넥터를 출력한다. 컷오버 중 "커넥터가 OCI 하나만 남았는지" 이것으로 보면 엉뚱한 터널을 확인하게 된다.
- 원인: cloudflared 는 기본 설정 파일 `~/.cloudflared/config.yml` 을 읽고, 그 안의 `tunnel:` 이 명령줄의 터널 이름보다 앞선다.
- 피하는 법: `bash infra/scripts/tunnel-connectors.sh` 를 쓴다. 이 스크립트는 `cloudflared --config /dev/null tunnel info <id>` 로 부르고, id 는 `infra/cloudflared/loft.yml` 에서 읽는다. 답한 터널 id 가 다르면 실패한다. 손으로 칠 때도 `--config /dev/null` 을 붙인다.

### KI-023: 한 터널에 커넥터가 둘이면 요청이 두 호스트로 갈린다 (M7)

- 상태: Open
- 영역: infra
- 근거 파일: `infra/compose.prod.yml`(`cloudflared`, 프로필 `tunnel`), `infra/scripts/deploy.sh`(마커 `/opt/loft/state/tunnel-armed`), `docs/runbooks/cutover-oci.md`
- 증상: 같은 자격 증명으로 cloudflared 를 두 곳(집 서버와 VM, 또는 worktree)에서 띄우면 Cloudflare 가 `loft.jeeklee.com` 요청을 두 커넥터에 나눈다. 두 곳 모두 서버와 DB 가 살아 있으면 가입·세션·쓰기가 두 DB 로 갈라지고, 사용자는 요청마다 로그인됐다 안 됐다 한다. 갈라진 데이터는 합칠 수 없다.
- 원인: 터널은 커넥터를 같은 출처의 복제본으로 보고 고르지 않는다. 어느 커넥터 뒤에 어느 DB 가 있는지 모른다.
- 피하는 법: 운영 cloudflared 는 VM 에서만, `tunnel-armed` 마커가 있을 때만 뜬다(R2). `deploy.sh` 는 마커를 만들지 않고, 마커가 없으면 떠 있는 cloudflared 를 지운다. worktree 나 집 서버에서 `--profile tunnel` 을 켜지 않는다. 커넥터를 옮길 때(컷오버, 롤백)는 한쪽 서버를 먼저 멈춰서 겹치는 동안 쓰기를 받는 쪽이 하나뿐이게 한다. 확인은 `tunnel-connectors.sh --expect oci`.

### KI-024: 발화자의 LiveKit 허용 목록은 그것을 고쳐 주는 월드 연결보다 오래 남을 수 있다 (M3)

- 상태: Resolved (2026-11-16, PR #559) — [#543](https://github.com/JeekLee/loft/issues/543): 월드 소켓만 끊긴 경우를 라이브 e2e 가 지킨다(아래 확인 범위), 설계 한계는 남는다.
- 영역: realtime
- 근거 파일: `docs/spikes/V1-livekit-subscription.md` §2·§5.4b, `packages/protocol/proto/loft/v1/voice.proto`(`VoiceAudibleSet`)
- 증상: 음성의 SFU 강제는 발화자 브라우저가 거는 `setTrackSubscriptionPermissions` 다(Ruling R18). 그 허용 목록은 발화자의 **월드 WebSocket** 으로 오는 `VoiceAudibleSet` 를 받을 때만 바뀐다. 월드 소켓과 LiveKit 연결은 따로 끊긴다. 그래서 발화자의 월드 소켓이 끊겨 유예(10초) 중이거나 다시 붙는 중인데 LiveKit 은 살아 있으면, SFU 는 그 소켓이 끊긴 것을 클라이언트가 알 때까지 마지막 목록을 지킨다(반쯤 열린 TCP 는 아래 Pong 감시가 15초 안에 끊는다). 그 사이 멀어진 사람도 계속 듣는다. 듣는 사람 쪽도 같다: 듣는 사람의 월드 소켓이 끊기면 다른 사람들의 집합에서 빠지는 것은 서버가 그를 지울 때다. 정상일 때의 지연(이동 → 가청 집합 재계산 ≤5Hz → 신호 왕복, 수백 ms)과 다른, 길이가 정해지지 않은 창이다.
- 원인: 권한을 정하는 쪽(서버의 가청 관계)과 권한을 SFU 에 거는 쪽(발화자 브라우저)이 다르고, 둘을 잇는 것은 월드 소켓 하나뿐이다. LiveKit v1.13.11 에는 서버가 발화자별 허용 목록을 거는 API 가 없다(스파이크 §4).
- 피하는 법 (Ruling R19, 양쪽 모두 fail closed):
  - 클라이언트(V6): ① 월드 소켓이 끊기면, ② (재)입장 뒤 첫 `VoiceAudibleSet` 을 받기 전에는, ③ LiveKit 이 전체 재연결(`RoomEvent.Reconnecting` → 새 참가자)할 때 `setTrackSubscriptionPermissions(false, [])` 를 걸고 모두 구독 해제한다. 새 집합이 와야 다시 연다. 마이크를 켜기 전에도 `(false, [])` 를 먼저 건다.
  - 서버(V2b): 소켓이 닫힌 참가자(유예 중 포함)는 그 즉시 모든 듣기 쌍에서 빠진다(다른 사람들의 집합에서 바로 사라지고, 그들의 허용 목록에서도 빠진다). 다시 들어오면 처음부터 계산한다.
  - 반쯤 열린 소켓(M3 F1, 최종 리뷰 M1): 노트북이 Wi-Fi → 셀룰러로 옮기거나 잠에서 깨면 LiveKit 은 몇 초 안에 되살아나는데 월드 소켓의 옛 TCP 연결은 반쯤 열린 채로 남아 브라우저가 OS 시간 초과(수 분)까지 `open` 으로 본다. 그동안 ① 이 일어나지 않아 발화자의 허용 목록이 마지막 S 로 남는다. 그래서 `shared/api/realtime/socket-client.ts` 가 Pong 감시를 한다: 5초 Ping 틱마다 보낸 Ping 중 답이 없는 것이 2개면(`MAX_UNANSWERED_PINGS`) 소켓을 스스로 닫고 `closed`(→ 월드 `offline` → `voice.worldOffline()`, ①) 후 보통처럼 다시 연결한다. 마지막 Pong 뒤 10–15초. M10 R9: 이 규칙은 보이는 페이지에 유지한다. 숨긴 페이지는 마지막 Pong(아직 없으면 open) 뒤 벽시계 45초(`HIDDEN_PONG_TIMEOUT_MS`)가 지나야 닫는다. Android 정지 후 잠깐 깨어난 틱이 대기 중 Pong보다 먼저 실행될 수 있다. R17: macrotask 한 번으로 네트워크 이벤트 순서를 보장할 수 없으므로, 숨김 종료에는 응답 없는 probe Ping을 보낸 뒤 틱이 계속 실행된 5초(`HIDDEN_PROBE_GRACE_MS`)도 필요하다. 이전 틱과의 간격이 Ping 주기의 두 배보다 크면 오래된 근거를 버리고 probe를 다시 보낸다. Pong은 나이와 probe를 모두 초기화한다. 보이면 미응답 수를 초기화하고 즉시 Ping을 보낸다. 숨김 시간 초과는 `socket_pong_timeout`의 `hidden: true`로 기록한다. 타이머가 실행되는 한 숨김 감지 창은 약 45초 + probe 5초 + 다음 틱 지연이며, 완전히 정지된 페이지는 실행 재개 후 판정한다(단위 테스트 `socket-client.test.ts` "Pong watchdog"). hermetic e2e 의 가짜 `/ws` 는 `e2e/pong.ts` 로 Ping 에 답한다.
  - 대가: 네트워크가 잠깐 흔들리면 그동안 소리가 끊긴다.
  - 남는 것: 발화자 브라우저가 이 규칙을 어기는 버그(그 발화자 한 명의 소리만 드러남). 라이브 e2e `voice-world-drop.spec.ts` 가 "월드 소켓을 끊은 발화자의 소리가 멀어진 사람에게 0 바이트" 를 지킨다(#543). 변조된 발화자는 자기 소리만 드러낼 수 있다.
  - 확인 범위(M3 V9, TD1 #543): 라이브 e2e `apps/web/e2e/live/voice.spec.ts` 는 정상 연결에서 먼 사람·차단·다른 층에 바이트가 가지 않음과 먼 제3자 0 바이트를 진짜 LiveKit 으로 지킨다. 듣는 쪽이 강제로 구독해도(`forceSubscribe`) 그렇다 — 발화자 허용 목록만의 성질이다. **월드 소켓만 끊긴 경우**는 `apps/web/e2e/live/voice-world-drop.spec.ts` 가 진짜 서버·LiveKit 으로 잰다(Playwright `routeWebSocket` 이 페이지의 월드 `/ws` 만 끊고 LiveKit 은 그대로 둔다, 제품 테스트 훅 없음, 듣는 쪽은 강제 구독): ① 발화자 소켓이 닫히면 허용 목록이 바로 `[]` 이고 듣는 사람 마지막 바이트는 끊은 뒤 ≤ 3초(잰 값 0.24–0.31초), 그동안 발화자 LiveKit 은 연결된 채 계속 송신한다; 반쯤 열린 소켓(양방향 프레임 버림)은 보이는 페이지의 Pong 감시가 ≤ 15초(+1.5초 여유) 안에 닫고(잰 값 10.5–14.7초) 이어서 ①; V2b 듣는 사람 소켓이 닫히면 발화자 허용 목록에서 빠지고 ≤ 4초(잰 값 0.27–0.44초) 안에 0 바이트; 다시 붙으면 새 집합으로만 열린다(끊긴 동안 멀어진 사람은 다시 붙은 뒤 첫 집합에도 없다). 단위 테스트로만 지키는 것: 숨긴 페이지의 Pong 감시(45초 + probe 5초, `socket-client.test.ts` "Pong watchdog")와 ③ LiveKit 전체 재연결(`voice-session.test.ts`). 숨긴 페이지 타이머·LiveKit 재연결은 라이브로 결정적으로 일으킬 수 없고, 둘 다 위 라이브 경로와 같은 닫기(`close` → `(false, [])`)로 끝나므로 받아들인다.

### KI-025: HTTP 속도 제한 예산은 서버가 살아 있는 동안 남는다 (테스트가 한도에 걸릴 수 있다) (M3)

- 상태: Open
- 영역: backend
- 근거 파일: `apps/server/runnable/server/src/main/java/com/jeeklee/loft/api/config/{HttpRateLimiter,RateLimitConfig}.java`, `apps/server/runnable/server/src/test/java/com/jeeklee/loft/support/DatabaseCleaner.java`
- 증상: 한 사용자가 1분에 닉네임을 6번 바꾸면(아바타 21번, 차단·해제 21번, 10분에 신고 6번) 6번째부터 `429 COM-429` 다. 같은 서버로 여러 테스트가 같은 사용자를 쓰면 앞 테스트의 호출이 뒤 테스트의 예산을 먹는다.
- 원인: 예산은 메모리의 슬라이딩 윈도(판정 R11)이고 서버(테스트에서는 캐시된 Spring 컨텍스트)가 살아 있는 동안 남는다. 실패한 호출도 센다.
- 피하는 법: 통합 테스트는 `DatabaseCleaner` 확장이 테스트마다 `RateLimitConfig.resetBudgets()` 로 비운다. 한 테스트 안에서는 한도를 넘지 않게 짠다(예: `MeApiIT.putNicknameErrors` 는 닉네임 호출이 딱 5번). 라이브 e2e(Playwright, `e2e:live`)는 서버 하나를 끝까지 쓰므로, 같은 계정으로 위 한도를 넘는 시나리오는 테스트마다 다른 계정(이메일)으로 로그인한다.

### KI-026: 운영 서버 컨테이너가 VM 자신의 공인 IP 로 LiveKit API 에 닿는지 확인하지 않았다 (M3)

- 상태: Resolved (2026-11-05, 음성을 켠 첫 운영 배포 `dc095cd3`: 서버 컨테이너에서 `https://lk.loft.jeeklee.com/` 이 200, OCI 가 헤어핀을 넘긴다. 대안 경로는 필요 없다)
- 영역: infra
- 근거 파일: `infra/compose.prod.yml`(`server` 의 `LOFT_VOICE_LIVEKIT_API_URL`), `infra/livekit/livekit.yaml`(`bind_addresses: 127.0.0.1`), `apps/server/contexts/voice/voice-infra/.../LiveKitProperties.java`(`serverApiUrl()`)
- 증상: 없음(확인 결과 헤어핀이 된다). 확인 전 걱정: 서버는 LiveKit API 를 `LOFT_VOICE_LIVEKIT_API_URL` 이 비어 있으면 `https://lk.loft.jeeklee.com` 으로 부른다. 서버 컨테이너(브리지 네트워크)에서 이 이름은 VM 자신의 고정 공인 IP `140.245.68.250` 이다. OCI 가 그 주소로 나갔다 돌아오는 연결(헤어핀)을 넘겨주는지 확인하지 않았다. 안 되면 계정 삭제 때의 `RemoveParticipant` 만 실패한다(토큰 발급은 서버 안에서 서명할 뿐이라 LiveKit 을 부르지 않는다, 판정 R18).
- 원인: LiveKit 시그널링(7880)은 VM 루프백에만 있고(호스트 네트워크) Caddy 만 `:443` 에서 받는다. 브리지 컨테이너에서 루프백은 보이지 않는다.
- 피하는 법: 플래그를 켠 첫 배포의 확인 목록(`infra/livekit/README.md` "음성 플래그를 처음 켤 때" 3번)대로 `ssh prod-app-01 'docker exec loft-server-1 curl -sS -o /dev/null -w "%{http_code}\n" https://lk.loft.jeeklee.com/'` 이 200 인지 본다. 안 되면 `.env.prod` 에 `LOFT_VOICE_LIVEKIT_API_URL` 을 두고 `server` 에 `extra_hosts: ["lk.loft.jeeklee.com:host-gateway"]` 를 더해 Caddy 의 `:443`(모든 주소)으로 보내거나(인증서 이름이 맞는다), 다른 경로를 고른다. 7880 을 루프백 밖으로 열지 않는다.

### KI-027: 작업실 비밀번호 실패 횟수는 메모리에만 있다 (재시작하면 초기화) (M4)

- 상태: Open
- 영역: backend
- 근거 파일: `apps/server/contexts/studio/studio-app/src/main/java/com/jeeklee/loft/studio/application/service/StudioAccessService.java`
- 증상: 서버를 다시 띄우면 (작업실, 사용자)당 "10분에 5번 실패" 카운터가 비어, 막혀 있던 사람이 곧바로 다시 5번 시도할 수 있다.
- 원인: 카운터는 단일 인스턴스 메모리 상태다(판정 R4, ADR-0002, ADR-0013).
- 피하는 법: 재시작은 드물고 BCrypt 확인은 bounded 풀(소켓마다 한 번에 하나)을 지나므로 받아들인다. 다중 인스턴스로 가면 공유 저장소로 옮긴다.

### KI-028: 회수 알림이 `StudioExited(CLOSED)` 보다 먼저 올 수 있다 (M4)

- 상태: Open
- 영역: realtime
- 근거 파일: `apps/server/runnable/server/src/main/java/com/jeeklee/loft/api/realtime/WorldNotificationPusher.java`, `apps/server/contexts/world/world-infra/src/main/java/com/jeeklee/loft/world/infrastructure/studio/StudioEventRelay.java`
- 증상: 작업실 안에 있던 주인이 회수되면 홈의 "작업실이 회수됐어요" 카드가 맵이 복도로 바뀌기 전에 보일 수 있다.
- 원인: 알림함의 `NotificationsChanged`는 액터를 거치지 않고 사용자 소켓에 직접 가고, 내보내기(`StudioClosed` → `StudioExited`)는 액터 명령으로 간다(ADR-0013).
- 피하는 법: 웹은 두 메시지의 순서를 가정하지 않는다. 테스트도 둘을 따로 기다린다(`apps/web/e2e/live/studio.spec.ts`).

### KI-029: 탈퇴한 사용자의 작업실과 대기 중인 신청이 남는다 (관리자가 정리) (M4)

- 상태: Resolved (2026-11-16, PR #555) — TD-015 상환으로 닫힘([#538](https://github.com/JeekLee/loft/issues/538)): 탈퇴한 주인의 작업실은 탈퇴 트랜잭션에서 반납되고, 대기 중인 신청은 탈퇴 커밋 뒤 삭제되며, 남은 신청의 승인은 `STU-040` 으로 거절된다. 아래 증상·피하는 법은 그 전의 기록이다.
- 영역: backend
- 근거 파일: `apps/server/contexts/studio/`(어떤 리스너도 `UserDeletedEvent` 를 받지 않는다), 관리자 화면 `apps/web/src/pages/admin/`(판정 R23: 이름·태그 null → "탈퇴한 사용자")
- 증상: 작업실 주인이 탈퇴해도 작업실은 ALLOCATED 로 남는다(칸을 차지하고, 문에 이름과 잠금이 그대로). 탈퇴한 사람의 PENDING 신청도 대기열에 남고, 그것을 승인하면 없는 계정에 작업실이 분양된다.
- 원인: studio BC 가 계정 삭제를 듣지 않는다(M4 최종 리뷰 M2).
- 피하는 법(관리자 런북, 최종 리뷰 M3): `/admin` 의 "분양된 작업실" 탭에 주인이 **"탈퇴한 사용자"** 로 보이면 사유("탈퇴한 계정")를 적어 **회수**한다. "신청" 탭에서 신청자가 "탈퇴한 사용자"면 **승인하지 말고 거절**한다.

### KI-030: 입장을 기다리는 동안 다른 명령의 `COM-*` 오류가 오면 그 입장이 끝난다 (M4)

- 상태: Open
- 영역: frontend
- 근거 파일: `apps/web/src/entities/world/model/world.ts`(입장 대기 `entry` 와 오류 처리)
- 증상: 문을 연 직후 말풍선 같은 다른 명령이 `COM-*`(검증·속도 제한) 오류를 받으면, 아직 답이 오지 않은 입장이 실패로 정리된다. 다시 열면 된다.
- 원인: 직접 응답 `Error` 에는 어느 명령에 대한 답인지가 없어서, 클라이언트는 입장 대기 중의 일부 오류를 입장 실패로 본다(S6 재리뷰 N1, 범위는 이미 좁혔다).
- 피하는 법: 받아들인다. 고치려면 `Error` 에 요청 상관 id 를 더한다(프로토콜 변경).
- M20b: 재생 출시 스위치를 제거해도 `RequestPlayback`의 채널 없음·닫힘·조회 실패 시 빈 상태 응답은 유지한다. 관련 없는 `COM-400`으로 입장을 취소하지 않는다. LiveKit 설정용 voice/perform 스위치는 유지한다.

### KI-031: 10초 입장 제한 뒤 늦게 온 `StudioEntered`·`STU-002` (M4)

- 상태: Open
- 영역: frontend
- 근거 파일: `apps/web/src/entities/world/model/world.ts`(입장 시간 제한), `apps/web/src/features/studio-entry/`
- 증상: 반쯤 끊긴 소켓이나 아주 느린 연결에서만: 10초 제한으로 비밀번호 대화상자 없는 입장이 정리된 뒤 `StudioEntered` 가 오면 들어가긴 하지만 그 직전 방 프레임이 범위 밖으로 기록되고(텔레메트리 잡음), 늦은 `STU-002` 는 대화상자 대신 알림으로 보인다.
- 원인: 시간 제한이 `entry` 예외를 지운다(S6 재리뷰 N2).
- 피하는 법: 받아들인다(상태는 스냅샷이 맞춘다).

### KI-032: 390px 화면에서 작업실 알림 카드가 힌트 버튼을 가릴 수 있다 (M4)

- 상태: Resolved (M20b, 2026-11-13)
- 영역: frontend
- 옛 여러 장의 모서리 카드 경로가 제거됐다. `widgets/studio-notice`는 알림함의 가장 오래된 미확인 결과 한 장을 중앙 overlay로 표시한다(M11b 배치, M20 R23, ADR-0029).

### KI-033: 서버를 재시작하면 작업실 큐 곡은 처음부터, 홀은 맨 앞부터 나온다 (M5·M17)

- 상태: Open
- 영역: backend
- 근거 파일: `apps/server/contexts/playback/playback-app/src/main/java/com/jeeklee/loft/playback/application/service/PlaybackEngine.java`(끝난 곡만 지움), `docs/adr/0015-playback-timeline-in-playback-bc.md`
- 증상: 배포·재시작 뒤 사람들이 다시 붙으면 그때 틀던 큐 레인 곡이 그 자리에서 이어지지 않고 처음부터 나온다. 홀 플레이리스트도 커서가 맨 앞에서 다시 시작한다. 버전은 재시작 뒤에도 앞선 값보다 크므로(부팅 ms × 1000 + 카운터) 클라이언트가 새 상태를 버리지는 않는다.
- M17 예외: 작업실 기본 재생목록은 마지막으로 시작한 곡의 id·위치를 DB에 저장한다. 재시작·빈 방 뒤에는 그 커서 **다음 곡**부터 시작하며 중단된 재생목록 곡을 다시 틀지 않는다. 큐 곡은 이 커서를 움직이지 않는다(ADR-0025).
- 원인: 큐·홀의 타임라인(지금 곡, 시작 시각, D)은 메모리에만 있고(ADR-0015, 판정 R2), 큐에서 곡을 지우는 것은 그 곡이 **끝날 때**다. 재시작하면 지금 곡이 큐 맨 앞에 남은 채 `IDLE` 이다.
- 피하는 법: 받아들인다(배포는 몇 분, 곡 하나가 다시 나올 뿐). 이어 틀게 하려면 곡 시작 때 `(itemId, startedAt)` 를 채널 행에 저장하고 부팅 때 그 위치로 되살린다. 그때도 "빈 채널 = 지금 곡 끝남"(R5) 규칙과 맞춰야 한다(재시작 동안은 모두 끊김 → 유예).

### KI-034: `<audio>` 로 트는 mp3 의 시작점이 브라우저마다 최대 약 50ms 다르다 (M5)

- 상태: Open
- 영역: frontend
- 근거 파일: `apps/web/src/features/playback-player/lib/audio-element-player.ts`, upload 메타 `encoder_delay_samples`·`encoder_padding_samples`(`apps/server/contexts/upload/`)
- 증상: 같은 곡을 Chrome 과 Firefox·Safari 가 같은 `currentTime` 으로 틀어도 들리는 소리가 수십 ms(LAME 인코더 지연 576 + 디코더 지연 529 샘플 ≈ 25ms@44.1kHz, 브라우저가 Xing/LAME 태그의 gapless 정보를 쓰는지에 따라 0–50ms) 어긋날 수 있다. 같은 브라우저끼리는 같다(라이브 e2e 는 Chromium 둘·셋).
- 원인: 판정 R13. M5 는 큰 파일을 AudioBuffer 로 디코딩하지 않고 `<audio>` + `MediaElementAudioSourceNode` 를 쓴다. 브라우저마다 mp3 앞부분 처리가 다르다. 서버는 정규화용 값(LAME 지연·패딩)을 저장만 한다.
- 피하는 법: 드리프트 임계값(200ms) 아래라 보정 루프는 이것을 고치지 않는다(고치려고 하면 seek 이 반복된다). M6 의 perform 곡처럼 정확해야 하는 경로는 저장된 지연·패딩으로 시작점을 맞춘다(설계 §6.2, S1).

- M13 정밀 경로: Chromium 156·Firefox 157·WPE WebKit 27.2 의 raw WebCodecs mp3 디코더 지연은 44.1/48kHz 모두 529 샘플, raw Opus 는 모두 312 샘플이었다. 런타임 자체 펄스 측정으로 mp3 지연을 빼고, Opus 는 기존 Chromium 송신 보정에 포함된 312 대비 차이만 링 위치에서 뺀다. `<audio>` 의 컨테이너 gapless 차이는 여전히 이 이슈 범위다.

### KI-035: 업로드 곡의 읽기 URL 은 받은 사람이면 누구나 최대 1시간 쓸 수 있다 (OCI PAR) (M5)

- 상태: Open
- 영역: infra
- 근거 파일: `apps/server/contexts/upload/upload-infra/src/main/java/com/jeeklee/loft/upload/infrastructure/storage/OciObjectStore.java`, `apps/server/contexts/playback/playback-app/src/main/java/com/jeeklee/loft/playback/application/service/PlaybackMediaService.java`, `apps/web/nginx/security-headers.conf`
- 증상: (1) 작업실을 나간 사람도 이미 받은 `audioUrl` 로 그 파일을 만료(발급 뒤 1시간, 같은 객체의 URL 은 15분 이상 남았으면 재사용하므로 실제로는 받은 때부터 15–60분)까지 내려받을 수 있다. 다른 사람에게 넘기면 그 사람도 된다. (2) 응답에 `Access-Control-Allow-Origin: *` 가 붙는다(OCI 가 정함, M5 P3 실측): 어느 사이트의 스크립트든 URL 만 알면 읽는다. (3) 서버를 재시작하면 PAR 캐시가 비어 같은 곡에 새 PAR 이 생기고, 옛 것은 만료까지 남는다(하루 한 번 정리, TD-025). (4) 개발·e2e 의 로컬 저장소는 서명 키가 부팅마다 새로(`loft.storage.local.secret` 비움) 재시작하면 옛 URL 이 403 이다 — 웹 엔진은 다시 받는다.
- 원인: 판정 R8/R9. 객체 한정 ObjectRead PAR 은 bearer 링크다(소유자 확인 없음). 방송(`PlaybackState`)에는 URL 을 넣지 않고 청중 확인(`GET /api/playback/items/{id}/media`) 뒤에만 주므로 처음 받는 것은 막지만, 받은 뒤는 막을 수 없다. 버킷은 비공개이고 목록 권한은 없다(`BucketListingAction.Deny`).
- 피하는 법: 받아들인다(올린 곡은 그 작업실 사람에게 들려주려고 올린 것). URL 을 로그·방송·오류 메시지에 넣지 않는다. 더 좁히려면 TTL 을 곡 길이 + 여유로 줄이거나, 같은 출처 프록시(`/media/`, P3 의 대안)로 세션을 확인한다(VM 대역폭 비용).

### KI-036: 이전 링크 플레이어의 접힌 패널 표시 (M5)

- 상태: 해결: YouTube 제거(M9)
- SoundCloud에서 이어지는 표시 기대와 동작은 KI-045를 참고한다.

### KI-037: 페이지를 연 직후 시작한 곡은 시계 오프셋 오차(최대 RTT/2)만큼 어긋난 채 남을 수 있다 (M5)

- 상태: Resolved (2026-11-05, M5 P10, 판정 R38)
- 영역: realtime
- 근거 파일: `apps/web/src/shared/api/realtime/{socket-client,clock}.ts`(Ping 5초마다, RTT 최소 샘플), `apps/web/src/shared/lib/playback/drift.ts`(임계값 200ms), `apps/web/e2e/live/playback.spec.ts`
- 증상: 라이브 e2e(같은 기계, 2026-11-05)에서 6번 중 한두 번, 페이지를 막 다시 연 브라우저가 서버 타임라인보다 약 180–190ms 늦은 채로 곡 끝까지 갔다(다른 브라우저는 ±20ms). 드리프트 보정은 200ms 를 넘어야 seek 하므로 고치지 않는다.
- 원인: 연결 직후에는 시계 샘플이 한두 개뿐이고, 페이지가 무거운 로드(번들·Phaser 시작) 중에 받은 Pong 은 받는 쪽에서 늦게 처리돼 RTT 가 크게(수백 ms) 잡힌다. 추정식 `serverNow − (sent + rtt/2)` 는 왕복이 대칭이라고 가정하므로 오차가 최대 RTT/2 다. 측정값(188ms) ≈ 그런 샘플 하나의 RTT/2 다. 더 좋은 샘플이 오면 기대 위치가 바뀌지만 그 차이도 200ms 아래면 seek 하지 않는다.
- 고친 것(R38): 소켓이 열리면 첫 Ping 뒤 0.25초 간격으로 4번 더 보낸다(`CLOCK_BURST_PINGS`·`CLOCK_BURST_GAP_MS`, Pong 감시는 세지 않고 닫히면 멈춘다). 오프셋 추정이 50ms 넘게 바뀌면(`PlaybackSession.clockOffsetChanged`, 바인딩이 다음 태스크에 부른다) 3초 휴지와 상관없이 바로 재서 50ms 넘게 어긋났으면 맞춘다(`DriftCorrector.realign`, `REALIGN_THRESHOLD_MS`). 고친 뒤 라이브 e2e 의 공개 작업실 시나리오는 연속 10번 넘게 ≤150ms 를 지켰다(고치기 전 약 3번에 1번 실패).
- 피하는 법: 시계 샘플을 줄이거나 버스트를 Pong 감시에 세지 않는다. 주기 점검의 200ms 임계값만으로는 처음의 나쁜 추정이 곡 끝까지 남는다.

### KI-038: Playwright 의 페이지 호출과 트레이스는 사용자 제스처로 쳐서 자동 재생 막힘을 풀어 버린다 (M5)

- 상태: Open
- 영역: frontend
- 근거 파일: `apps/web/e2e/live/playback-hall.spec.ts`, `apps/web/playwright.live.config.ts`(`--autoplay-policy=no-user-gesture-required`, `trace: "retain-on-failure"`)
- 증상: "소리 켜기" 알약이 뜨는지 보는 시나리오에서 자동 재생이 막히지 않고 바로 재생된다. 페이지의 `navigator.userActivation.hasBeenActive` 가 입력 없이 로드 0.4초쯤 `true` 가 된다.
- 원인: Playwright 는 `page.evaluate`, 로케이터 검사, 트레이스 스냅샷을 CDP `Runtime.callFunctionOn(userGesture: true)` 로 돌린다. 하나라도 곡이 시작되기 전에 돌면 그 문서는 사용자 활성화를 얻는다. 라이브 설정의 기본 브라우저는 아예 자동 재생 허용 플래그로 뜬다.
- 피하는 법: 막힘을 보는 시나리오는 플래그 없는 브라우저를 따로 띄우고(`browser.browserType().launch()`), 그 파일은 `test.use({ trace: "off" })`, 로그인·온보딩은 `page.request` 로만 하고, `goto` 뒤 곡이 시작될 때까지 페이지를 건드리지 않는다(지금 6초 기다림).
- 최종 리뷰 M10 의 검증 한계: 6초 무입력 대기와 알약 등장 확인은 유용하지만, 알약 클릭 전 로케이터 검사와 `sample()` 도 활성화를 줄 수 있다. 따라서 현 시나리오만으로 클릭 직전까지 활성화가 없었음을 입증하지 못한다. 단일 버튼·해제 뒤 동기화 검증은 유지하고, 후속 테스트에서는 CDP 사용자 제스처가 없는 관측 경로로 클릭 전 상태를 증명한다.

### KI-039: 라이브 재생 시나리오에서 2F→1F 엘리베이터 대화상자가 닫히지 않은 관측 (M5 최종 리뷰 M8)

- 상태: Open (원인 미확인, 제품 버그로 확정하지 않음)
- 영역: frontend / realtime
- 근거 파일: `apps/web/src/features/elevator/ui/ElevatorDialog.tsx`, `apps/web/e2e/live/playback-hall.spec.ts`; 외부 M5 `P10-report.md` 의 2F→1F 관측
- 증상: P10 라이브 실행에서 “1층으로 가기”를 누른 뒤 엘리베이터 대화상자가 계속 열려 있었다. 이후 시나리오는 2층에서 끝나도록 순서를 바꿨다. 실패 당시 와이어 응답/오류와 이동·속도 제한 상태가 없어 원인은 판정할 수 없다.
- 후속 확인: 1F→2F→1F 왕복 시나리오를 추가·조사하고 `UseElevator` 요청과 대응 응답/오류, 현재 층, 이동 진행 상태 및 rate-limit 상태를 함께 캡처한다. 재현 시점의 근거로 원인을 좁히고 대화상자 닫힘과 1층 복귀를 각각 검증한다. 기존 순서 변경을 해결 증거로 보지 않는다.

### KI-040: perform 곡 위치를 비영 Opus padding 에 싣는다 (M6)

- 상태: Open (의도적으로 수용한 상호운용 제약)
- 영역: frontend / realtime / LiveKit
- 근거: S1 §7 A-N1, ADR-0017, `shared/lib/perform-audio/opus-padding.ts`
- padding 끝 `0x53` + uint32 BE 48kHz 곡 위치는 RFC 6716 §3.2.5 의 인코더 padding=0 MUST 를 어긴다. 디코더의 임의 padding 수용과는 별개다. SFU/egress 가 padding 을 정규화하면 도장이 사라진다.
- 도장 없는 프레임은 링에 넣지 않으며 이전 도장으로 추측하지 않는다. LiveKit E2EE 와 함께 쓰지 않는다. LiveKit 업그레이드 때 실제 송수신·일반 음성 회귀를 다시 잰다. 대안은 RTP↔곡 위치 대응을 데이터 채널로 옮기는 것이다.

### KI-041: perform 음향 보정의 실기기 정확도는 아직 미측정 (M6)

- 상태: Open
- 영역: frontend / audio
- F8 처프 8회·검출≥5·IQR≤10ms 루프백 검사는 구현되었지만 내장/USB 마이크와 유선/Bluetooth 출력 조합의 실제 노래 정확도는 사용자 확인 전이다. 합성 가수는 마이크 입력 경계에 비프를 넣어 음향 지연을 제외하므로 최종 믹스 측정이 이 항목을 닫지 않는다.
- 장치별 저장, 장치 변경 뒤 다시 맞추기, 건너뛰기의 estimate 표시를 유지한다. [실기기 목록](../infra/livekit/README.md)의 결과를 기록한 뒤 해결 여부를 판단한다.

### KI-042: perform 무대는 메모리 상태여서 서버 재시작하면 닫힌다 (M6)

- 상태: Open (설계상 동작)
- 영역: world / realtime
- 공연자·복귀 자리·토크백·부스 잠금은 world 액터 메모리에만 있다. 재시작 때 무대는 복원되지 않는다. 재생 자체도 KI-033 정책을 따른다. 곡 중 재접속 유예는 같은 서버가 살아 있을 때만 부스 상태를 유지한다.

### KI-043: 늦은 perform 목소리는 재생하지 않는다 (M6 사용자 결정)

- 상태: Open (설계상 동작)
- 영역: frontend / playback
- 링 렌더 커서보다 늦은 PCM 은 이미 지난 부분을 버리고 구멍은 20ms 페이드로 은닉한다. 반주 위치/D 를 곡 중에 바꾸지 않는다. 큰 상향 지연 스파이크에는 노래 일부가 빠질 수 있다.
- 청중 누적 여유 보고로 다음 곡 경계에서만 D 를 50ms 단위로 올린다(최대 1500, 설정값이 바닥). 건강한 곡마다 50ms 씩 내려가고 IDLE 에서 boost 를 지운다. 현재 곡 손실을 다음 곡 개선과 혼동하지 않는다.

### KI-044: 이전 링크 플레이어의 접힌 패널 표시 (M8)

- 상태: 해결: YouTube 제거(M9)
- SoundCloud에서 이어지는 동작은 KI-045를 참고한다.

### KI-045: 접힌 패널의 SoundCloud 위젯과 출처 표기 (M9)

- 상태: Open (사용자 결정, R7)
- 영역: frontend / playback
- 패널을 접으면 위젯은 마운트된 채 화면 밖(off-canvas)에 남고 소리는 계속 재생된다. 다시 열어도 인스턴스를 재시작하지 않는다.
- SoundCloud는 보이는 공식 플레이어와 출처 표기를 기대한다. 열린 패널에서는 클래식 위젯과 `SoundCloud에서 듣기 · <제목>` 크레딧 링크를 표시하지만 접힌 동안 둘 다 가려진다. 이 표시 기대와 사용자 결정 사이의 위험을 유지하며 실기기에서 확인한다.
- 근거: ADR-0018, `features/playback-player/lib/soundcloud-player.ts`, `widgets/now-playing/ui/NowPlaying.tsx`, 헤르메틱 `e2e/playback-panel.spec.ts`.

### KI-046: silent gaps freeze Android background pages (M10)

- 상태: Resolved (P1); Samsung Internet 실기기 확인은 배포 뒤 수행한다.
- 영역: frontend / playback
- 곡 사이에 소리 없는 시간이 생기면 Android가 숨긴 렌더러를 얼려 다음 곡의 타이머·fetch·iframe 로드를 늦출 수 있다.
- 일반 mp3는 두 `<audio>`를 번갈아 미리 준비하고 이전 곡의 자연 끝을 보존한다. 리드 시간·미디어 fetch·perform/위젯 전환은 실제 무음 WAV를 반복하는 별도 네이티브 `<audio>`가 덮고, 소리가 나거나 idle/dispose면 멈춘다. 숨긴 다음 곡은 리드 타이머 없이 0부터 시작하며 SoundCloud는 같은 iframe에서 `widget.load`한다.

정밀 perform 경로는 `playing` 승인과 별도로 디코드 PCM 준비 및 SongAnchor 위치 ≥ 0(또는 fallback 요소의 playing)을 확인할 때까지 네이티브 keep-alive를 유지한다. normal→perform의 바이트 fetch·미래 anchor 리드가 포함되며, 네이티브 루프는 공유 48 kHz 컨텍스트 밖에 남는다.

### KI-047: background timeout or OS interruption leaves the current song non-playing (M10)

정밀 어댑터의 media-element fallback도 pause/stalled/waiting 및 타임라인 종료 전 early-ended를 기존 item/backoff/gesture recover 정책으로 복구한다. 요청한 pause는 억제하고 자연 종료 및 정상 decoded 정밀 경로는 유지한다.

- 상태: Resolved (P2); Samsung Internet 실기기 확인은 배포 뒤 수행한다.
- 영역: frontend / playback
- 같은 버전 PlaybackState를 버리거나 SoundCloud의 READY/PLAY 시간을 숨김 중에도 세면 복귀 뒤에도 loading/blocked/unplayable이 남는다. 전화·다른 앱의 오디오 포커스도 네이티브 재생만 멈출 수 있다.
- `recover(reason)`은 visible/pageshow/focus, 재접속 기준점, 같은 버전 상태, 첫 pointerdown, Media Session play와 네이티브 중단에서 현재 타임라인 위치로 복구한다. 복귀 이벤트 묶음은 스냅샷·SetAway·복구 한 번으로 합치며 기준점 뒤 SetAway 재확인은 유지한다.
- waiting은 시작 시각이 지났으면 재생, blocked는 기존 소리 켜기 알약/제스처, 오래된 loading과 일시 오류는 같은 어댑터로 재시작한다. 자동 재시작은 곡별 2→4→8→16→30초 간격이며 playing에서 초기화하고 별도 재시도 루프는 만들지 않는다.
- SoundCloud READY/PLAY 예산은 보이는 시간만 센다. READY 시간 초과·API 네트워크 실패는 재시도 가능하지만 widget ERROR·snippet·미디어 HTTP 4xx는 곡 끝까지 유지한다. Media Session pause는 개인 음소거이며 서버 타임라인을 바꾸지 않는다.

### KI-048: SoundCloud 짧은 링크를 위젯에서 직접 불러올 수 없다 (M10b)

- 상태: Resolved (2026-11-06, `ed1d7adf`) — 서버 해석으로 우회했다. 문서 형식은 #547에서 정리한다.
- 영역: frontend / playback / backend
- 근거 파일: `apps/server/contexts/playback/playback-api/src/main/java/com/jeeklee/loft/playback/api/PlaybackApi.java:65`, `apps/server/contexts/playback/playback-api/src/main/java/com/jeeklee/loft/playback/api/AdminHallPlaylistApi.java:53`, `apps/server/contexts/playback/playback-api/src/main/java/com/jeeklee/loft/playback/api/StudioPlaylistApi.java:32`
- 증상: `on.soundcloud.com` 링크는 위젯 READY가 와도 `getCurrentSound()`가 null이라 곡 추가 미리보기가 대기 상태로 남을 수 있다. 브라우저의 리다이렉트 해석은 CORS에 막힌다.
- 피하는 법: 짧은 링크와 전체 트랙 URL 모두 미리보기·제출 전에 서버의 기존 SoundCloud 파서·메타데이터 어댑터로 해석한다. 세 API는 `@RateLimited(key = "playback-soundcloud-resolve", permits = 20, windowSeconds = 60)`으로 사용자별 60초당 20회 예산을 공유한다. 추가의 분당 10회 예산과 별개이며 입력은 파서의 2048자 제한을 유지한다.

### KI-049: 호스트 부하가 높으면 라이브 재생의 늦은 입장자 시각 검증이 흔들린다 (M11)

- 상태: Open
- 영역: realtime / test
- 근거 파일: `apps/web/e2e/live/playback.spec.ts`
- 증상: late-comer 재생 차이가 150ms 한도를 넘을 수 있다. M11 N2에서 315.966ms, 변경 없는 기준 `be5d54ac`에서도 164.672ms로 같은 검증이 실패했다.
- M12 R23 추가 근거: K2Q 최종 측정 225.174ms, 변경 없는 `eb756278`에서 278.907 / 163.844 / 257.377ms로 3/3 재현(호스트 부하 약 80). TD-033과 함께 추적하며 최종 통합 live 검증은 조용한 호스트에서 timing 전용 `heavy.sh --exclusive`로 실행한다.
- M21 추가 근거: `af812cf2`에서 실패 진단에 시각 표본·서버 재생 상태·호스트 부하를 추가했다. L 단위 4/4에서 차이가 100ms 이하였고, 2026-11-14 `650dda30`의 최종 live는 62/0/2로 2회 연속 통과했다. 다만 L4는 재현되지 않았고 원인·수정이 확정되지 않아 TD-033과 함께 Open을 유지한다. 남은 범위는 높은 부하에서 재발할 때 진단 자료로 원인을 분리하는 것이다.
- 원인: 병렬 빌드·브라우저 실행 중 호스트 부하에 민감한 시각 검증이다. 제품 결함 여부를 이 관측만으로 확정하지 않는다.
- 피하는 법: 다른 무거운 작업을 멈추고 해당 라이브 스펙을 다시 실행해 로그와 호스트 부하를 함께 남긴다. 한도나 재시도를 늘려 실패를 숨기지 않는다.

### KI-050: 게시판 왼쪽 위 모서리의 '!' 배지는 실시간으로 갱신되지 않는다 (M11 R3)

- 상태: Open
- 영역: frontend
- 근거 파일: `apps/web/src/app/bulletin-feed.tsx`
- 증상: 다른 사용자가 공지를 올리거나 다른 기기에서 읽어도 현재 화면의 게시판 왼쪽 위 모서리의 '!' 배지는 다음 조회까지 그대로일 수 있다.
- 원인: 사용자별 서버 마지막 확인 시각을 쓰되 라이브 push와 주기 polling은 없다. 앱 시작·1층 도착·창 포커스 때 다시 조회한다.
- 피하는 법: 최신 상태가 필요하면 창에 다시 포커스하거나 게시판 공지 탭을 연다. 공지 수정은 점을 다시 켜지 않으므로 새 알림이 필요하면 새 공지를 작성한다.

### KI-051: Linux Playwright WebKit의 추출 라이브러리와 WPE 변환 API 한계 (M13)

- 상태: Open
- 영역: frontend
- 근거 파일: `apps/web/playwright.config.ts`, `docs/adr/0021-capability-based-browser-support.md`
- 증상: 이 호스트에서 WebKit을 바로 실행하면 시스템 라이브러리가 없어 실패할 수 있다. WPE에서는 공연 정렬 대신 일반 재생 안내가 나온다.
- 원인: webkit-2370의 시스템 의존성을 sudo 없이 추출해 설치했으며 Linux WPE WebKit 27.2는 RTCRtpScriptTransform을 제공하지 않는다. iOS 18.7 Safari의 API 표면과 다르다.
- 피하는 법: WebKit 실행 전에 `source /home/jeek_lee/work/personal/loft/.superpowers/sdd/2026-11-06-m13-ios/webkit-env.sh` 후 `CHOKIDAR_USEPOLLING=true corepack pnpm e2e:webkit`를 실행한다. 일반 호스트에서는 프로젝트가 기본 비활성(`LOFT_E2E_WEBKIT=1`로 활성)이다. iPhone 에뮬레이션으로 실제 iPhone의 표준 변환·백그라운드 동작을 증명했다고 주장하지 않는다.

### KI-052: 작업실 소파는 카메라 쪽 등받이 뒤에서 위를 향해 앉는다

- 상태: Resolved (2026-11-06, M11b N2 Rework 3)
- 영역: art
- 근거 파일: `packages/art/src/loft_art/props/seating.py`, `maps/studio.tmj`, `packages/art/tests/test_seat_parts.py`, `apps/web/src/widgets/world-map/model/depth.test.ts`
- 증상: 원래 소파 아트에서 아래를 향한 얼굴이 보여 거꾸로 앉은 인상을 줬다.
- 원인: 소파 방향을 아래로 잘못 해석한 좌석·타일 메타데이터와 분리 마스크였다. 등받이는 카메라 쪽이다.
- 피하는 법: 두 소파 좌석과 타일 방향은 `up`으로 유지한다. 실제 `up-sit` 프레임을 확인한다. 원래 아트와 `seatY=48`(맵 y208)을 쓰고, 위 등받이는 먼 조각, 45행부터의 아래 등받이와 팔걸이는 가까운 조각으로 나눠 머리·어깨·상체·팔이 보이고 허리 아래가 가려지게 한다. 회색 사각형은 의도된 니트 담요다.

### KI-053: 문 사진 신고는 현재 사진만 보이고 관리자 내리기를 주인에게 알리지 않는다 (M12)

- 상태: Open (수용한 범위, R10·R11)
- 영역: moderation / studio
- 근거: `ReportSubject`·`ReportAdminService`, `StudioDoorService`, TD-035·036
- 증상: 주인이 신고 후 사진을 바꾸거나 지우면 신고 당시 사진을 볼 수 없다. 관리자는 현재 사진과 “신고 뒤 바뀜” 표시를 보며, 내리기는 현재 사진에 적용된다. 내린 사실·사유를 주인에게 따로 알리지 않고 주인의 재업로드도 기존 속도 제한 안에서 허용한다.
- 피하는 법: 관리자 검토 때 신고 버전과 현재 버전·사진을 확인한다. 증거 보관이나 제재 알림이 있다고 가정하지 않는다. 증거 보관·주인 알림은 TD-035·036 후속 작업이다.


### KI-054: 벽 부착 문을 night/vignette 위로 올리면 아바타를 가린다

- 상태: Resolved (2026-11-07, HF door)
- 영역: frontend / world-map
- 근거: `model/doors.ts`, `model/doors.test.ts`, `ui/engine.ts` (R-HF-DOOR-1·2)
- 증상: 꾸민 작업실 문 바로 앞에서 머리·상체가 문 뒤에 숨고 이름표만 보였다.
- 원인: 무색조 명판·사진을 위해 `DEPTH.vignette + 0.1`에 올린 문이 전체 `avatarDepth(y)` 밴드보다 앞에 그려졌다.
- 피하는 법: 문·사진·명판 배경·글자는 `DEPTH.wall`에서 최대 +0.5까지만 쓴다. 명판 표면을 제외한 night Graphics와 lamp 출력 clip/scissor로 승인된 RGB·INK와 실제 대비 4.5:1 이상을 유지한다. ADD lamp 이미지에 GeometryMask를 쓰면 Phaser 3.90 Canvas가 alpha·합성 모드를 덮어쓰므로 금지한다. 흰색 혼합은 additive lamp의 채널 clipping으로 8색이 회색처럼 수렴할 수 있으므로 쓰지 않는다. 벽 장식을 조명 밴드 위로 올려 색을 보존하지 않는다. 이름표·상호작용 안내의 기존 밴드만 유지한다.


### KI-055: StudioPlaylistPersistenceIT에서 PostgreSQL deadlock이 간헐적으로 발생한다 (M17 IT, M18 관측)

- 상태: Resolved (2026-11-16, PR #560) — [#548](https://github.com/JeekLee/loft/issues/548)
- 영역: backend / test
- 근거: `apps/server/runnable/server/src/test/java/com/jeeklee/loft/playback/application/service/StudioPlaylistPersistenceIT.java`, M18 진행 레저 `.superpowers/sdd/2026-11-11-m18-studio-designs/progress.md`의 R1 merge gate·Deadlock classification 기록.
- 증상: R1 merge gate에서 IT 340개 중 1개가 `playback_channel` 삭제 중 PostgreSQL deadlock으로 실패했다. R1은 playback 코드를 변경하지 않았다. `97c74ef8`의 깨끗한 detached 체크아웃에서 해당 IT만 순차·격리 실행한 유효 재검증은 3/3 통과했다(`main-playlistIT-{1,2,3}.log`). 그 전 두 실행 루프가 겹친 재시도는 유효한 격리 근거에서 제외한다.
- 원인: `PlaybackChannelRepositoryImpl.delete`(`PlaybackEngine.close`, 작업실 반납·회수)가 `playback_item` 행을 먼저 지우고 `playback_channel` 행을 나중에 지워, 채널 행을 먼저 잠그는(`lock` 의 `FOR UPDATE`) 뒤 아이템을 쓰는 변경(`lock` → `save`)과 잠금 순서가 거꾸로였다. 한 엔진 안에서는 채널별 slot 잠금이 둘을 직렬화하지만, 엔진이 둘이면 겹친다: IT 에서는 캐시된 Spring 컨텍스트마다 1초 스윕 엔진이 모든 업로드 참조를 재확인(`reconcileUploads`)하고, 이 IT 는 따로 엔진을 만든다. R1 당시 픽스처에는 `loft.uploads` 행이 없어 스윕이 아이템을 삭제된 업로드로 보고 같은 채널을 변경했고, 테스트 엔진의 `close` 와 교착했다(7ae71dd4 가 업로드 행을 넣어 트리거만 가렸다). 원래 실패 로그는 m18-r1 worktree 와 함께 사라졌다.
- 수정: `delete` 가 채널 행을 먼저 `FOR UPDATE` 로 잠근다(모든 쓰기: channel → item 한 순서). 삭제를 기다리던 `lock` 은 행이 사라졌으면 다시 만들지 않고 `PLY-010` 으로 실패한다. `PlaybackChannelLockOrderIT` 가 수정 전 같은 교착(`delete from loft.playback_channel` 중 `deadlock detected`)과 NPE 를 결정적으로 재현했다(TD1 U548).


### KI-056: settings-window의 legacy studio arrival 테스트가 전체 실행 중 한 번 실패했다 (M19)

- 상태: Resolved (2026-11-14, M21 G #509)
- 영역: frontend / test
- 근거: `apps/web/src/app/settings-window.test.tsx`(legacy studio arrival), [S1 전체 root 실패 로그](../.superpowers/sdd/2026-11-11-m19-studio-notices/S1-gate-root-run1.log), [G 보고서](../.superpowers/sdd/2026-11-13-m21-test-stability/G-report.md).
- 관측(M19): `settings-window.test.tsx`의 `legacy studio arrival replaces history, shows the hint once, and contains only calibration`이 전체 suite 부하가 있는 실행에서 `waitFor` 중 실패했다. 같은 S1 코드의 격리 실행은 3/3 통과했고, 같은 SHA의 root 재실행도 통과했다. untouched base에서 같은 실패를 재현한 증거는 없다.
- 원인: 테스트의 동기 조회다. `waitFor` 는 `router.state.location.search` 만 기다렸고, react-router 는 그 값을 React 가 새 `location.state`(`studioMoved`)로 다시 그리기 전에 바꾼다. 실패한 줄은 바로 뒤의 동기 `getByText(안내)` 였다(로그의 DOM 에 Perform 탭은 있고 안내는 아직 없다). 4 느린 코어(`taskset -c 10-13`)에서 파일 4개를 동시에 돌리면 router 대기 직후 안내가 아직 없는 경우가 20회 중 3회 재현됐다. 제품 문제는 아니다.
- 수정: 안내 표시는 `findByText`(M20 1420b961), 탭을 다시 고른 뒤의 안내 사라짐도 DOM 상태 대기로 바꿨다(M21 G). 같은 조건 20/20 통과.
- 피하는 법: 라우터 상태가 바뀐 뒤의 화면 검사는 동기 `getBy*`/`queryBy*` 대신 `findBy*`/`waitFor` 로 DOM 을 기다린다.

### KI-057: hermetic 전체 실행에서 지도 시작·프롬프트 실패가 간헐 관측됐다 (M19 T1)

- 상태: Resolved (2026-11-14, M21 X #491·H #490·A1–A5 #498–#502, 종료 기준 #517)
- 영역: frontend / hermetic e2e
- 근거: [T1 보고서](../.superpowers/sdd/2026-11-11-m19-studio-notices/T1-report.md), [M21 flake 표](../.superpowers/sdd/2026-11-13-m21-test-stability/INV-report.md) N1·F13·F14, [X 보고서](../.superpowers/sdd/2026-11-13-m21-test-stability/X-report.md), [H 보고서](../.superpowers/sdd/2026-11-13-m21-test-stability/H-report.md).
- 관측(M19): 전체 실행 두 번에서 서로 다른 한 건씩 실패했다. 휴대폰 regulars는 reload 뒤 컴퓨터를 열기 전 지도 프롬프트 대기 시간이 끝났고, desktop board approved는 창을 열기 전 지도 로드 오류를 보였다. 각 격리 재실행은 1/1 통과했다. 이후 T1의 필수 merge gate는 전체 hermetic을 포함해 통과했다. untouched base의 아래 KI-059 실패는 다른 시나리오이며 이 지도 실패의 base 재현 증거가 아니다.
- 원인: 둘이다. (1) N1: 호스트 veth 가 IPv6 link-local 주소를 얻고 거두면(다른 컨테이너·`e2e:live` 의 Postgres/LiveKit) Chromium 이 `ERR_NETWORK_CHANGED` 로 진행 중 요청을 끊어 지도 로드 오류(desktop board approved)가 난다. (2) 준비 대기: reload 뒤 첫 지도 대기 없이 기본 5초로 프롬프트를 기다렸다(휴대폰 regulars). M19 실행의 trace 는 남지 않아 두 건의 판정은 PLAUSIBLE(F14·F13)이고, 같은 증상을 M21 기준선에서 N1·준비 대기로 trace 했다(F15·F16·F19).
- 수정: 전체 hermetic 은 `--network none` 컨테이너 러너 `corepack pnpm e2e:hermetic` 로 돈다(X). 준비는 `e2e/support` 헬퍼(`gotoWorld`·`reloadWorld`·`waitForPrompt` 등)의 관찰 가능한 상태로 기다리고(H), 모든 spec 에 적용했다(A1–A5).
- 종료 기준(M21 #517, main `650dda30`): 기본 workers `e2e:hermetic` 3회 연속 325 passed / 0 failed / 5 skipped, 4 느린 코어(`--cpus 0-3`) 1회 325/0/5 로 지도 시작·프롬프트 실패가 없었다([runs.tsv](../.superpowers/sdd/2026-11-13-m21-test-stability/runs.tsv) `exit-h1`–`exit-h4`).

### KI-058: precise-mp3 정밀 측정이 병렬 hermetic 실행에서 한 번 한도를 넘었다 (M19 W2)

- 상태: Resolved (2026-11-14, M21 P1 #492)
- 영역: frontend / hermetic e2e / audio
- 근거: [W2 보고서](../.superpowers/sdd/2026-11-11-m19-studio-notices/W2-report.md), [P1 보고서](../.superpowers/sdd/2026-11-13-m21-test-stability/P1-report.md), M21 flake 표 F20.
- 관측(M19): 2-worker 전체 실행의 `precise-mp3.spec.ts:157`에서 절대 클릭 오차가 약 2.667ms로 ≤1ms 기준을 넘었다(257 passed / 13 skipped / 1 failed). 1-worker 격리 실행은 2/2 통과하고 측정 오차는 0ms였으며, 1-worker 전체 재실행도 258 passed / 13 skipped로 통과했다. untouched base에서 이 실패를 재현한 증거는 없다.
- 원인: 테스트 측정 artefact 다. CPU 경합에서 Chromium AudioWorklet 의 `currentFrame` 라벨이 k 블록 동안 멈췄다가 128(k+1) 프레임 뛴다. 스트림은 이어져 있는데 라벨로 잰 클릭 위치가 한 render quantum(128 프레임, 2.667ms @48kHz) 어긋나 보였다. 제품 정밀 경로는 맞다.
- 수정: 이어진 프레임 수로 재고(라벨은 단조·이어진 수 아래로 내려가지 않음을 검사, 실제로 떨어진 render quantum 은 따로 센다), sleep 은 오디오 시계·캡처 대기로 바꿨다. 기준(≤1ms)은 그대로다. 테스트만 바뀌었다.

### KI-059: untouched base의 SoundCloud 자연 다음 곡 hermetic 시나리오가 한 번 실패했다 (M19 기준선)

- 상태: Resolved (2026-11-14, M21 A4 #501)
- 영역: frontend / hermetic e2e / playback
- 근거: [untouched a5059eac 전체 실행](../.superpowers/sdd/2026-11-11-m19-studio-notices/base-hermetic-1.log), [A4 보고서](../.superpowers/sdd/2026-11-13-m21-test-stability/A4-report.md), M21 flake 표 F21.
- 관측(M19): 변경하지 않은 `a5059eac`에서 `playback-panel.spec.ts:150`의 `natural SoundCloud next: 2000 ms, D 400→400, preserves actual adapter output/container (R39)`가 `toHaveCount` 검증에서 한 번 실패했다. 전체 결과는 252 passed / 13 skipped / 1 failed다. 이 로그에는 해당 기준선 시나리오의 격리 재실행 결과가 없다.
- 원인: 테스트 준비 대기다. `goto` 뒤 첫 검증이 앱 부팅·스냅샷·재생 상태·SoundCloud 위젯 준비를 기본 5초로 기다렸고, 위젯이 재생을 시작하기 전에 시계를 넘겨 경계 위치가 어긋났다(4 느린 코어 3/40 재현).
- 수정: `gotoWorld` 뒤 위젯의 `playing` 상태(관찰 가능한 상태)를 기다린 다음 고정 시계를 `pauseFixedClock` 으로 넘긴다. 테스트만 바뀌었다.


### KI-060: Spotless 8.11의 오래된 spotless-clean 사본이 검사 실패를 만든다 (M20 R24)

- 상태: Open (upstream [diffplug/spotless#2992](https://github.com/diffplug/spotless/issues/2992))
- 영역: backend / build
- 증상: rebase 뒤 오래된 `build/spotless-clean` 사본과 소스가 바이트 단위로 같아도 `spotlessJavaCheck`가 "0 lint error(s)"로 실패한다. `spotlessApply`는 이를 가려 원인을 놓치게 한다.
- 복구: 저장소 루트에서 `rm -rf apps/server/**/build/spotless-clean`로 오래된 사본만 지우고 검사를 다시 실행한다(중첩 모듈까지 포함하도록 Bash `globstar`를 켜거나 해당 디렉터리를 각각 지운다). R24에 따라 공용 빌드 로직에 우회 코드는 넣지 않는다.

### KI-061: hermetic 직렬 장시간 실행에서 첫 지도 준비가 5초를 넘는다 (M20 R25)

- 상태: Resolved (2026-11-14, M21 #509·#517, TD-039)
- 영역: frontend / hermetic e2e
- 증상(M20): 약 8분 직렬 전체 실행 후반부에 첫 지도·초기 프롬프트의 기본 5초 대기가 실패했다. M20 은 R25 flake 경로(≤2 실패 → 격리 `--repeat-each=3`)와 `--workers=1` 로 게이트를 막았다.
- 원인(M21): (1) N1 호스트 네트워크 변경(`ERR_NETWORK_CHANGED`, 위 KI-057) → 컨테이너 러너(X). (2) 준비 전에 동작하는 spec → `e2e/support` 공용 헬퍼(H, A1–A5). (3) 첫 부팅 예산: 4 느린 코어에서 n=160 부팅을 재서(max 9.4초) `FIRST_BOOT_MS` = 15초 하나로 정했다(H). 나머지 원인은 [M21 flake 표](../.superpowers/sdd/2026-11-13-m21-test-stability/INV-report.md)의 행마다 적었다.
- 종료 기준(M21 #517, main `650dda30`): 아래 게이트대로 기본 workers `e2e:hermetic` 3회 연속 325/0/5(7.7–9.7분)와 4 느린 코어 1회 325/0/5(24.1분), 전체 `e2e:live` 2회 연속 62/0/2(skip 둘은 opt-in `perform-load.spec.ts`)가 green 이었다([runs.tsv](../.superpowers/sdd/2026-11-13-m21-test-stability/runs.tsv) `exit-*`, TD-039).
- 게이트(M21, R25 경로 폐지):
  - 단위마다 root(`lint`·`typecheck`·`test`·`build`)와 전체 hermetic 을 **기본 workers**(`playwright.config.ts` 의 2)로 `corepack pnpm e2e:hermetic`(컨테이너 러너, `--network none`)에서 돌린다. 라이브에 영향이 있는 단위는 전체 `corepack pnpm e2e:live` 도, 서버를 바꾸면 `./gradlew build integrationTest` 도 돈다.
  - 빨간 실행은 진단한다. 실패한 spec 만 격리해 다시 돌려 통과시키는 것은 근거가 아니다.
  - 새 실패는 그 마일스톤 원장의 flake 표(M21 은 `INV-report.md`)에 행과 근본 원인을 남긴다. 이미 표에 있고 아직 merge 하지 않은 다른 단위 몫의 실패만 그 행을 가리켜 기록하고 그 단위의 실패로 따지지 않는다(M21 T2).
  - retries, timeout 증가, flake 경로는 없다(`playwright.config.ts` `retries: 0`).
- 피하는 법: `.claude/skills/loft-frontend/SKILL.md` "flaky 하지 않은 spec 쓰는 법".

### KI-062: Tomcat 10.1.55 은 keep-alive 연결의 100번째 요청으로 온 WebSocket upgrade 에 `Connection` 헤더를 둘 보낸다 (M21 R)

- 상태: Resolved (2026-11-14, M21 R #495, a5df7df5)
- 영역: backend / realtime
- 근거: `apps/server/runnable/server/src/main/resources/application.yml`(`server.tomcat.max-keep-alive-requests: -1`), `WebSocketUpgradeKeepAliveIT`, [R 보고서](../.superpowers/sdd/2026-11-13-m21-test-stability/R-report.md), 라이브 flake L8(`studio.spec.ts` 정원: 유예 안 재입장 봇이 15초 안에 Snapshot 을 못 받음).
- 증상: 연결을 재사용하는 클라이언트(Node undici WebSocket, 라이브 e2e 봇)가 keep-alive 연결의 100번째 요청으로 upgrade 를 보내면 Tomcat 이 `101` 에 `Connection: upgrade` 와 `Connection: close` 를 함께 보낸다. undici 는 이 핸드셰이크를 거절해(1006) 소켓이 열리지 않는다.
- 원인: Tomcat 의 연결당 요청 상한(기본 100)에 걸린 마지막 요청에 `Connection: close` 를 붙이는 처리가 upgrade 응답에도 적용된다.
- 수정: 연결당 요청 상한을 없앴다(`-1`). keep-alive·연결 timeout 과 `maxConnections` 는 그대로 연결을 묶는다. 운영은 영향이 없었다: nginx 가 요청마다 새 upstream 연결을 열고(upstream keepalive 없음) Tomcat 은 공개되지 않는다.
- 다시 볼 때: Spring Boot·Tomcat 을 올릴 때 `WebSocketUpgradeKeepAliveIT` 가 지키는지 보고, Tomcat 이 upgrade 응답에서 `Connection: close` 를 빼면 상한(-1)을 되돌릴지 판단한다. nginx 에 upstream keepalive 를 켤 때도 이 항목을 본다.

### KI-063: Chromium 의 AudioDecoder 는 소유 스레드 이벤트 루프에 묶인다 (M21 P3)

- 상태: Resolved (2026-11-14, M21 P3 #511)
- 영역: frontend / perform 오디오
- 근거: ADR-0017 "보정: 연속 디코더는 워커에서", `apps/web/src/shared/lib/webcodecs/audio-decoder.ts`, `e2e/perform-decoder-load.spec.ts`, [P3 보고서](../.superpowers/sdd/2026-11-13-m21-test-stability/P3-report.md), 라이브 flake L9(`perform.spec.ts:35` encoded-streams 를 느린 4코어에서 돌리면 `receiver: null`).
- 증상: 메인 스레드가 바쁘면(작업 큐 한 바퀴가 패킷 길이 Opus 20ms·mp3 26ms 를 넘음) 메인 스레드 `AudioDecoder` 의 `decodeQueueSize` 가 계속 늘어난다. 청중 링은 늦은 목소리를 버리다가 `PRF-decode: backlog` 로 꺼지고, 정밀 mp3 반주는 예약 여유가 0 이 되어 몇 초씩 조용해진다.
- 원인: Chromium 의 오디오 디코더는 디코드 요청을 하나씩만 진행하고, 패킷마다 소유 스레드의 이벤트 루프 한 바퀴가 필요하다. CPU 사용량 문제가 아니라 큐 깊이 문제다. 긴 작업 사이에 쉬는 틈이 있으면 재현되지 않는다.
- 수정: 연속 디코더(링 Opus, 정밀 mp3)를 전용 워커에서 돌린다. 워커에 `AudioDecoder` 가 없으면 메인 스레드로 대체하되 `audio_decoder_main_thread`(이유 포함)로 기록하고, 디코더 스레드를 진단(`decoderThread`)에 보인다. 라이브 perform 측정이 `worker` 를 확인한다.
- 다시 볼 때: 새 연속 `AudioDecoder`/`VideoDecoder` 를 메인 스레드에 두지 않는다. 짧은 일회성 디코드(공연자 잠금 보정, 코덱 지연 측정)만 예외다. 이 이벤트는 서버로 보내지 않는다. 클라이언트 이벤트(`__LOFT_E2E__.events`, 개발 콘솔)와 진단(링 통계 `decoderThread`, `__loftPlayback.decoderThread()`)에만 남는다. 거기에 `audio_decoder_main_thread` 가 보이면 워커 자산·CSP(`worker-src`)부터 본다. 운영 이미지에서는 `check-production-bundle` 의 워커 자산 검사와 라이브 perform 측정의 스레드 검사가 막는다.

### KI-064: 라이브 perform 의 Firefox 청중은 테스트 환경에서만 CPU 를 조정해 돌고, 원인 미확정 간헐 실패 L11(ICE 실패)이 열려 있다 (M21 L, L2; F2 정지는 KI-066 으로 해결)

- 상태: Open (L1 은 해결, F2 는 원인을 찾아 해결(2026-11-17, M22 FX4 #577, KI-066), L11 은 계측해 두고 재발 때 판단한다. M21 T16·T18·T24·T25)
- 영역: frontend / 라이브 e2e(`apps/web/e2e/live/perform.spec.ts:35` script-transform 두 경우)
- 근거: `apps/web/e2e/live/README.md`("Defaults", "When a test fails"), `apps/web/e2e/live/support/{live-env,diagnostics}.ts`, [L 보고서](../.superpowers/sdd/2026-11-13-m21-test-stability/L-report.md), [L2 보고서](../.superpowers/sdd/2026-11-13-m21-test-stability/L2-report.md), 원장 flake 표 L1·L11.
- L1 (해결, T16): 이 호스트(GB10, 다른 작업과 나눠 쓰는 통합 메모리)에서 GPU 메모리가 모자라면 GPU 를 쓰는 Firefox 가 테스트 도중 죽었다(두 실패 모두 `journalctl` 에 NVRM `NV_ERR_NO_MEMORY`). 그래서 perform.spec 이 직접 띄우는 Firefox 는 Mesa llvmpipe(`SOFTWARE_GL_ENV`, GPU 컨텍스트 없음, Chromium 의 SwiftShader 와 같은 소프트웨어 GL)로 돈다. llvmpipe 는 GPU 보다 CPU 를 약 2.6배 써서 테스트 환경에서만 `LP_NUM_THREADS=2` 와 `layout.frame_rate=30` 으로 줄였다(평균/p95 253/401 % → 144/220 %, GPU 96/183 %). perform 오디오 경로(AudioWorklet, script transform, WebCodecs)는 rAF 에 묶이지 않아 판정 대상은 그대로다. 운영 사용자 브라우저와는 상관없다.
- F2 (해결, T18 → M22 FX4): Firefox 청중 페이지의 메인 스레드가 영영 응답하지 않아 "plays <id>" 대기가 끝났다(M18 LAUNCH-2, M21 L 게이트 한 번, M22 FX3 게이트 F5). 원인: 첫 perform 곡 시작 때 SongAnchor 가 처음 부른 `getOutputTimestamp()` 가 Firefox 오디오 교착(KI-066)을 일으켰다. 수정: Firefox 는 출력 지연을 읽지 않는다(ADR-0017 2026-11-17 보정). `watchResponsiveness` 의 표본은 이제 스레드별 `wchan`·syscall 과 프로세스별 메인 스레드도 남기고, `LOFT_E2E_FIREFOX_PTRACER` 를 주면 6초 무응답 때 모든 Firefox 프로세스의 네이티브 스택(`gdb`)을 남긴다(`apps/web/e2e/live/README.md`).
- L11 (열림, T24·T25): Firefox 청중이 `WebRTC: ICE failed, add a TURN server` 를 두 번 남기고 LiveKit 이 전체 재연결(`leave-reconnect`, ICE restart, "Received leave request while trying to (re)connect")을 해서 목소리 박자 몇 개(약 1.5초)를 잃었다. 빈도는 Firefox 청중 실행 약 59번에 1번이다(P3 8번 중 1번, L2 51번 중 0번: 부하 없음·20개 바쁜 루프·STUN 차단 모두 재현 안 됨). CPU 부족, STUN 도달성, mDNS, docker 포트 매핑, N1, 정지 표본기는 실험이나 기록으로 배제했다. Firefox 는 LAN 주소(`192.168.21.62`)에서 LiveKit 의 유일한 후보 `127.0.0.1:<udp>` 로 가는 쌍 하나만 쓴다.
- 볼 것: 재발하면 실행 출력의 `ICE failed …` 줄과 그 테스트의 `live-failure-diagnostics.json`(통과해도 남는다)을 본다. `page: <label> ICE trace`(연결마다 후보·상태 변화별 candidate-pair `getStats`·1초 표본)와 `node: LiveKit log since test start`(debug, 키·시크릿 가림)로 어느 쪽이 어느 쌍을 먼저 잃었는지 가린다. 증거 없이 `force_interface` 같은 추측성 수정은 하지 않는다(T25). 라이브 e2e 의 LiveKit 은 공개 STUN 대신 실행마다 띄우는 루프백 STUN 만 클라이언트에 준다(T25, 외부 의존 제거이며 L11 의 수정은 아니다).

### KI-065: 커밋 결과가 모호한 실패 뒤 `discard` 가 커밋된 업로드 행이 가리키는 객체를 지울 수 있다 (TD1 이전부터)

- 상태: Open — [#564](https://github.com/JeekLee/loft/issues/564)
- 영역: backend
- 근거 파일: `apps/server/contexts/upload/upload-app/src/main/java/com/jeeklee/loft/upload/application/service/UploadService.java`(`discard`), U539 리뷰 M5.
- 증상: 행 트랜잭션의 커밋이 DB 에서는 성공했는데 응답이 끊겨 예외로 보이면, 업로드는 실패로 처리돼 방금 저장한 객체를 지운다. 행은 남고 그 객체는 없다(재생·커버 읽기 실패).
- 원인: 커밋 예외가 "커밋 안 됨"인지 "결과 모름"인지 구분하지 않고 실패한 업로드로 정리한다. 의도 저널(TD-024)도 이 경우를 막지 않는다.
- 피하는 법: 업로드 실패 정리를 바꿀 때 바로 지우지 말고 대기열에 넣는다. 대기열 스위퍼의 `inUse()` 검사가 살아 있는 행이 가리키는 키를 지키므로, 모호한 실패에서는 대기열 경로가 안전하다.

### KI-066: Linux Firefox 는 그래프마다 첫 AudioContext 출력 지연 읽기에서 탭이 영영 멈출 수 있다 (cubeb-pulse, AudioIPC) (M22 FX4)

- 상태: Resolved (2026-11-17, M22 FX4 #577) — [#582](https://github.com/JeekLee/loft/issues/582). 앱은 Firefox 에서 출력 지연을 읽지 않는다. Firefox 쪽 교착은 남아 있으니 아래 "피하는 법"을 지킨다.
- 영역: frontend / perform 오디오
- 근거 파일: `apps/web/src/shared/lib/audio/output-clock.ts`(`canReadOutputLatency`, `outputClock`), `apps/web/src/features/playback-player/lib/precise-mp3-player.ts`(SongAnchor 를 `outputClock` 으로 만듦), `apps/web/src/features/perform-calibration/model/storage.ts`(`estimateLatency`), ADR-0017 "보정: Firefox 는 출력 지연을 읽지 않는다", 라이브 단언 `apps/web/e2e/live/perform.spec.ts`(`outputLatencyReads`), [FX4 보고서](../.superpowers/sdd/2026-11-16-m22-messages/FX4-report.md).
- 증상: perform 곡이 시작되는 순간 Firefox 탭의 메인 스레드가 돌아오지 않는다. 페이지는 아무것도 그리지 않고 응답하지 않으며 브라우저 닫기도 시간을 넘긴다. 서버 프레임은 제때 왔다. 라이브 e2e 의 "plays <id>" 대기 실패(KI-064 F2, M22 F5)가 이것이었다. 실제 Linux Firefox 사용자(PulseAudio·PipeWire-pulse)도 같은 방식으로 멈출 수 있었다.
- 원인: Firefox 의 교착이다. 콘텐츠 메인 스레드의 `getOutputTimestamp()`/`outputLatency` 는 `MediaTrackGraphImpl::AudioOutputLatency` 에서 그래프 모니터를 쥔 채 AudioIPC 로 `cubeb_stream_get_latency` 를 동기로 묻는다. 부모 프로세스의 AudioIPC 서버 스레드는 PulseAudio 메인루프 잠금을 기다리는데, 메인루프 스레드는 이 그래프의 쓰기 콜백 안에서 콘텐츠의 데이터 콜백을 기다린다. 데이터 콜백은 GraphRunner 를, GraphRunner 는 그래프 모니터를 기다린다. 네이티브 스택(gdb, 5개 스레드)과 중단점으로 확인했다. Firefox 는 그래프(창 + 샘플레이트)마다 0 이 아닌 첫 값을 캐시하므로 위험한 읽기는 그래프마다 한 번이다. 앱에서는 첫 perform 곡 시작의 SongAnchor 생성이었고, 같은 순간 keep-alive `<audio>` 가 출력 스트림을 열어 창이 넓어졌다. 부하가 높을수록 잦다(재현: perform.spec 반복 80번 중 1번, 단독 페이지 새 그래프 600번 중 1번). 오디오 드라이버가 돌기 전에는 0 을 돌려주고 캐시하지 않으므로 JS 에서 안전한 때는 없다.
- 피하는 법: Firefox(`canReadOutputLatency()` 가 false)에서 `AudioContext.outputLatency` 와 `getOutputTimestamp()` 를 읽지 않는다. 출력 시계가 필요하면 `outputClock(context, performanceNow)` 를 쓴다. 읽는 때를 옮기는 것(미리 읽기)은 고침이 아니다. 라이브 perform.spec 이 Firefox 페이지의 읽기 수 0 을 단언한다. 다시 멈춤이 보이면 `LOFT_E2E_FIREFOX_PTRACER` 로 네이티브 스택을 받는다(`apps/web/e2e/live/README.md`). Firefox 가 지연 조회를 그래프 모니터 밖이나 비동기로 바꾸면 ADR-0017 보정을 되돌릴지 본다.

### KI-067: 느린 CPU 에서 Chromium perform 청중의 목소리가 곡 시작 몇 초 동안 끊긴다 (M22 FX5)

- 상태: Open — [#584](https://github.com/JeekLee/loft/issues/584)
- 영역: frontend / perform 오디오
- 근거 파일: `apps/web/src/features/perform-voice/lib/receiver.ts`, `apps/web/src/features/perform-voice/lib/ring-worklet.js`, 라이브 `apps/web/e2e/live/perform.spec.ts:35`, [FX5 보고서](../.superpowers/sdd/2026-11-16-m22-messages/FX5-report.md)와 `FX5-evidence/fixed-vs-base.md`.
- 증상: 4 느린 코어(`taskset -c 10-13`, heavy → slow4)에서 perform.spec ×20 을 돌리면 손대지 않은 `aef21a0f` 에서 160건 중 12건, Chromium 청중이 곡 시작 무렵 목소리 박자 여러 개를 잃는다. 청중은 `perform_align_starved` 를 남기고 몇 초(예: 6.72 s, 3.98 s) 뒤에 돌아오거나 끝까지 돌아오지 않는다. 같은 실행에서 반주 클릭이 하나 사라지는 경우도 160건 중 1–2건 있다. 기본 CPU 의 전체 `e2e:live` 게이트는 통과한다.
- 원인: 확정되지 않았다. 청크는 제때 왔고(늦거나 버린 청크 0, 여유 약 375 ms) 디코더 워커도 건강했으므로 청중 쪽 소유권·정렬 단계(100 ms 연속성, 500 ms 복구 정책)를 의심한다.
- 피하는 법: perform 청중의 소유권·복구 정책을 바꿀 때 이 조건의 ×20 비교(고친 쪽 대 손대지 않은 기준)를 증거로 남긴다. 이 실패를 다른 단위의 회귀로 판단하기 전에 같은 조건의 기준 실행과 비교한다.

### KI-068: rebase 뒤 오래된 vitest 모듈 캐시와 protocol 생성물이 테스트 수집을 깬다 (M22 F2)

- 상태: Open — [#588](https://github.com/JeekLee/loft/issues/588)
- 영역: frontend / 빌드
- 근거 파일: `packages/protocol/package.json`(`generate`), git 이 무시하는 `packages/protocol/gen/`, `node_modules/.vitest-cache`, M22 원장 flake 표 F2, LAUNCH 보고서.
- 증상: `.proto` 나 테스트 파일이 바뀐 rebase 뒤 루트 `pnpm test` 가 `packages/protocol` 에서 "Cannot read properties of undefined (reading 'config')" 나 "Vitest failed to find the current suite" 로 실패한다. 코드와 상관없이 같은 HEAD 에서 되풀이된다.
- 원인: git 이 무시하는 생성물 `packages/protocol/gen` 과 vitest 의 파일 시스템 모듈 캐시가 바뀐 소스를 따라가지 않는다.
- 피하는 법: rebase 뒤 테스트 전에 `rm -rf packages/protocol/gen node_modules/.vitest-cache` 후 `corepack pnpm --filter @loft/protocol run generate` 를 돈다(M22 게이트가 매번 한다).


### KI-069: Playback API IT 의 audience mock 스텁이 재생 스케줄러와 경합한다 (M23 FIX)

- 상태: Resolved (2026-11-19, M23 FIX round 3) — [#622](https://github.com/JeekLee/loft/issues/622). 테스트만 바뀌었으며 재생 제품 코드는 그대로다.
- 영역: backend / integration tests
- 근거 파일: `apps/server/runnable/server/src/test/java/com/jeeklee/loft/support/PlaybackAudienceTestConfig.java`, `PlaybackApiIT`, `StudioPlaylistApiIT`, `SoundCloudResolveIT`, `LibraryApiIT`, [FIX 보고서](../.superpowers/sdd/2026-11-19-m23-events/FIX-report.md) "Fix round 3".
- 증상: 드물게 `PlaybackApiIT.soundCloudQueueAndHallContract` 의 큐 POST 가 201 대신 403 PLY-005 를 받는다. 같은 mock 을 다시 스텁하던 나머지 세 IT 에도 같은 위험이 있었다.
- 원인: Mockito 는 mock 마다 스텁 대기 중인 호출을 저장한다. `when(audience.isInside(...))` 과 `thenReturn(true)` 사이에 기존 `PlaybackEngine.sweep()` 스케줄러가 같은 mock 의 `isOccupied` 를 읽으면 true 가 `isOccupied` 에 붙고 `isInside` 는 false 로 남는다. 두 메서드가 모두 boolean 이라 타입 오류 없이 진행된다. 손대지 않은 d7c3941f 의 원래 HTTP 테스트에 이 순서를 강제해 같은 403 과 `ACTUAL AUDIENCE STUBS: [isOccupied]` 를 재현했다.
- 수정: 네 IT 에 공통 `@TestConfiguration` 의 `@Primary` audience fake 를 주입한다. 컨텍스트 시작부터 fake 의 독립된 volatile inside/occupied 값을 읽으며, 테스트는 Mockito 스텁 대신 그 값을 직접 바꾸고 `BeforeEach` / `AfterEach` 에 초기화한다. 실제 재생 스케줄러는 계속 돈다. 권한 변경 사이에 occupancy 읽기를 강제하는 영구 HTTP 회귀 테스트와 외부 제어 진단이 기존 큐 201 단언을 그대로 지킨다.
- 피하는 법: 독립적으로 도는 스케줄러가 읽는 mock 을 런타임에 다시 스텁하지 않는다. 단순히 `when` 을 `doReturn` 으로 바꾸어도 호출 선택과 답 등록의 공유 상태를 없앴다는 증거가 되지 않는다. 스레드 안전한 제어용 fake 또는 스케줄러 시작 전 고정된 답을 쓴다.
