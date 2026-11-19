---
name: loft-frontend
description: Use when writing or reviewing code under apps/web
---

# loft-frontend

출처: 설계 문서 §14.5, §8 (`docs/superpowers/specs/2026-11-04-loft-design.md`). `[출처]` 는 규칙의 근거가 된 경험이다.
실시간(소켓, seq, 스냅샷, 시계 동기화)은 `loft-realtime` 스킬도 함께 로드한다.

## 패키지와 명령 (2026-11-04 `main` 에서 실행 확인)

- 패키지 루트: `apps/web` (패키지 이름 `@loft/web`). React 19 + Vite SPA(SSR 없음), TypeScript strict(`noUncheckedIndexedAccess`).
- 명령 (루트에서, `corepack pnpm` 으로 pnpm 10 사용):
  - `pnpm --filter @loft/web dev` — 개발 서버 `http://localhost:5173`, `/api/`·`/oauth2/`·`/login/oauth2/`·`/ws` 는 `http://localhost:8080` 으로 프록시(`changeOrigin` 없음: 서버가 브라우저의 Host `localhost:5173` 를 봐야 OAuth `redirect_uri`·리다이렉트·세션 쿠키가 맞는다)
  - 서버 없이: `VITE_LOFT_MOCKS=true corepack pnpm --filter @loft/web dev` — MSW 가 브라우저에서 identity REST(온보딩된 viewer)와 `/ws`(목 월드: 걸어 다니고 말하고 이모지 보내는 사람 몇 명, 엘리베이터로 2층)를 대신한다(`src/app/dev-mocks.ts`, 목 월드 `src/shared/api/mocks/world.ts`). 서비스 워커 스크립트는 개발 서버만 내준다(`public/` 에 두지 않음), 빌드에서는 `__LOFT_DEV_MOCKS__` 가 `false` 로 바뀌어 목 청크가 빠진다.
  - `pnpm --filter @loft/web lint` (`eslint .`), `typecheck` (`tsc -b`), `test` (`vitest run`), `build`
  - `pnpm --filter @loft/web e2e` (`playwright test`, 서버 없음: `page.route` 로 `/api/me` 등을 스텁. `e2e/live/**`·`e2e/load/**` 는 제외)
  - 게이트의 hermetic e2e 는 루트 `corepack pnpm e2e:hermetic [args]`(네트워크 없는 컨테이너, `infra/scripts/e2e-hermetic.sh`)로 돈다. 호스트의 `pnpm --filter @loft/web e2e` 는 로컬 작업용으로 그대로 쓰지만 호스트 네트워크 변경(N1, `ERR_NETWORK_CHANGED`)에 노출된다.
  - 루트 `corepack pnpm e2e:live` — 라이브 e2e(`apps/web/e2e/live`, `playwright.live.config.ts`). `infra/scripts/e2e-live.sh` 가 임시 PostgreSQL 과 서버 jar(`e2e` 프로필)를 띄우고 Vite 를 빈 포트에 올린다(Vite 프록시 대상은 `LOFT_DEV_BACKEND_URL`). 로그인은 `e2e/live/dev-login.ts` 의 `devLogin(page, email)`(`POST /api/dev/login` + CSRF). M2 의 `world.spec.ts`: 두 브라우저가 서로 이동(키보드·클릭)·말풍선(나중에 온 사람은 못 봄, 시간이 지나면 사라짐)·이모지·엘리베이터(2층, 다른 층 말풍선 안 보임)·두 번째 탭 4409 를 본다. 시나리오 선정: 로그인·온보딩·연결·이름 변경·로그아웃·탈퇴처럼 서버와 브라우저가 함께 있어야 의미 있는 흐름만 라이브로, 화면 분기·문구는 MSW 단위 테스트와 hermetic e2e 로.
- 주요 경로: `src/app/`(진입, providers, styles), `src/entities/world/`(월드 store·seq·스냅샷, `createWorld`/`bindWorldSession`/`useWorld`/`useWorldState`), `src/shared/ui/modal/`(접근 가능한 모달: 나머지 `body` 자식 `inert`, 포커스 가둠·복귀, Esc), `src/shared/ui/tokens/layout.ts`(반응형 셸: 900px 미만은 패널이 서랍), `src/pages/home/`, `src/shared/config/client-env.ts`, `src/shared/ui/tokens/`, `src/shared/lib/i18n/{index.ts,ko.json}`, `src/shared/lib/telemetry/`, `src/shared/api/realtime/`, `test/lint-boundaries.test.ts`, `e2e/`.
- 프로토콜 타입은 `@loft/protocol`(`packages/protocol`)에서 가져온다. 손으로 복제하지 않는다.

## 지원 브라우저

- 사이트 전체는 Chromium 계열(Chrome, Edge, Whale, Opera 등) 전용이다. Safari·Firefox는 지원하지 않는다(설계 §3·§10.2, ADR-0016).
- UA를 검사하지 않는다. `shared/lib/browser-support.ts`에서 `RTCRtpSender.prototype.createEncodedStreams`, `RTCRtpReceiver.prototype.createEncodedStreams`, `AudioDecoder`, `AudioWorkletNode`를 검사하고, 하나라도 없으면 app의 라우터·providers보다 먼저 안내만 표시한다. 게이트는 플래그 없이 적용한다.
- 새 필수 브라우저 API를 사용하면 게이트 검사 목록과 테스트·설계 §10.2를 함께 갱신한다. jsdom/스토리는 주입한 globals로 테스트한다.

## 구조

- FSD 레이어 `app > pages > widgets > features > entities > shared`. 위 레이어만 아래 레이어를 import 한다. Vite SPA 라서 `pages` 를 그대로 쓴다.
- 슬라이스는 `index.ts` 로만 공개하고 `@/` 절대경로로 import 한다(`@/features/foo`, `@/features/foo/model/x` 는 금지).
- 레이어·슬라이스 경계는 첫 커밋부터 `eslint-plugin-boundaries` 로 error 강제한다(`boundaries/element-types`, `boundaries/entry-point`). 이유: 문서로만 두었더니 위반이 쌓였다. `[pfplay-web: 미강제로 위반 누적]`
- API 는 함수형 모듈로 만든다. 서비스 클래스·데코레이터 금지. 에러 처리는 HTTP 클라이언트 한 곳 + 요청별 `meta` 로 전역 처리 건너뛰기 정도로 단순하게. 이유: 클래스·데코레이터 층이 복잡도만 늘렸다. `[pfplay-web ADR-005/007]`
- REST 클라이언트는 백엔드 OpenAPI 문서에서 생성한다(§10.2). 타입은 `src/shared/api/http/schema.d.ts`(생성물, 커밋, 손으로 고치지 않음)이고 `@/shared/api/http` 의 `components["schemas"][...]` 로 쓴다(예: `Viewer`, `ErrorResponse`). 다시 만들기: `corepack pnpm --filter @loft/web gen:api`(입력 `apps/server/runnable/server/openapi/loft-api.json`, 서버 불필요). 낡으면 `test/api-schema.test.ts` 가 실패한다. MSW 목(`src/shared/api/mocks/`)도 생성 타입을 쓴다.
- 환경 변수는 `import.meta.env` 직접 접근 금지(lint, `shared/config` 밖에서 error). `clientEnv`(`src/shared/config/client-env.ts`)를 거친다. `[pfplay-web]`
- 화면 문자열은 i18n 키로만(`i18next/no-literal-string`). 직접 만든 i18n 대신 i18next + react-i18next, 기본 언어 `ko`. `[pfplay-web ADR-006]`

## 디자인 토큰과 화면

- 색·간격·글꼴·반경은 `src/shared/ui/tokens` 가 유일한 출처. Tailwind 테마는 tokens 에서만 만든다.
- Tailwind 임의값(`bg-[#…]`, `w-[360px]`) 금지(`tailwindcss/no-arbitrary-value: error`). 이유: 우회가 많아 토큰이 무의미해졌다. `[pfplay-web: 우회 다수]`
- 화면 작업 전에 `frontend-design` 스킬을 쓴다. `[playground]`
- 시각 정체성(설계 §8.1, 방향 A "Midnight Studio"): 토큰 `bg`/`surface`/`primary`/`accent`/`warm`/`live`/`danger` 등은 `tokens/color.ts`, 대비는 `contrast.test.ts` 가 WCAG AA 로 지킨다. DOM UI는 제목·이름표까지 Pretendard와 기존 크기·굵기 척도를 쓴다. 픽셀 글꼴은 월드 캔버스 텍스트에만 쓴다(Loft Pixel 9). 로고인 로그인·온보딩 워드마크(Loft Pixel 11)는 예외다. Loft Pixel 은 Galmuri 를 이름만 바꿔(OFL 예약 글꼴 이름) 손실 없이 두 파일로 나눈 것이다(`src/app/fonts/`, 첫 파일 = ASCII·KS X 1001 한글·앱 문자열, 둘째 = 나머지, `unicode-range`). i18n 이나 캔버스 글자를 바꿔 `test/pixel-fonts.test.ts` 가 실패하면 `apps/web` 에서 `uv run scripts/subset-pixel-fonts.py` 로 다시 만든다. 캔버스 텍스트는 엔진 `makeText` 로만 만든다(둘째 파일이 필요하면 받은 뒤 다시 그린다, `model/pixel-glyphs.ts`). `test/fonts.test.ts`가 DOM 픽셀 글꼴 참조를 막는다. 글꼴은 npm 에서 번들(CSP self, CDN 금지). 제품 이름은 i18n `app.name`("JeekLee's Loft")/`app.shortName`("Loft"), 워드마크는 `shared/ui/wordmark`, 히어로 글로는 `.hero-glow`. `google.*` 색은 Google 버튼 전용.
- 새 글자 추가 시 픽셀 글꼴 재생성: 어떤 작업이든 i18n·캔버스 문자열에 새 글자를 넣어 `test/pixel-fonts.test.ts` 가 "… in the primary file" 로 실패하면(예: `expected [ '✉' ] to deeply equal []`), 테스트를 고치지 말고 `apps/web` 에서 `uv run scripts/subset-pixel-fonts.py` 를 돌려 `src/app/fonts/` 의 재생성 파일(woff2·`loft-pixel.css`·`manifest.json`)을 함께 커밋한다(`--check` 로 확인).
- **이름표 규칙**(사용자 결정, 설계 §7): 맵 아바타 머리 위는 **이름만**, 태그(`#1234`) 없음. 전체 `이름#1234`(`entities/viewer` 의 `DisplayName`)는 홈 오른쪽 위, 설정, 이후 프로필에서만. 사람 목록은 이름만, 태그는 호버·키보드 초점·탭(터치)이나 프로필에서(호버만으로 되는 필수 동작 금지).
- 로그인 상태: 화면 보호는 클라이언트 가드(`features/auth-guard`, `/api/me` 의 viewer 로 `/login`·`/onboarding`·`/`). 401 은 어떤 쿼리에서든 viewer 를 `null` 로(→ `/login`), 소켓은 온보딩이 끝난 viewer(`isOnboarded` = `onboarding === "COMPLETE"`, 닉네임 **그리고** 아바타)에서만 연다. `/onboarding` 한 경로가 `Viewer.onboarding` 으로 단계를 고른다(`NICKNAME` → 닉네임, `AVATAR` → 아바타; M1 사용자처럼 닉네임만 있으면 바로 아바타 단계). 상태를 바꾸는 요청은 `@/shared/api/http` 클라이언트만 쓴다(`XSRF-TOKEN` → `X-XSRF-TOKEN` 자동). Google 로그인은 `fetch` 가 아니라 `/oauth2/authorization/google` 로 페이지 이동. 소켓이 4401 로 닫히거나 열리기 전에 닫히면 viewer 를 다시 확인한다(`app/realtime-connection.ts`, 세부는 loft-realtime). ADR-0009.
- 화면 배치(§8, 참고 `docs/superpowers/specs/assets/layout-options.png` 의 B, 맵 위 화상 타일 줄은 없음):
  - 왼쪽 맵(Phaser 캔버스), 아래 가운데: 말풍선 입력창(`features/bubble-input`)과 이모지 바(`features/emote-bar`), 이후 마이크·토크백(꾹 누르기, perform 중 청중에게만 활성).
  - **채팅 = 말풍선만**(사용자 결정, 설계 §7): 채팅창·채팅 탭·내역 없음. 말풍선은 같은 층에만, 80자, 4초 + 50ms/자(최대 8초), 새 말풍선이 이전 것을 대체, 저장 없음.
  - 오른쪽 고정 패널. 작업실 **안**: 위에 지금 재생 화면, 곡 제목, 추가한 사람, 진행 바 / 아래 **큐·사람** 탭. 작업실 **밖**: **사람** 탭만(`widgets/people-panel`, 지금 재생·큐 없음).
  - 반응형(사용자 결정, M9 R15, 설계 §8 "휴대폰 화면"): 고정 px 너비 금지. 폭 ≤ 767px 또는 높이 ≤ 500px는 휴대폰 화면으로, 세로는 아래 시트·가로는 옆 서랍, 창은 전체 화면이다. 그 밖의 900px 미만은 패널이 서랍이며 터치 대상 ≥ 44px, 탭 이동이 1급. hermetic e2e 가 390×844 를 확인한다.
  - 문·엘리베이터는 **밟아도 열리지 않는다**(사용자 결정, §8): `E` 또는 물체 자체 클릭·탭으로 연다. M6 사용자 결정으로 왼쪽 위 힌트 버튼은 제거했다. 문·엘리베이터·출구·좌석은 하나의 엔진 안내 컴포넌트로, E가 고르는 가장 가까운 상호작용을 아바타 아래에 표시한다(`world.map.openPrompt`/`seatPrompt`/`standPrompt`). `promptAnchor`와 `layoutPrompt`가 위치를 정하며 줌 2–4에서 전체 텍스트가 뷰포트 안에 남는다. 부스에는 안내가 없다. 언어 변경은 `engine.setOpenPrompt`로 적용한다.
  - 큐 항목: 곡 제목, 추가한 사람, perform 곡에 **PERFORM** 표시. 맨 아래 "곡 추가 (SoundCloud 링크 · mp3)".
  - 공연자와 청중은 커버/LP + 막대 무대를 보고 공연자에게는 그 아래 작은 토크백 블록을 둔다. 휴대폰 듣기·토크백·큐 추가는 M9 휴대폰 규칙을 따르고, 직접 공연은 PC에서만 한다(설계 §8 "휴대폰 화면").
- 설계 문서와 `docs/superpowers/specs/assets/` 에 없는 UI 변경은 먼저 묻고, 반영 후 문서를 갱신한다. `[playground]`

## 상태 소유

- REST 로 가져오는 서버 데이터(큐, 업로드 목록, 프로필)는 **TanStack Query** 가 소유. WebSocket 이벤트가 오면 캐시를 직접 patch, 정보가 부족하면 invalidate.
- 실시간 상태(위치, 출입, 주인, 잠금, 재생 시계, 말하는 중)는 **Zustand** 가 소유. 같은 데이터를 두 곳에 두지 않는다. `[pfplay-web: 큐/DJ 중복 보관]`
- 공간 단위 store 는 Provider 와 함께 생성·파괴. 셀렉터 훅 + `useShallow` 가 기본. `[pfplay-web ADR-001, TD-009/013]`
- 이벤트 처리기는 `Record<EventCase, Handler>` 로 만들어 누락을 컴파일 에러로. 처리기 안에서는 `store.getState()` 로 그 시점 상태를 읽는다. 처리기마다 단위 테스트. `[pfplay-web ADR-002, TD-011]`
- 소켓 클라이언트는 "원하는 구독 집합"을 단일 출처로 두고, 재연결 시 그것으로 맞춘 뒤 스냅샷을 받는다. 재연결은 지수 백오프 + jitter(상한 30초, 연결 뒤 첫 Pong 에서 시도 횟수 0). `[pfplay-web, TD-001]` Pong 감시(M3 F1, KI-024): 5초 Ping 틱에 답 없는 Ping 이 2개면 클라이언트가 소켓을 닫고(`closed` → 월드 offline → `voice.worldOffline`) 다시 연결한다. 틱으로 세므로 백그라운드 탭 타이머 지연은 끊김이 아니다. 가짜 `/ws`(hermetic e2e `page.routeWebSocket`)는 Ping 에 답해야 한다: 공용 `fakeWorld`(답함) 또는 직접 라우팅하면 `e2e/support` 의 `answerPing`.
- 시간은 주입한 `now: () => number` 로 다룬다(직접 `Date.now()` 금지 — 테스트 가능성).

## Phaser

- `phaser` 는 맵 위젯(`src/widgets/world-map/**`) 안에서만 import(lint `no-restricted-imports`). React 와는 Zustand store 와 이벤트로만 통신한다.
- 위치처럼 자주 바뀌는 상태는 React 렌더를 거치지 않고 Zustand `subscribe` 로 Phaser 에 직접 반영. `[pfplay-web TD-013]` 월드 store 는 `people`(이름·태그·외형·좌석)과 `positions`(20Hz)를 나눠 두므로, React 는 `positions` 를 고르지 않는다(맵은 `useWorld().store.subscribe`). 이동은 `world.sendMove` 가 `input_seq` 를 붙이고, 교정 장벽은 `state.input.barrier`(장벽 이하 입력은 다시 보내지 않음).
- 맵 배치(M2b R4): `model/camera-frame.ts` 의 순수 함수 `frameCamera` 가 정수 줌(맵 전체가 들어가는 가장 큰 값, 2..4)과 카메라 뷰포트를 정한다. 맵이 들어가는 축은 뷰포트 = 맵(가운데, 바깥은 캔버스 배경 `bg`), 안 들어가는 축은 뷰포트 = 캔버스 전체 + 카메라가 따라가며 맵 경계에 묶임. 뷰포트가 빛·밤 색조를 맵 안으로 자른다. 엔진은 resize 와 층 변경마다 다시 적용한다.
- 무드등·조명은 엔진 빛 레이어(반투명 원형 그라디언트)로 얹는다(§9, `loft-art`).
- 맵 위젯 구조(W7): 동작은 전부 `widgets/world-map/model/`(Phaser 없음, 단위 테스트) — `map-format.ts`(Tiled JSON 을 아는 유일한 곳, 웹용 맵 `public/assets/art/maps/<map_id>.json` 을 `map-source.ts` 가 fetch), `walk.ts`(R22 걷기 모델 + 서버 `MovementValidator` 와 같은 이동 검사, `maps/conformance/*.walk.json` v2 로 테스트), `pathfinder.ts`(A*, 대각선은 양쪽 직교 칸·네 스텝이 모두 비고 대각 선분도 통과할 때만), `map-controller.ts`(자기 아바타 예측·20Hz Move·교정/스냅샷 시 재배치, 원격 100ms 보간, E/클릭·탭 상호작용, 통합 인월드 안내 위치). `map-session.ts`(창 키보드·store 구독·맵/매니페스트 로드·실패 시 `world_map_load_failed` + 재시도·층 컨트롤러를 소유, `dispose()` 뒤에는 아무것도 듣거나 보내지 않음). Phaser 는 `ui/engine.ts` 한 곳(지연 로드 청크)이 세션의 렌더러로 그리기만 하고, `destroy()` 는 세션을 먼저 정리한다. 보낸 Move 사이 선분은 모두 서버 이동 검사를 통과해야 한다(방향이 바뀌는 점을 바로 보냄, R32). 좌석 id = Tiled 오브젝트 id 문자열(R25), 앉기 48px, 엘리베이터 영역 +32px.
- 아바타 꾸미기(W8): `features/avatar-editor` 의 `AvatarEditor` 하나를 온보딩 아바타 단계와 설정이 함께 쓴다. 축·선택지·i18n 키는 전부 매니페스트에서 읽고(코드에 id 를 적지 않는다, 매니페스트의 `nameKey` 는 ko.json `avatar.*` 에 있어야 하고 테스트가 지킨다), 저장은 `PUT /api/me/avatar`(IDN-006 → 메시지). 미리보기는 `entities/avatar` 의 `AvatarPreview`(같은 합성기, 걷기 순환, 돌려 보기, 줄인 동작 설정이면 멈춤), 매니페스트는 `useAvatarManifest()`(TanStack Query, 엔진과 같은 promise). MSW 목 viewer 의 기본 외형과 `PUT /api/me/avatar` 검사도 같은 매니페스트 파일을 읽는다.
- 아바타 합성은 `entities/avatar`(매니페스트 해석·기본값 대체 R11·`composeAvatarSheet` 캔버스 합성, 엔진 무관)를 쓴다. 꾸미기 미리보기(W8)도 같은 모듈.
- 프레임 측정: `VITE_LOFT_MOCKS=true` 개발 서버에서 `/?bots=50` → `window.__LOFT_E2E__.mapStats()`(프레임 간격 avg/p95, 장면 작업 시간).
- e2e 훅(M2 W9, 개발 서버 `clientEnv.isDev` 에서만 설치, 맵이 내려가면 지운다 — 파괴된 엔진을 붙잡지 않게): `window.__LOFT_E2E__.mapView()` = 장면이 지금 그리는 것(아바타 `userId`·이름·그려진 x/y·보이는 말풍선/이모지 글자, 엘리베이터·문 사각형, `mapId`, `camera` = 줌과 캔버스 안 뷰포트), `mapToClient(x, y)` = 맵 픽셀 → 페이지 좌표(카메라가 따라가므로 클릭 직전에 계산). 라이브 e2e(`e2e/live/world.spec.ts`)는 캔버스를 이 훅과 DOM 으로만 기다린다(고정 sleep 없음). "오지 않아야 하는 것"은 화면이 아니라 **와이어**(`page.on("websocket")` 으로 받은 `ServerMessage` 를 디코딩)에서 FIFO 장벽 뒤에 확인한다: 같은 받는 쪽이 액터가 나중에 만든 이벤트를 받았으면 그 전 것은 이미 와 있다(액터 단일 스레드, 소켓별 송신 큐 FIFO). 엔진 내부를 테스트에서 직접 만지지 않는다.

## 음성 (M3 V6)

- 슬라이스는 `src/entities/voice`(feature 가 아니라 entity: V7 의 마이크 버튼(feature)·맵 링·사람 탭(widget)이 모두 읽어야 해서). `livekit-client` 는 이 슬라이스 안에서만 import(lint `no-restricted-imports`, `test/lint-boundaries.test.ts`). 실제로 쓰는 곳은 `api/livekit-room.ts` 하나이고 지연 로드 청크다(플래그가 꺼져 있으면 받지도 않음). 결정은 전부 `model/voice-session.ts`(LiveKit 없음, 가짜 `VoiceRoom`·`AudioOutput`·`InputDevices` 로 단위 테스트).
- 플래그 `VITE_FEATURE_VOICE`(`features.voice`, Ruling R17): 꺼져 있으면 `Providers` 가 세션을 만들지 않는다(`useVoice()` = `null`, 토큰 요청·LiveKit 연결 없음). `.env.development`·`.env.test` 에서 켬. 운영 이미지는 `apps/web/Dockerfile` 빌드 단계의 `ARG VITE_FEATURE_VOICE=true`/`ENV` 로 켬(M3 F1, 판정 R24, `.env.production` 금지 — `test/feature-flags.test.ts`).
- 수명: `app/voice-binding.ts` 가 월드에 묶는다. JoinWorld → Snapshot(`joining`→`joined`) 에서 `worldJoined`(토큰 `POST /api/voice/token` → `Room.connect(url, token, { autoSubscribe: false })`), 소켓 끊김 = `worldOffline`(fail closed, LiveKit 은 유지), 장소 이동 = `floorChanged`(월드 store 의 범위 키 `currentScopeKey` = `floor:<id>`/`studio:<id>` 가 바뀔 때. 작업실 출입은 문의 층 id 를 그대로 두므로 층 id 로 판단하지 않는다, M4 최종 리뷰 I1), 입장 거절·바인딩 해제(로그아웃·탈퇴·401·언마운트)·4409 = `leave`. `VoiceAudibleSet` 은 월드 store 의 `inCurrentScope` 가 참일 때만 넘긴다(층이면 floor_id, 작업실 방이면 studio_id·floor_id 비움). 토큰 401/403 → viewer 재확인, 404 → `unavailable`(서버 플래그 꺼짐), 나머지 → 백오프(429 는 `Retry-After` 이상, `ApiError.retryAfterMs`). LiveKit `DUPLICATE_IDENTITY` 는 다시 들어가지 않는다(다음 입장까지 `replaced`).
- 강제(Ruling R18/R19, V1 스파이크): 허용 목록 = 구독 = 최신 집합 S(대칭). 연결 전·직후·마이크 전에 `setTrackSubscriptionPermissions(false, [])`, 새 `version` 마다 S 허용 + S(개인 음소거 제외) 구독. 월드 끊김·(재)입장/층 이동 뒤 첫 집합 전·LiveKit 전체 재연결(`RoomEvent.Reconnecting`) 동안은 닫힘. 전체 재연결이 끝나면 그동안 월드 소켓이 살아 있었을 때만 현재 집합을 다시 건다(서버는 바뀔 때만 보내므로).
- 소리: 공유 `AudioContext` 하나, 사람마다 `MediaStreamSource(원본 트랙) → GainNode`(`lib/web-audio-output.ts`). 이득 = `distanceGain`(같은 방 1, 아니면 `clamp((leave-d)/(leave-full),0,1)`), 월드 store 위치로 100ms 마다(React 렌더 없음). 개인 음소거 = 이득 0 + 구독 해제, `localStorage` `loft.voice.muted.<내 userId>`. 입력 장치 `loft.voice.inputDevice`(사라지면 기본값).
- V7 이 쓰는 것: `useVoice()`(`enableMic`/`disableMic`/`selectInputDevice`/`setMuted`/`startAudio`, `store`), `useMicState()`(`off|pending|on|denied|unavailable|error`, 입장 때 off·R9), `useParticipantMic(id)`(off/on/speaking, 말하는 중은 나와 구독 중인 사람만·R10), `useCanPlaybackAudio()`(false 면 "소리 켜기"), `useInputDevices()`, `useIsMuted(id)`. 맵 링은 React 없이 `useVoice()?.store.subscribe` 로 `participants[id].level` 을 읽는다.
- 라이브 음성 e2e(V9, `e2e/live/voice.spec.ts`): 판정은 받은 소리로만 한다 — `rms(id)` 문턱(들림 > 0.05, 조용 < 0.005; 가짜 마이크는 `e2e/live/fake-tone.ts` 의 꾸준한 440Hz)과, 초기화 스크립트가 모든 `RTCPeerConnection` 의 inbound 오디오 `bytesReceived` 를 (연결, SSRC)별 최댓값으로 더한 값(사라진 수신기 포함). "안 들림"은 바이트가 1.5초 넘게 늘지 않음(조건 대기), 먼 제3자는 0 바이트. `subscribedIds()` 는 원함일 뿐이라 판정에 쓰지 않는다. 듣는 쪽은 **적대적 구독자**다: `__loftVoice.forceSubscribe(id)`(어댑터 `VoiceRoom.debug`, 세션의 구독 해제를 무시)로 발화자 트랙을 계속 원하게 해서, 바이트를 막는 것이 발화자의 허용 목록(SFU)뿐임을 확인하고 `publicationStatus(id).permission === "not_allowed"` 를 본다. 바이트 합은 (연결, stat id)별 증가분이라 다시 시작한 카운터도 센다. 화면 조작은 진짜 UI(마이크 버튼, 사람 탭 `⋯` → 차단). 헬퍼는 `e2e/live/voice-page.ts` 가 공유한다. 월드 소켓만 끊기는 경우(KI-024)는 `e2e/live/voice-world-drop.spec.ts` 가 `routeWebSocket` 으로 `/ws` 만 끊고·조용하게 하고·되살려 잰다(제품 훅 없음).
- e2e 훅(V9): production 빌드가 아니면(`clientEnv.isProduction` false: 개발 서버·hermetic·라이브 e2e) `window.__loftVoice` = `{ status(), mic(), subscribedIds(), allowedIds(), version(), rms(id), rmsAll(), gains(), forceSubscribe(id), publicationStatus(id) }`. `rms` 는 받은 소리(이득 전) `AnalyserNode` RMS(0..1), `allowedIds` 는 지금 SFU 에 건 허용 목록(`[]` = 닫힘).
- 화면(V7, 음성 컨트롤은 `features.voice` 뒤 — `app/voice-ui-flag.test.tsx`, `PeoplePanel.flag-off.test.tsx`; M20b 이후 친구·차단·신고 메뉴는 항상 제공): `features/mic-toggle`(`MicButton` 이모지 바 왼쪽, `M`=`event.code` KeyM·입력/모달 중 무시, 상태는 순수 함수 `micButtonView`, 거절·없음은 토스트 + `title`/`aria-describedby`; `StartAudioPill` 맵 위 오버레이), `features/report-user`(`ReportDialog`, 사유 4종·500자·기타 필수, 오류는 대화상자 안에. 행이 아니라 `openReport(target)` 스토어 + 홈의 `ReportDialogHost` 한 곳에 마운트: 상대가 층을 떠나거나 서랍이 닫혀도 유지), `entities/block`(`GET /api/me/blocks` TanStack Query, `useIsBlocked`·`useBlockUser(now)`·`useUnblockUser` 성공 시 캐시 patch + invalidate, `moderationErrorKey`: 429 → "잠시 후 다시 시도해 주세요"), REST 는 `shared/api/moderation`, MSW `createModerationMock`. 사람 탭 행: 마이크 아이콘(`role="img"`, 글자 없음) · 개인 음소거 표시(R22 `MutedMark`) · "차단됨" · `⋯` 메뉴(WAI-ARIA menu button, 내 행에는 없음, 아래 공간이 없으면 위로). 서랍의 Escape 는 서랍 DOM 안에서 난 것만(포털 대화상자의 Escape 는 대화상자만 닫음). 설정: `MicSection`(`voice.requestMicPermission()` = 권한만 묻고 트랙 즉시 해제, `refreshInputDevices()`), `BlockListSection`. 토스트는 `shared/ui/toast`(`showToast`, `<Toaster />` 는 홈에만). 맵 링은 `widgets/world-map/model/speaking-rings.ts`(음성 store `subscribe`, 나 + 구독 중인 사람만) → 엔진이 발밑 `live` 타원, `mapView().avatars[].speaking`.

## 플레이어

- SoundCloud 자동 재생 차단 감지: 준비 후 일정 시간(예: 1.5초) 안에 재생이 시작되지 않으면 클릭 유도 화면. 외부 원인 일시정지는 자동 재개를 시도한다. `[pfplay-web]`

## 테스트와 관측

- Vitest, 테스트 파일은 소스 옆(`*.test.ts`). 통합은 MSW. Playwright e2e 는 시나리오 선정 정책을 문서로 둔다. e2e 용 연결 상태 훅을 노출한다(`window.__LOFT_E2E__`). `[pfplay-web]`
- `recordClientEvent`(연결, 끊김, 재수화, 범위 밖 이벤트, 드리프트 보정, 디코딩 실패)를 처음부터 넣는다. 실시간 버그 진단에 결정적이었다. `[pfplay-web]`
- husky(`.husky/`): pre-commit 에 lint-staged(`lint-staged.config.js`: 스테이지된 `apps/web` 파일 eslint, `.proto` 변경 시 buf lint), pre-push 에 `pnpm -r typecheck` + `pnpm -r test`, commit-msg 에 commitlint.

## flaky 하지 않은 spec 쓰는 법 (M21, TD-039)

빨간 실행은 버그를 뜻해야 한다. 아래는 헬퍼·러너가 강제하거나 바로 쓸 수 있는 규칙만 적는다. 게이트 규칙은 `docs/KNOWN_ISSUES.md` KI-061, flake 표는 마일스톤 원장(M21: `.superpowers/sdd/2026-11-13-m21-test-stability/INV-report.md`).

- **준비는 관찰 가능한 상태로**, `apps/web/e2e/support`(`index.ts` 로 import, 자체 검사 `e2e/support-helpers.spec.ts`)의 헬퍼로 기다린다. 내비게이션 직후 첫 지도만 `FIRST_BOOT_MS`(15초, H 가 4 느린 코어 n=160 부팅으로 잼, max 9.4초) 예산을 갖고 그 뒤는 기본 5초다.
  - 월드: `gotoWorld`·`reloadWorld`(기대 `mapId`·내 아바타·선택적 카메라 정착), `waitForMap`, `waitForOwnAvatar`, `waitForPrompt`, `waitForHud`, `waitForCameraSettled`, `mapView`/`ownAvatar`(개발 훅 `mapStatus()`·`worldState()`).
  - 이동: `walkTo`(`clickVisibleMap` 직접 호출 대신, 구간별 경로 예산 `walkBudget`).
  - fixture·DOM 페이지: `gotoFixture`(준비 표식). 오디오: `waitForAudioReady`(`readyState`).
  - 가짜 `/ws`: `fakeWorld`(스냅샷·Ping 응답·`onClient`), 직접 라우팅하면 `answerPing`.
- **고정 대기 금지**: `waitForTimeout`, 고정 시간 poll, `isVisible()`/`count()` 처럼 기다리지 않는 조회로 분기하지 않는다. 분기는 `expect.poll` 이 관찰한 값으로 고른다.
- **시간은 가짜 시계로**: `freezeClock`(내비게이션 전 설치 → `pause()` 는 정수 `pauseAt`, 과거면 리드를 늘려 목표만 다시 계산 T20, 다른 오류는 바로 던짐) 또는 `setFixedTime` 뒤 `pauseFixedClock`, 그 다음 `page.clock.runFor`. 실제 타이머(토스트 수명, 프레임 수)를 Node poll 로 재지 않는다. 페이지 안 측정이 필요하면 페이지 안에서 잰다.
- **모든 un-stubbed `/api` 를 라우팅한다**: hermetic 의 백엔드는 닫힌 포트 9 라 빠진 스텁은 `ECONNREFUSED`/502 다(F29). 로그의 `ECONNREFUSED` 는 버그로 보고 스텁을 더한다(예: `/api/voice/token` 404).
- **국소 예산**은 그 자리 주석에 측정값(조건·n·max)이 있을 때만 바꾼다. 전역 timeout 증가, retries, `skip`/`fixme`, sleep, assertion 삭제·완화는 수정이 아니다.
- **스트레스 증거**: 느린 코어 4개(A725, 10-13)에 묶고 `--repeat-each=N` 으로 돌린다. e2e 는 컨테이너 러너의 `corepack pnpm e2e:hermetic --cpus 10-13 <spec…> --repeat-each=N`(`--cpuset-cpus`; 바깥의 `taskset` 은 컨테이너를 묶지 못한다). 호스트에서만 도는 것(vitest, 로컬 `playwright test`, `e2e:live`)은 `taskset -c 10-13`. 그 마일스톤 원장이 정한 slow4 잠금(이름은 마일스톤마다 다르다, 원장의 `gate.sh` 참고)을 잡고, 무거운 잠금도 필요하면 heavy → slow4 순서다(M21 T19: 순서가 거꾸로면 교착). 빠른·느린 코어가 섞인 집합의 결과는 증거가 아니다. 종료 기준의 제한 실행은 `0-3` 이다.
- **전체 실행은 컨테이너 러너로**: `corepack pnpm e2e:hermetic`(`--network none`, N1 `ERR_NETWORK_CHANGED` 없음), 기본 workers. 호스트 `playwright test` 는 국소 작업용이다.
- **라이브**: 기본은 출시 설정과 같다. opt-in(실제 SoundCloud 등)과 이유는 `apps/web/e2e/live/README.md` 표에만 둔다.

## M6 perform 검증과 화면

- perform 표시 mp3 는 공연자 유무와 무관하게 정밀 WebCodecs 경로다. LAME 메타+Chromium 529 샘플 지연을 정규화하고 반주/링이 같은 SongAnchor 를 쓴다. anchor 는 getOutputTimestamp 로 매핑하며 20ms 초과 이동을 양방향으로 적용한다. 출력 부분(`contextTime − performanceTime`)은 서로 다른 출력 도장 최근 셋의 중앙값이라 한 도장짜리 튐(Firefox 늦은 그래프 반복)은 기준점을 옮기지 않고, 시계 오프셋 재추정은 바로 반영한다(ADR-0017 보정, M21 P2). seek 는 서버 anchor 재정렬일 뿐 사용자 탐색이 아니다.
- 공연자 D=0, 청중은 해당 곡의 실제 D. 청중 링(Opus)과 정밀 mp3 반주의 연속 디코더는 전용 워커(`shared/lib/webcodecs` `createAudioDecoder`)에서 돈다: Chromium 디코더는 패킷마다 소유 스레드 이벤트 루프 한 바퀴가 필요해 바쁜 메인 스레드에서는 실시간 아래로 떨어진다. 워커에 AudioDecoder 가 없으면 메인 스레드로 대체한다(ADR-0017 M21 P3 보정). 디코더·워커 실패 시 링을 끄고 NetEq 를 복원한다. 개인 음소거/듣기 집합/연결 상태는 정렬 PCM 에도 적용한다. 마이크 상태 복원은 voice 의 공통 lease 를 사용하고 비동기 release 실패를 숨기지 않는다.
- 공연자와 청중의 지금 재생은 커버(없으면 LP) + 막대 비주얼라이저다(ADR-0023). 공연자에게는 작업실 패널 무대 바로 아래·탭 위의 작은 토크백 블록(둥근 `bg-bg p-3`, 최소 높이 없음)에 "토크백 받기" 스위치와 발화자 상태를 둔다. 차례 안내·패널 자동 열기(900px 미만 시트 펼침)·맵 캔버스와 H2b 안내는 유지한다. 토크백 버튼은 작업실 밖에서 숨기고, 공연이 없으면 이유 툴팁과 함께 비활성이다.
- F10 `e2e/live/perform.spec.ts` 는 실제 서버/LiveKit/MP3 정규화/최종 믹스를 잰다. dev-only `__loftPerformTest` 는 실제 반주 anchor 에 맞춘 합성 입력과 master 녹음용이다. 음향 보정 정확도/실기기 검증을 대신하지 않는다. 운영에서는 설치하지 않는다.

- R30: WebCodecs 입력 메타데이터는 제출 순서 FIFO + 출력 timestamp sanity check 로 대응한다. 네이티브 출력이 −1μs 반올림될 수 있어 exact timestamp Map 조회로 정상 PCM 을 누락하면 안 된다. 불일치는 카운트한 resync 로 관측하며 Opus 링과 mp3 정밀 플레이어 모두 같은 원칙이다.

## 월드 알림 배지

- `widgets/world-map/model/notification-badge.ts`의 `attachNotificationBadge`를 재사용한다. 대상 스프라이트의 실제 렌더 경계(투명 여백은 `bounds` 소스로 제외), 깊이, 파괴 이벤트와 표시 boolean/함수, visual, Phaser tween factory를 넘긴다. 기본 앵커는 왼쪽 위이며 네 모서리를 지원한다.
- 기존 렌더 패스에서 `update(zoom, reducedMotion)`를 호출한다. 화면 크기는 줌 2–4에서 고정, 깊이는 대상 +0.1, 1.4초 밝기/후광 맥동만 사용한다. 숨김·줄인 동작이면 tween을 파괴하고 줄인 동작은 최대 밝기로 정지한다. 대상/맵/씬 파괴 시 `destroy()`로 정리하며 별도 RAF 루프를 만들지 않는다.
- 현재 용도는 게시판 왼쪽 위 모서리의 `!` 배지뿐이다. 상호작용 프롬프트에는 배지나 여백을 넣지 않는다. 상세: `apps/web/src/widgets/world-map/README.md`.

## 월드 알림 위치 (M11b)

- 알림은 레이아웃 공간을 차지하지 않고 카메라 inset·서랍 자동 접기 계산에 절대 넣지 않는다.
- E/탭 결과는 대상의 상호작용 안내 위치에 2.4초 인월드 알약으로 표시한다(새 메시지로 교체, 줌 2–4 화면 글자 크기 고정, 이름표 회피). 숨긴 polite live region으로도 알린다. 서버 응답은 기억한 대상과 코드 계열이 일치할 때만 연결하고, 불명확하면 전역으로 보낸다.
- 전역 알림은 뷰포트 안전 영역 중앙의 반투명 overlay 하나만 표시한다. 상단 토스트 금지. **승인된 예외(M22 R20c, 목업 ①⑦):** 친구 작업실 공연 알림(`widgets/perform-alert` `PerformAlertToast`)만 셸 `overlay` 슬롯(데스크톱은 지도 영역 가운데 HUD 줄 바로 아래, 폰은 HUD 아래 전체 폭)에 뜬다. push 로 처음 본 살아 있는 `FRIEND_PERFORM_STARTED` id 에만, 한 번에 하나, 8초 뒤·✕·끝남에 닫힌다. 다른 종류에 이 자리를 쓰지 않는다. 버튼만 pointer-events를 받는다. 일시 메시지는 2.8초, 연결 복구 확인은 1.8초, 줄인 동작은 정지한다.
- 우선순위는 지속 연결 상태 → 가장 오래된 미확인 분양 결과 → 최신 일시 전역 알림이다. 분양 결과는 확인까지 유지하고, 가려진 일시 메시지는 이후 표시한다. 소리 켜기·공연 차례는 기존 상단 부유 컨트롤이다.
- 새 코드는 `entities/world/model/catalog.ts`의 문구와 `noticeKinds`를 함께 등록하고 분류 테스트에 추가한다. 상호작용 호출은 `rememberInteraction`으로 대상을 먼저 기록한다.

## M20b 출시 플래그 정리

작업실·재생·작업실 관리·친구·가방 라이브러리·기본 재생목록·작업실 디자인·작업실 공지는 항상 제공한다. 해당 웹 환경 플래그와 꺼짐 전용 업로드 그리드·단건 가방 추가 경로는 제거했다. 현재 가방은 `LibrarySongs`, 큐 추가는 `BagMultiSelect`를 쓴다. `voice`·`perform` 및 브라우저 능력·SoundCloud 대체 경로와 `/settings?tab=studio` 재지정은 유지한다.

작업실 관리 OFF 전용 문 아트와 UI는 제거했다(TD-037). 이후 추가된 `messages`·`studio-events`·`studio-neon` 웹 플래그와 LiveKit 설정 의존 `voice`·음성 및 브라우저 능력 의존 `perform`을 유지한다.

## M23 이벤트·이젤

- `entities/gathering`은 생성 OpenAPI 타입·API·쿼리 키·KST 표시·상태 계산·공유 `scheduleGatheringRefresh`를 소유한다. 목록은 HTTP `serverNow` 오프셋, 초대 단건 카드는 `entities/connection` 시계 오프셋을 사용한다. `nextChangeAt`/시작·끝 경계를 같은 스케줄러로 갱신하고 큰 지연은 setTimeout 한도 내 여러 구간으로 나누며 unmount 때 취소한다. `GatheringsChanged`와 재연결은 쿼리를 갱신한다.
- `features/manage-gathering`은 주인·관리자 편집기, 컴퓨터 **알리기**는 **공지·이벤트**다. 초대 카드는 보이는 동안만 단건 조회·타이머를 켠다. 계약은 `docs/adr/0032-studio-gatherings.md`와 ADR-0030 M23 절.
- `widgets/easel-board`는 2층 이상 문 앞 소개·큰 문 사진·사진 신고·이벤트/공지 창(폰 바텀 시트)이다. 이젤 `serverNow`/`nextChangeAt`은 상대 지연·이미 지난 경계 반복 방지로 처리한다. 공지 힌트 242는 양쪽 id 필드를 중복 제거하고 해당 이젤만 갱신하며 재연결은 전체를 갱신한다. events가 켜지면 기존 문 소개 말풍선을 대체한다. 공개 작업실에는 이젤이 없고 공지는 방 안에서만, 이벤트는 홀 게시판 이벤트 탭에서 본다(R33).
