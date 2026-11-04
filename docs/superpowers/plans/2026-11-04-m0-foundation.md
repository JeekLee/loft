# M0 기반 공사 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Loft 모노레포의 뼈대를 세운다. 규칙(스킬, ADR), 백엔드 4모듈과 품질 도구, 공통 예외, Protobuf 프로토콜, WebSocket 핑/퐁과 시계 오프셋, 프론트 FSD 골격과 린트 경계, 로컬 개발 환경, CI까지 끝에서 끝으로 동작하는 "걸어다니는 뼈대"를 만든다.

**Architecture:** pnpm 워크스페이스 모노레포. `apps/server` 는 Gradle 멀티모듈(`loft-domain` ← `loft-app` ← `loft-api`, `loft-infra` 는 `loft-app` 포트 구현)인 Spring Boot 모듈러 모놀리스. `packages/protocol` 의 `.proto` 하나에서 Java 와 TS 코드를 생성한다. `apps/web` 은 Vite + React SPA, FSD 레이어를 ESLint 로 강제한다. 브라우저는 `/ws` 에 바이너리 WebSocket 으로 붙어 Ping/Pong 으로 서버 시계 오프셋을 추정한다.

**Tech Stack:** Java 21, Spring Boot 3.5.x, Gradle (Kotlin DSL) + buildSrc, Spotless(palantir-java-format), Error Prone + NullAway, ArchUnit, JUnit 5, Testcontainers(PostgreSQL), Flyway, PostgreSQL 17, protobuf-java + com.google.protobuf Gradle 플러그인, buf + `@bufbuild/protobuf`(protoc-gen-es), Node 24 LTS, pnpm 10, TypeScript 5.x strict, React 19, Vite, Tailwind CSS 3.4, i18next, Zustand, TanStack Query 5, Vitest, Playwright, ESLint 9 flat config + `eslint-plugin-boundaries` + `eslint-plugin-tailwindcss` + `eslint-plugin-i18next`, husky + lint-staged + commitlint, LiveKit server(dev 모드, compose 에만 띄움).

**Spec:** `docs/superpowers/specs/2026-11-04-loft-design.md` (특히 §10, §14). 로드맵: `docs/superpowers/plans/2026-11-04-loft-roadmap.md`.

## Global Constraints

- 표기한 메이저 버전 안에서 구현 시점의 최신 안정 패치를 쓰고, 백엔드는 `apps/server/gradle/libs.versions.toml`, 프론트는 각 `package.json` 에만 버전을 적는다. 모듈 `build.gradle.kts` 에 버전 하드코딩 금지.
- Java 패키지 루트 `dev.jeeklee.loft`, Gradle group `dev.jeeklee.loft`.
- 레이어 방향: `loft-api → loft-app → loft-domain`, `loft-infra → loft-app, loft-domain`, `loft-api → loft-infra` 는 `runtimeOnly` 만. 역방향 import 는 컴파일되면 안 된다.
- `loft-domain` 허용 의존성: JDK, Lombok, `spring-context`(도메인 서비스 `@Service` 전용). `spring-boot*`, `spring-web*`, `spring-data-*`, `jakarta.persistence`, `com.fasterxml.jackson.*` 금지.
- `loft-app` 허용: `loft-domain`, `spring-context`, `spring-tx`, Lombok. 웹, JPA, 데이터 금지.
- 도메인 모델에 Spring/JPA/Jackson 어노테이션 금지. enum 은 `EnumType.STRING` 으로만 저장.
- 에러 코드 형식 `<BC 3글자>-<3자리>` (예: `STU-001`). 공통은 `COM-`.
- 에러 응답 본문 `{"code": string, "message": string, "timestamp": ISO-8601 string}`. 4xx 는 `warn`, 5xx 만 `error` 로그. 5xx 응답 메시지는 일반 문구, 스택트레이스 노출 금지.
- 모든 시간은 주입한 `java.time.Clock`(백엔드) / 주입한 `now: () => number`(프론트)로 다룬다.
- ID 는 JSON 에서 문자열.
- WebSocket: 경로 `/ws`, 바이너리 프레임, `loft.v1.ClientMessage` / `loft.v1.ServerMessage`. 직접 응답(Pong, Error)은 `seq = 0`, 브로드캐스트 이벤트는 `seq ≥ 1`.
- 프론트: `import.meta.env` 직접 접근 금지(`shared/config/client-env.ts` 경유), Tailwind 임의값 금지, JSX 문자열 리터럴 금지(i18n 키), 색·간격·글꼴·반경은 `shared/ui/tokens` 에서만.
- 커밋은 Conventional Commits. 모든 작업은 worktree → PR → rebase merge (CLAUDE.md 작업 흐름).
- 비밀값 커밋 금지. `infra/.env` 는 gitignore, `infra/.env.example` 에 자리표시자.

## Review Focus

1. 서버가 깨진 바이너리 프레임이나 텍스트 프레임을 받으면: 연결을 끊지 않고 `Error{code="COM-400"}` 를 `seq=0` 으로 응답한다 → Task 8 에 테스트.
2. 클라이언트가 디코딩할 수 없거나 알 수 없는 `ServerMessage` 를 받으면: 예외로 앱이 죽지 않고 `recordClientEvent("message_decode_failed")` 후 무시한다 → Task 10 에 테스트.
3. 탭이 잠들었다 깨어나 시계 샘플 RTT 가 음수이거나 5000ms 초과면: 그 샘플은 오프셋 추정에서 버린다 → Task 10 에 테스트.
4. 컨트롤러에서 예상 못 한 `RuntimeException` 이 나면: 500, `code="COM-500"`, 일반 메시지, 스택트레이스 없음 → Task 4 에 테스트.
5. 재연결이 반복되면: 지연은 지수 증가하되 30초 상한, 연결에 성공하면 시도 횟수가 0 으로 돌아간다 → Task 10 에 테스트.

## 병렬 실행

오케스트레이터(메인 세션)는 코드를 쓰지 않는다. 작업(또는 하위 작업)마다 **별도 worktree + 브랜치**에서 구현 서브에이전트를 띄우고, 끝나면 리뷰 서브에이전트가 검토한 뒤 오케스트레이터가 PR 을 rebase merge 한다. 같은 웨이브의 단위는 동시에 띄우고, 리뷰도 동시에 돌린다.

**작업 내부 분할** — 파일이 겹치지 않는 지점에서 나눴다. 각 하위 작업의 파일과 단계는 해당 Task 절의 "분할" 줄에 적혀 있다.

| 단위 | 내용 | 선행 |
|---|---|---|
| T1 | 모노레포, 커밋 규칙 | 없음 |
| T2a | 스킬 `loft-backend`, `loft-realtime` | T1 |
| T2b | 스킬 `loft-frontend`, `loft-infra`, `loft-art` + `CLAUDE.md` | T1 |
| T2c | ADR 7개 + `docs/{KNOWN_ISSUES,TECH_DEBT,CONTEXT_MAP,NAMING}.md` | T1 |
| T3 | 백엔드 Gradle 모듈, 품질 도구 | T1 |
| T7a | `.proto` 파일, buf 설정, TS 생성과 TS 왕복 테스트 | T1 |
| T9a | Vite·TS·Vitest·Playwright 기반, `app` 셸, `client-env` | T1 |
| T11a | `infra/compose.dev.yml`, `infra/.env.example`, `infra/livekit.dev.yaml` | T1 |
| T5 | 부팅, Clock, Flyway, 통합 테스트 하네스 | T3 |
| T7b | `loft-api` protobuf Gradle 연결, Java 왕복 테스트 | T3, T7a |
| T9b | ESLint 설정 + 린트 경계 테스트(위반 6종) | T9a |
| T9c | 토큰, Tailwind, i18n, 홈 페이지, e2e `home.spec.ts` | T9a |
| T10a | `clock.ts`, `backoff.ts`, `telemetry` (순수 함수와 테스트) | T9a |
| T4 | 공통 예외, 에러 응답 | T5 |
| T6 | ArchUnit 규칙 | T5, T2c |
| T10b | 소켓 클라이언트, 연결 store, 연결 표시 위젯 | T7a, T9c, T10a |
| T11b | 루트 `dev`/`dev:infra` 스크립트, README, 라이브 e2e | T5, T9a, T11a |
| T8 | WebSocket 엔드포인트 | T4, T5, T7b |
| T12 | CI | 전부 |
| T13 | 스킬·`CLAUDE.md` 의 명령·경로를 실제 값으로 동기화 | T12 |

**웨이브**

```
W0: T1
W1: T2a ∥ T2b ∥ T2c ∥ T3 ∥ T7a ∥ T9a ∥ T11a      (7개)
W2: T5 ∥ T7b ∥ T9b ∥ T9c ∥ T10a                    (5개)
W3: T4 ∥ T6 ∥ T10b ∥ T11b                          (4개)
W4: T8
W5: T12
W6: T13
```

임계 경로: T1 → T3 → T5 → T4 → T8 → T12 → T13. 웨이브 안에서 선행 단위가 일찍 merge 되면 다음 웨이브 단위는 웨이브 전체를 기다리지 않고 바로 띄운다(예: T9a 가 merge 되면 T9b·T9c·T10a 즉시 시작).

**충돌 규칙**
- 여러 단위가 건드리는 파일: 루트 `package.json`, `pnpm-lock.yaml`, `.gitignore`, `apps/web/package.json`, `apps/server/gradle/libs.versions.toml`, `apps/server/loft-api/build.gradle.kts`. 구현자는 PR 직전에 `origin/main` 위로 rebase 하고, 충돌은 **자기 단위의 변경만 얹는 방식**으로 푼다(남의 줄을 지우지 않는다). lockfile 충돌은 `pnpm install` 로 재생성한다.
- T2a·T2b·T2c 는 같은 설계 문서 절을 옮기므로, 용어는 설계 문서 표기를 그대로 쓰고 서로의 파일을 수정하지 않는다. 서로 참조는 경로로만 한다(예: 스킬이 `docs/CONTEXT_MAP.md` 를 가리킴).
- 오케스트레이터는 같은 웨이브 안에서 **표의 위쪽 단위부터** merge 하고, 다음 PR 은 merge 직전에 다시 rebase 시킨다.
- 완료 기준은 그 단위의 검증 단계가 로컬에서 PASS 하는 것이다. CI 는 T12 이후부터 merge 조건이 된다.

---

## File Structure

```
loft/
  package.json  pnpm-workspace.yaml  .npmrc  .editorconfig  .nvmrc
  commitlint.config.js  .husky/{pre-commit,commit-msg,pre-push}
  CLAUDE.md
  .claude/skills/loft-{backend,realtime,frontend,infra,art}/SKILL.md
  docs/adr/0001…0007-*.md
  docs/{KNOWN_ISSUES,TECH_DEBT,CONTEXT_MAP,NAMING}.md
  apps/server/
    settings.gradle.kts  build.gradle.kts  gradle/libs.versions.toml  gradlew*
    buildSrc/src/main/kotlin/loft.{java-conventions,domain,app,api,infra}.gradle.kts
    loft-domain/src/main/java/dev/jeeklee/loft/shared/exception/*.java
    loft-app/src/main/java/dev/jeeklee/loft/…
    loft-api/src/main/java/dev/jeeklee/loft/api/{LoftApplication,config/ClockConfig,error/GlobalExceptionHandler,realtime/*}.java
    loft-api/src/main/resources/application.yml
    loft-api/src/test/java/dev/jeeklee/loft/{architecture/*,support/*,…}
    loft-infra/src/main/resources/db/migration/V1__baseline.sql
  packages/protocol/
    proto/loft/v1/{client,server,common}.proto  buf.yaml  buf.gen.yaml  package.json
  apps/web/
    package.json  vite.config.ts  tsconfig*.json  eslint.config.js  tailwind.config.ts  playwright.config.ts
    src/app/…  src/pages/home/…  src/widgets/connection-indicator/…
    src/entities/connection/…  src/shared/{api/realtime,config,lib/telemetry,lib/i18n,ui/tokens}/…
  infra/compose.dev.yml  infra/.env.example  infra/livekit.dev.yaml
  .github/workflows/ci.yml
```

---

### Task 1: 모노레포 뼈대와 커밋 규칙

**Files:**
- Create: `package.json`, `pnpm-workspace.yaml`(`apps/web`, `packages/*`), `.npmrc`, `.editorconfig`, `.nvmrc`(`24`), `commitlint.config.js`, `.husky/commit-msg`, `.husky/pre-commit`(lint-staged), `.husky/pre-push`(`pnpm -r typecheck && pnpm -r test`)
- Modify: `.gitignore`(추가: `.claude/worktrees/`, `apps/server/**/build/`, `apps/web/dist/`, `apps/web/test-results/`, `packages/protocol/gen/`, `infra/.env`)

**Interfaces:**
- Produces: 루트 스크립트 `pnpm lint`, `pnpm typecheck`, `pnpm test`, `pnpm build`(각각 `pnpm -r <script>`), `pnpm dev`(Task 11 에서 채움).

- [ ] **Step 1:** `pnpm install` 후 `echo "bad message" | pnpm exec commitlint` 실행. Expected: 실패(type-empty).
- [ ] **Step 2:** `echo "chore: init" | pnpm exec commitlint`. Expected: 통과.
- [ ] **Step 3:** Commit `chore: set up pnpm workspace and commit conventions`.

### Task 2: 규칙 스킬, CLAUDE.md, ADR, 문서 체계

**분할:** T2a = `loft-backend`, `loft-realtime` 스킬 / T2b = `loft-frontend`, `loft-infra`, `loft-art` 스킬 + `CLAUDE.md` / T2c = ADR 7개 + docs 4개. Step 1·2 검증은 각자 자기 파일에 대해 실행. 커밋 메시지는 `docs: add backend/realtime skills`, `docs: add frontend/infra/art skills and CLAUDE.md`, `docs: add ADRs and living docs`.

**Files:**
- Create: `CLAUDE.md`, `.claude/skills/loft-backend/SKILL.md`, `.claude/skills/loft-realtime/SKILL.md`, `.claude/skills/loft-frontend/SKILL.md`, `.claude/skills/loft-infra/SKILL.md`, `.claude/skills/loft-art/SKILL.md`
- Create: `docs/adr/0001-modular-monolith-layer-modules.md`, `0002-single-instance-in-memory-authority.md`, `0003-no-outbox-in-v1.md`, `0004-protobuf-websocket-protocol.md`, `0005-voice-only-self-hosted-livekit.md`, `0006-frontend-fsd-and-state-ownership.md`, `0007-pixel-art-generated-by-code.md`
- Create: `docs/KNOWN_ISSUES.md`, `docs/TECH_DEBT.md`, `docs/CONTEXT_MAP.md`, `docs/NAMING.md`

**Interfaces:**
- Produces: 이후 모든 작업이 로드하는 스킬 이름. 스킬 frontmatter 는 정확히 아래 `name` 을 쓴다.

내용 규칙:
- 각 SKILL.md 는 `---\nname: <이름>\ndescription: <언제 쓰는지 한 문장>\n---` 로 시작한다. 본문은 설계 문서 §14 의 해당 절을 **규칙 목록 + 각 규칙의 이유(`[출처]` 유지)** 로 옮기고, M0 에서 실제로 생긴 경로·명령(빌드, 테스트, 린트 명령, 패키지 루트)을 덧붙인다.
  - `loft-backend`: "Use when writing or reviewing Java/Spring code under apps/server" ← §14.3, §10.3
  - `loft-realtime`: "Use when touching WebSocket messages, packages/protocol, the world actor, event seq/snapshots, or clock/playback sync on either side" ← §14.4
  - `loft-frontend`: "Use when writing or reviewing code under apps/web" ← §14.5, §8
  - `loft-infra`: "Use when touching infra/, Docker, CI workflows, OCI, Cloudflare tunnel or LiveKit deployment" ← §14.6, §10.4, §10.5
  - `loft-art`: "Use when creating or changing pixel art, tilesets or maps" ← §9, §14.7
- `CLAUDE.md` 는 60줄 이하: 레포 지도, 설계·로드맵 경로, 작업 흐름(§14.2 그대로: worktree, PR, `gh pr merge --rebase`, `reset --hard` 금지), "작업 → 스킬" 표, "설계 문서에 없는 UI 변경은 먼저 묻는다".
- ADR 은 `Status / Context / Decision / Consequences` 형식. 0002 는 "서버 인스턴스 하나, 실시간 상태 메모리 권위, 확장은 월드(채널) 단위 분할", 0003 은 §14.4 의 아웃박스 미도입 이유와 재검토 조건, 0004 는 §14.4 프로토콜 규칙과 `seq=0` 직접 응답 규칙.
- `CONTEXT_MAP.md`: BC 8개(`identity, world, studio, playback, media, voice, moderation, admin`)와 허용 의존 방향 표(이 표가 Task 6 ArchUnit 허용 목록의 출처). 초안: `admin → studio, identity, playback`, `studio → identity`, `playback → studio, media`, `voice → world, studio`, `moderation → identity`, `world → identity`, `media → identity`.

- [ ] **Step 1:** 스킬 frontmatter 검증: `for f in .claude/skills/*/SKILL.md; do head -4 "$f" | grep -q '^name: loft-' || echo "BAD $f"; done`. Expected: 출력 없음.
- [ ] **Step 2:** `wc -l CLAUDE.md` Expected: 60 이하.
- [ ] **Step 3:** Commit `docs: add project rules as skills, ADRs and living docs`.

### Task 3: 백엔드 Gradle 멀티모듈과 품질 도구

**Files:**
- Create: `apps/server/settings.gradle.kts`(`rootProject.name = "loft-server"`, include `loft-domain`, `loft-app`, `loft-api`, `loft-infra`), `apps/server/build.gradle.kts`, `apps/server/gradle/libs.versions.toml`, Gradle wrapper
- Create: `apps/server/buildSrc/build.gradle.kts`, `apps/server/buildSrc/src/main/kotlin/loft.java-conventions.gradle.kts`, `loft.domain.gradle.kts`, `loft.app.gradle.kts`, `loft.api.gradle.kts`, `loft.infra.gradle.kts`
- Create: 각 모듈 `build.gradle.kts`(플러그인 한 줄 + 모듈 의존성만)
- Test: `apps/server/loft-domain/src/test/java/dev/jeeklee/loft/LayeringClasspathTest.java`

**Interfaces:**
- Produces: 플러그인 id `loft.java-conventions`(Java 21 toolchain, Spotless palantir, Error Prone + NullAway `annotatedPackages=dev.jeeklee.loft`, JUnit Platform, `test` 는 `excludeTags("integration")`, `integrationTest` 태스크는 `includeTags("integration")`, `check` 가 둘 다 의존), `loft.domain`, `loft.app`, `loft.api`(Spring Boot 플러그인 적용, 실행 가능), `loft.infra`.
- `loft.domain`/`loft.app` 는 Global Constraints 의 금지 의존성을 `configurations.all { exclude(...) }` 로 막는다.

- [ ] **Step 1: 실패 테스트 작성** `LayeringClasspathTest`:
```java
@Test void domainClasspathHasNoSpringWebJpaOrJackson() {
  for (String cls : List.of("org.springframework.web.bind.annotation.RestController",
      "jakarta.persistence.Entity", "com.fasterxml.jackson.annotation.JsonProperty",
      "org.springframework.boot.SpringApplication")) {
    assertThatThrownBy(() -> Class.forName(cls)).isInstanceOf(ClassNotFoundException.class);
  }
}
```
- [ ] **Step 2:** `cd apps/server && ./gradlew :loft-domain:test` — 플러그인이 없어 빌드 실패하는 것 확인.
- [ ] **Step 3:** buildSrc 플러그인과 모듈 빌드 파일 작성.
- [ ] **Step 4:** `./gradlew :loft-domain:test` PASS, `./gradlew spotlessCheck build` PASS.
- [ ] **Step 5:** Error Prone 동작 확인: `loft-app` 에 `@Nullable` 반환을 역참조하는 임시 클래스를 넣고 `./gradlew :loft-app:compileJava` 가 NullAway 오류로 실패하는지 본 뒤 임시 클래스 삭제.
- [ ] **Step 6:** Commit `build(server): add layered Gradle modules with spotless, error prone and nullaway`.

### Task 4: 공통 예외 계층과 에러 응답

**Files:**
- Create (`loft-domain`, 패키지 `dev.jeeklee.loft.shared.exception`): `ErrorCode.java`, `AbstractException.java`, `BadRequestException.java`, `UnauthorizedException.java`, `ForbiddenException.java`, `NotFoundException.java`, `ConflictException.java`, `InternalServerException.java`, `ErrorType.java`, `ExceptionCreator.java`, `CommonErrorCode.java`
- Create (`loft-api`, 패키지 `dev.jeeklee.loft.api.error`): `ErrorResponse.java`, `GlobalExceptionHandler.java`
- Test: `loft-domain/src/test/java/dev/jeeklee/loft/shared/exception/ErrorCodeTest.java`, `loft-api/src/test/java/dev/jeeklee/loft/api/error/GlobalExceptionHandlerTest.java`

**Interfaces:**
- Produces:
  - `interface ErrorCode { String code(); String message(); ErrorType type(); }`, `enum ErrorType { BAD_REQUEST(400), UNAUTHORIZED(401), FORBIDDEN(403), NOT_FOUND(404), CONFLICT(409), INTERNAL(500) }` with `int status()`.
  - `abstract class AbstractException extends RuntimeException { ErrorCode errorCode(); }`; 6개 하위 클래스는 `(ErrorCode)` 생성자.
  - `static AbstractException ExceptionCreator.create(ErrorCode code)` (같은 패키지 `ExceptionCreator.java`): `type()` 에 맞는 하위 클래스 생성.
  - `enum CommonErrorCode implements ErrorCode { INVALID_REQUEST("COM-400", …, BAD_REQUEST), UNAUTHENTICATED("COM-401", …), FORBIDDEN("COM-403", …), NOT_FOUND("COM-404", …), CONFLICT("COM-409", …), INTERNAL("COM-500", "Unexpected server error", INTERNAL) }`.
  - `record ErrorResponse(String code, String message, String timestamp)`.
  - 이후 BC 들은 `enum XxxErrorCode implements ErrorCode` 를 만들고 `throw ExceptionCreator.create(XxxErrorCode.Y)` 로 던진다.

- [ ] **Step 1: 실패 테스트**
  - `ErrorCodeTest.creatorMapsTypeToSubclass`: `create(CommonErrorCode.NOT_FOUND)` 가 `NotFoundException` 이고 `errorCode().code()=="COM-404"`.
  - `ErrorCodeTest.allCodesMatchFormat`: `CommonErrorCode.values()` 모두 `^[A-Z]{3}-\d{3}$`.
  - `GlobalExceptionHandlerTest`(`@WebMvcTest` + 테스트 전용 컨트롤러 + 고정 `Clock` 2026-01-01T00:00:00Z):
    - `notFound`: NotFound 던지는 엔드포인트 → 404, `$.code=="COM-404"`, `$.timestamp=="2026-01-01T00:00:00Z"`.
    - `validationFailure`: `@Valid` 실패 → 400, `$.code=="COM-400"`.
    - `unexpectedRuntime`(Review Focus 4): `RuntimeException("db password=secret")` → 500, `$.code=="COM-500"`, `$.message=="Unexpected server error"`, 응답 본문에 `"secret"` 과 `"at dev.jeeklee"` 미포함.
- [ ] **Step 2:** 테스트 실행, 실패 확인.
- [ ] **Step 3:** 구현. 핸들러는 `AbstractException`, `MethodArgumentNotValidException`, `HttpMessageNotReadableException`, `Exception` 을 처리하고 4xx `log.warn`, 5xx `log.error`.
- [ ] **Step 4:** `./gradlew :loft-domain:test :loft-api:test` PASS.
- [ ] **Step 5:** Commit `feat(server): add shared exception hierarchy and unified error responses`.

### Task 5: 애플리케이션 부팅, Clock, Flyway, 통합 테스트 하네스

**Files:**
- Create: `loft-api/src/main/java/dev/jeeklee/loft/api/LoftApplication.java`(`@SpringBootApplication(scanBasePackages = "dev.jeeklee.loft")`), `loft-api/src/main/java/dev/jeeklee/loft/api/config/ClockConfig.java`(`@Bean Clock clock()` = `Clock.systemUTC()`), `loft-api/src/main/resources/application.yml`(datasource 는 `LOFT_DB_URL/USER/PASSWORD` 환경 변수, `spring.jpa.hibernate.ddl-auto=validate`, `spring.threads.virtual.enabled=true`, actuator `health,info,metrics` 노출)
- Create: `loft-infra/src/main/resources/db/migration/V1__baseline.sql`(`create schema if not exists loft;` 만)
- Create (test support, `loft-api/src/test/java/dev/jeeklee/loft/support/`): `IntegrationTest.java`(메타 어노테이션: `@SpringBootTest(webEnvironment = RANDOM_PORT)` + `@Tag("integration")` + `@Import(TestContainersConfig.class)`), `TestContainersConfig.java`(싱글턴 `PostgreSQLContainer("postgres:17")` + `@ServiceConnection`), `DatabaseCleaner.java`(`loft` 스키마의 `flyway_schema_history` 제외 테이블 truncate, 각 테스트 후)
- Test: `loft-api/src/test/java/dev/jeeklee/loft/api/HealthIT.java`

**Interfaces:**
- Produces: `@IntegrationTest` 어노테이션, `DatabaseCleaner#clean()`, `Clock` 빈.

- [ ] **Step 1: 실패 테스트** `HealthIT.healthIsUp`: `GET /actuator/health` → 200, `$.status=="UP"`; `HealthIT.flywayApplied`: `flyway_schema_history` 에 version `1` 존재.
- [ ] **Step 2:** `./gradlew :loft-api:integrationTest` 실패 확인.
- [ ] **Step 3:** 구현.
- [ ] **Step 4:** `./gradlew :loft-api:integrationTest` PASS(Docker 필요).
- [ ] **Step 5:** Commit `feat(server): boot app with flyway, clock bean and testcontainers harness`.

### Task 6: ArchUnit 규칙

**Files:**
- Create: `loft-api/src/test/java/dev/jeeklee/loft/architecture/ArchitectureRules.java`(규칙 상수), `ArchitectureTest.java`(실제 코드 검사), `ArchitectureRulesSelfTest.java`(규칙이 위반을 잡는지 검사)
- Create (위반 픽스처, test 소스): `loft-api/src/test/java/dev/jeeklee/loft/archfixture/{studio,playback}/…`

**Interfaces:**
- Consumes: `docs/CONTEXT_MAP.md` 의 허용 의존 표(Task 2).
- Produces: `ArchitectureRules.BC_SLICES_RESPECT_CONTEXT_MAP`, `DOMAIN_IS_FRAMEWORK_FREE`(도메인 모델 패키지 `..domain..` 의 클래스에 `org.springframework..`(단 `@Service` 클래스 제외), `jakarta.persistence..`, `com.fasterxml.jackson..` 의존 금지), `ENUMS_PERSISTED_AS_STRING`(`@Enumerated` 는 `EnumType.STRING` 만), `APPLICATION_DOES_NOT_DEPEND_ON_INFRASTRUCTURE`(`..application..` 클래스가 `..infrastructure..` 와 `..api..` 를 의존하지 않음). 모든 규칙 `allowEmptyShould(true)`.
- BC 패키지 규약: `dev.jeeklee.loft.<bc>.(domain|application|api|infrastructure)..`. 슬라이스 규칙은 `slices().matching("dev.jeeklee.loft.(*)..")` + CONTEXT_MAP 허용 목록 외 의존 금지, `shared` 는 모두 허용.

- [ ] **Step 1: 실패 테스트** `ArchitectureRulesSelfTest`: 픽스처(`archfixture.playback` 가 허용되지 않은 방향 `archfixture.admin` 을 의존, 도메인 클래스에 `@Entity`, `@Enumerated(ORDINAL)`)를 `ClassFileImporter` 로 읽어 각 규칙 `evaluate(...).hasViolation()` 이 `true`.
- [ ] **Step 2:** 실행, 실패 확인.
- [ ] **Step 3:** 규칙 구현(픽스처용은 패키지 접두어만 바꿔 같은 규칙 팩토리 사용: `ArchitectureRules.forRoot(String rootPackage)`).
- [ ] **Step 4:** `./gradlew :loft-api:test --tests '*Architecture*'` PASS.
- [ ] **Step 5:** Commit `test(server): enforce layering and bounded-context rules with archunit`.

### Task 7: Protobuf 프로토콜 패키지

**분할:** T7a = `packages/protocol/**` 전부 + TS 왕복 테스트(Step 1 TS 부분, Step 3, Step 4 의 pnpm·buf 부분). T7b = `apps/server/loft-api/build.gradle.kts` protobuf 연결 + `ProtocolRoundTripTest`(Step 1 Java 부분, Step 4 의 gradle 부분). T7b 는 T7a 가 merge 된 main 위에서 시작한다.

**Files:**
- Create: `packages/protocol/proto/loft/v1/common.proto`, `client.proto`, `server.proto`, `packages/protocol/buf.yaml`(lint `STANDARD`, breaking `FILE`), `buf.gen.yaml`(protoc-gen-es → `gen/ts`), `packages/protocol/package.json`(name `@loft/protocol`, scripts `generate`, `lint`=`buf lint`, `test`), `packages/protocol/src/index.ts`(생성물 재노출), `packages/protocol/test/roundtrip.test.ts`
- Modify: `apps/server/loft-api/build.gradle.kts` — protobuf Gradle 플러그인 적용, proto 소스 디렉터리 `../../../packages/protocol/proto`(생성 Java 클래스는 `loft-api` 에만 둔다)
- Test: `loft-api/src/test/java/dev/jeeklee/loft/api/realtime/ProtocolRoundTripTest.java`

메시지(정확히):
```proto
// common.proto
syntax = "proto3";
package loft.v1;
option java_package = "dev.jeeklee.loft.protocol.v1";
option java_multiple_files = true;
message Scope { string world_id = 1; string studio_id = 2; }
message Error { string code = 1; string message = 2; }

// client.proto
message ClientMessage { oneof body { Ping ping = 1; } }
message Ping { int64 client_sent_at_ms = 1; }

// server.proto
message ServerMessage {
  uint64 seq = 1;      // 0 = 직접 응답, ≥1 = 범위별 브로드캐스트 순번
  Scope scope = 2;
  oneof body { Pong pong = 10; Error error = 11; }
}
message Pong { int64 client_sent_at_ms = 1; int64 server_now_ms = 2; }
```

**Interfaces:**
- Produces: Java `dev.jeeklee.loft.protocol.v1.{ClientMessage,ServerMessage,Ping,Pong,Error,Scope}`, TS `@loft/protocol` 의 `ClientMessageSchema`, `ServerMessageSchema`, `create`, `toBinary`, `fromBinary` 재노출.

- [ ] **Step 1: 실패 테스트** TS `roundtrip.test.ts`: `ServerMessage{seq:0, pong{clientSentAtMs:100n, serverNowMs:150n}}` 를 `toBinary` → `fromBinary` 한 값의 `body.case==="pong"`, `serverNowMs===150n`. Java `ProtocolRoundTripTest`: 같은 메시지 `parseFrom(toByteArray())` 동등.
- [ ] **Step 2:** 실행, 실패 확인.
- [ ] **Step 3:** proto 와 생성 설정 작성, `pnpm --filter @loft/protocol generate`.
- [ ] **Step 4:** `pnpm --filter @loft/protocol test && buf lint packages/protocol` PASS, `./gradlew :loft-api:test --tests '*ProtocolRoundTrip*'` PASS.
- [ ] **Step 5:** Commit `feat(protocol): add v1 envelope with ping/pong and codegen for java and ts`.

### Task 8: WebSocket 엔드포인트와 핑/퐁

**Files:**
- Create (`loft-api`, 패키지 `dev.jeeklee.loft.api.realtime`): `RealtimeWebSocketConfig.java`(`/ws` 등록, 바이너리 최대 64KB), `RealtimeWebSocketHandler.java`(`BinaryWebSocketHandler`), `ServerMessages.java`(정적 팩토리: `pong(Ping, Clock)`, `error(ErrorCode)`; 모두 `seq=0`)
- Test: `loft-api/src/test/java/dev/jeeklee/loft/api/realtime/RealtimeWebSocketIT.java`(`@IntegrationTest`, `StandardWebSocketClient`, `@TestConfiguration` 으로 `Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), UTC)` 를 `@Primary` 주입)

**Interfaces:**
- Consumes: Task 4 `CommonErrorCode.INVALID_REQUEST`, Task 5 `Clock`, Task 7 메시지.
- Produces: `/ws` 엔드포인트. M2 에서 핸들러가 월드 액터로 명령을 넘기도록 확장된다(이번에는 Ping 만 처리).

- [ ] **Step 1: 실패 테스트**
  - `pingIsAnsweredWithPong`: Ping(`client_sent_at_ms=1234`) 전송 → `ServerMessage.seq==0`, `pong.client_sent_at_ms==1234`, `pong.server_now_ms == 1767225600000`(고정 Clock 의 epoch ms).
  - `garbageBinaryFrameGetsErrorAndConnectionStaysOpen`(Review Focus 1): 바이트 `{0x0a,0xff,0xff}` 전송 → `error.code=="COM-400"`, `seq==0`, 이어서 Ping 이 정상 응답.
  - `textFrameGetsError`: 텍스트 프레임 → `error.code=="COM-400"`, 연결 유지.
- [ ] **Step 2:** 실행, 실패 확인.
- [ ] **Step 3:** 구현(`handleTextMessage` 도 오버라이드해 에러 응답).
- [ ] **Step 4:** `./gradlew :loft-api:integrationTest --tests '*RealtimeWebSocketIT*'` PASS.
- [ ] **Step 5:** Commit `feat(server): add binary websocket endpoint with ping/pong`.

### Task 9: 프론트엔드 골격과 린트 경계

**분할:** T9a = `package.json`, `vite.config.ts`, `tsconfig*.json`, `index.html`, `playwright.config.ts`, `src/app/{main.tsx,App.tsx,providers.tsx}`, `src/shared/config/client-env.ts` + `client-env.test.ts`(빈 페이지로 build 통과). T9b = `eslint.config.js` + `test/lint-boundaries.test.ts`(위반 6종). T9c = `tailwind.config.ts`, `postcss.config.js`, `src/app/styles.css`, `src/shared/ui/tokens/**`, `src/shared/lib/i18n/**`, `src/pages/home/**`, `e2e/home.spec.ts`. T9b 의 Tailwind 규칙 테스트는 T9c 의 설정 없이도 `no-arbitrary-value` 가 동작하므로 서로 기다리지 않는다.

**Files:**
- Create: `apps/web/package.json`(name `@loft/web`, scripts `dev`, `build`, `typecheck`=`tsc -b`, `lint`=`eslint .`, `test`=`vitest run`, `e2e`=`playwright test`), `vite.config.ts`(alias `@` → `src`, dev 프록시 `/ws` 와 `/api` → `http://localhost:8080`), `tsconfig.json`(`strict`, `noUncheckedIndexedAccess`), `eslint.config.js`, `tailwind.config.ts`(테마는 tokens 에서만), `postcss.config.js`, `index.html`, `playwright.config.ts`
- Create: `src/app/{main.tsx,App.tsx,providers.tsx,styles.css}`, `src/pages/home/{index.ts,ui/HomePage.tsx}`, `src/shared/config/client-env.ts`, `src/shared/ui/tokens/{color,spacing,font,radius,index}.ts`, `src/shared/lib/i18n/{index.ts,ko.json}`
- Test: `apps/web/src/shared/config/client-env.test.ts`, `apps/web/test/lint-boundaries.test.ts`, `apps/web/e2e/home.spec.ts`

**Interfaces:**
- Produces:
  - FSD 레이어 `app > pages > widgets > features > entities > shared`, 슬라이스는 `index.ts` 로만 공개, `@/` 경로.
  - `clientEnv: { wsUrl: string }` (`VITE_WS_URL` 없으면 `${location.origin.replace(/^http/, "ws")}/ws`).
  - `tokens` 객체(`color`, `spacing`, `font`, `radius`)와 Tailwind 테마 연결.
  - i18n: `t(key)` (i18next + react-i18next, 기본 `ko`).
- ESLint 규칙: `boundaries/element-types`(레이어 방향), `boundaries/entry-point`(슬라이스 index 만), `no-restricted-syntax`(`MemberExpression[object.meta.name='import'][property.name='env']` 는 `shared/config` 밖에서 금지), `tailwindcss/no-arbitrary-value: error`, `i18next/no-literal-string: error`(JSX 텍스트), `no-restricted-imports`(`phaser` 는 `src/widgets/world-map/**` 밖 금지 — 이 위젯은 M2 에서 생김).

- [ ] **Step 1: 실패 테스트**
  - `client-env.test.ts`: `VITE_WS_URL` 이 있으면 그 값, 없으면 `http://localhost:5173` 기준 `ws://localhost:5173/ws`.
  - `lint-boundaries.test.ts`(ESLint Node API `lintText`): ① `src/shared/x.ts` 에서 `import { a } from "@/features/foo"` → `boundaries/element-types` 오류, ② `src/features/a/ui/A.tsx` 에서 `@/features/b/model/x` → 오류, ③ `src/pages/home/ui/H.tsx` 에 `className="w-[360px]"` → `tailwindcss/no-arbitrary-value` 오류, ④ `src/pages/home/ui/H.tsx` 에서 `import.meta.env.VITE_X` → 오류, ⑤ `<p>안녕</p>` → `i18next/no-literal-string` 오류, ⑥ `src/pages/home/ui/H.tsx` 에서 `import Phaser from "phaser"` → 오류.
  - `e2e/home.spec.ts`: 홈 접속 시 `ko.json` 의 `home.title` 문자열이 보인다.
- [ ] **Step 2:** 실행, 실패 확인.
- [ ] **Step 3:** 구현.
- [ ] **Step 4:** `pnpm --filter @loft/web lint typecheck test build` PASS, `pnpm --filter @loft/web e2e` PASS.
- [ ] **Step 5:** Commit `feat(web): scaffold vite react app with fsd boundaries, tokens and i18n`.

### Task 10: 실시간 클라이언트, 시계 오프셋, 연결 표시

**분할:** T10a = `src/shared/api/realtime/{clock.ts,backoff.ts}` + `src/shared/lib/telemetry/**` 와 각 테스트(`clock.test.ts`, `backoff.test.ts`). T10b = `socket-client.ts`, `src/shared/api/realtime/index.ts`, `src/entities/connection/**`, `src/widgets/connection-indicator/**`, 홈 페이지 배치, `ko.json` `connection.*` 키 + `socket-client.test.ts`, `connection.store.test.ts`.

**Files:**
- Create: `src/shared/api/realtime/{clock.ts,backoff.ts,socket-client.ts,index.ts}`, `src/shared/lib/telemetry/{record-client-event.ts,index.ts}`, `src/entities/connection/{model/connection.store.ts,index.ts}`, `src/widgets/connection-indicator/{ui/ConnectionIndicator.tsx,index.ts}`
- Modify: `src/pages/home/ui/HomePage.tsx`(위젯 배치), `src/shared/lib/i18n/ko.json`(`connection.*` 키)
- Test: `src/shared/api/realtime/clock.test.ts`, `backoff.test.ts`, `socket-client.test.ts`, `src/entities/connection/model/connection.store.test.ts`

**Interfaces:**
- Consumes: Task 7 `@loft/protocol`, Task 9 `clientEnv`, `t`.
- Produces:
  - `type ClockSample = { clientSentAt: number; serverNow: number; clientReceivedAt: number }`
  - `estimateClockOffset(samples: readonly ClockSample[]): number | null` — RTT(`clientReceivedAt - clientSentAt`)가 `0..5000` 인 샘플 중 **RTT 최소** 샘플로 `serverNow - (clientSentAt + rtt / 2)`. 유효 샘플 없으면 `null`. 최근 8개만 쓰는 것은 호출자 책임.
  - `nextReconnectDelay(attempt: number, random: () => number): number` — `d = min(30_000, 500 * 2 ** attempt)`, 반환 `d / 2 + random() * d / 2`.
  - `createSocketClient(opts: { url: string; now: () => number; random: () => number; WebSocketImpl?: typeof WebSocket; pingIntervalMs?: number /* 기본 5000 */ }): SocketClient` — `SocketClient = { connect(): void; disconnect(): void; onMessage(h: (m: ServerMessage) => void): () => void; onStatus(h: (s: "connecting" | "open" | "closed") => void): () => void; send(m: ClientMessage): void }`. 열리면 attempt=0, 닫히면 `nextReconnectDelay` 후 재연결, 주기적으로 Ping, Pong 으로 샘플 수집(최근 8개).
  - `recordClientEvent(name: string, data?: Record<string, unknown>): void` — 개발 모드 콘솔 + 메모리 링버퍼 200개, `window.__LOFT_E2E__.events` 로 노출.
  - `useConnectionStore` (Zustand): `{ status, clockOffsetMs: number | null }` + 셀렉터 훅 `useConnectionStatus()`, `useClockOffset()`.
- [ ] **Step 1: 실패 테스트**
  - `clock.test.ts`: 샘플 `[{0,1000,100}, {200,1100,220}]` → RTT 20 샘플 사용, 결과 `1100 - (200 + 10) = 890`. Review Focus 3: `[{0,500,-5}, {0,900,9000}]` → `null`.
  - `backoff.test.ts`: `(0, ()=>0)` → 250, `(0, ()=>1)` → 500, `(10, ()=>1)` → 30000, `(20, ()=>0)` → 15000.
  - `socket-client.test.ts`(가짜 WebSocket): 열림 → status `open` 과 Ping 전송; Pong 수신 → 오프셋 콜백; 닫힘 → `nextReconnectDelay(0)` 후 재연결 시도, 두 번 연속 실패 후 성공 시 attempt 가 0 으로 돌아감(Review Focus 5); 디코딩 불가 바이트 수신 → 예외 없이 `recordClientEvent("message_decode_failed")` 호출(Review Focus 2).
  - `connection.store.test.ts`: 상태 전이와 오프셋 갱신.
- [ ] **Step 2:** 실행, 실패 확인.
- [ ] **Step 3:** 구현. 위젯은 상태(연결 중/연결됨/끊김)와 오프셋 ms 를 i18n 키로 표시.
- [ ] **Step 4:** `pnpm --filter @loft/web lint typecheck test` PASS.
- [ ] **Step 5:** Commit `feat(web): add realtime socket client with clock offset and connection indicator`.

### Task 11: 로컬 개발 환경

**분할:** T11a = `infra/compose.dev.yml`, `infra/.env.example`, `infra/livekit.dev.yaml` 과 Step 1. T11b = 루트 `package.json` 스크립트, README, 라이브 e2e `connected.spec.ts` 와 Step 2.

**Files:**
- Create: `infra/compose.dev.yml`(`postgres:17` 포트 5432, 볼륨; `livekit/livekit-server` `--dev` 모드 포트 7880/7881, `infra/livekit.dev.yaml` 마운트), `infra/.env.example`(`LOFT_DB_URL=jdbc:postgresql://localhost:5432/loft`, `LOFT_DB_USER=loft`, `LOFT_DB_PASSWORD=change-me`, `LIVEKIT_API_KEY=devkey`, `LIVEKIT_API_SECRET=change-me`), `infra/livekit.dev.yaml`
- Modify: 루트 `package.json` — `dev:infra`(`docker compose -f infra/compose.dev.yml --env-file infra/.env up -d`), `dev`(`concurrently` 로 `apps/server` 의 `./gradlew :loft-api:bootRun` 과 `pnpm --filter @loft/web dev`), `README.md`(로컬 실행 3단계)

- [ ] **Step 1:** `cp infra/.env.example infra/.env && pnpm dev:infra && docker compose -f infra/compose.dev.yml ps` Expected: postgres, livekit `running`.
- [ ] **Step 2:** `pnpm dev` 후 `curl -s localhost:8080/actuator/health` Expected: `{"status":"UP"...}`; 브라우저 `http://localhost:5173` 에서 연결 표시가 "연결됨"과 오프셋 숫자. (헤드리스 확인: `pnpm --filter @loft/web e2e` 에 `connected.spec.ts` 추가 — 서버가 떠 있을 때만 실행되도록 `LOFT_E2E_LIVE=1` 조건.)
- [ ] **Step 3:** Commit `chore(infra): add local compose for postgres and livekit with dev scripts`.

### Task 12: CI

**Files:**
- Create: `.github/workflows/ci.yml`

잡(모두 `ubuntu-latest`):
- `server`: Temurin 21, `cd apps/server && ./gradlew build integrationTest`(spotless, error prone, archunit, 단위, 통합 포함).
- `web`: Node 24 + pnpm 10, `pnpm install --frozen-lockfile`, `pnpm --filter @loft/protocol generate`, `pnpm -r lint typecheck test build`, Playwright 브라우저 설치 후 `pnpm --filter @loft/web e2e`.
- `protocol`: `bufbuild/buf-action` 으로 lint, PR 에서는 `main` 대비 breaking 검사.
- `commitlint`: PR 커밋 범위 검사.

- [ ] **Step 1:** 로컬에서 각 잡 명령을 그대로 실행해 모두 PASS 확인.
- [ ] **Step 2:** 브랜치 push, PR 생성, `gh pr checks --watch` Expected: 4개 잡 모두 성공.
- [ ] **Step 3:** Commit `ci: add server, web, protocol and commitlint jobs` (PR 에 포함).

### Task 13: 스킬과 CLAUDE.md 명령 동기화

**Files:**
- Modify: `.claude/skills/*/SKILL.md`, `CLAUDE.md`

- [ ] **Step 1:** 각 스킬의 빌드·테스트·린트 명령, 패키지 루트, 파일 경로를 실제 레포와 대조해 갱신한다(예: `./gradlew :loft-api:integrationTest`, `pnpm --filter @loft/web lint`).
- [ ] **Step 2:** 스킬과 `CLAUDE.md` 에 적힌 모든 명령을 실제로 실행해 성공하는지 확인. Expected: 전부 성공.
- [ ] **Step 3:** Commit `docs: sync skill commands with the actual repo`.
