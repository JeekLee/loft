# ADR-0006: 프론트엔드 FSD 구조와 상태 소유

- Status: Accepted (2026-11-04)
- 근거: 설계 문서 §8, §10.2, §14.5

## Context

`apps/web` 은 React + Vite SPA(SSR 없음)이고, 맵은 Phaser 3 캔버스, 음성은 `livekit-client` 다. 서버 데이터는 REST(큐, 업로드 목록, 프로필)와 WebSocket 실시간 상태(위치, 출입, 주인, 잠금, 재생 시계, 말하는 중) 두 경로로 온다.

pfplay-web 에서 겪은 문제:
- FSD 를 문서로만 정해 위반이 쌓였다. `[pfplay-web: 미강제로 위반 누적]`
- 디자인 토큰을 Tailwind 임의값으로 우회했다. `[pfplay-web: 우회 다수]`
- 같은 데이터(큐/DJ)를 두 곳에 보관해 어긋났다. `[pfplay-web: 큐/DJ 중복 보관]`
- 이벤트 처리기 누락, 자주 바뀌는 상태 때문에 React 렌더가 과도했다. `[pfplay-web ADR-002, TD-011, TD-013]`

## Decision

**구조**
- FSD 레이어 `app / pages / widgets / features / entities / shared`. 슬라이스는 `index.ts` 로만 노출하고 `@/` 절대경로를 쓴다.
- 레이어·슬라이스 경계는 첫 커밋부터 lint(`eslint-plugin-boundaries`)로 **error** 강제.
- API 는 함수형 모듈. 서비스 클래스와 데코레이터는 쓰지 않는다. `[pfplay-web ADR-005/007]`
- `import.meta.env` 직접 접근 금지, `shared/config/client-env.ts` 를 거친다.
- 문자열은 i18n 키로만(JSX 문자열 리터럴 lint 금지), 검증된 라이브러리(i18next 등)를 쓴다. `[pfplay-web ADR-006]`
- 색·간격·글꼴·반경은 `shared/ui/tokens` 가 유일한 출처. Tailwind 임의값은 lint 로 금지.

**상태 소유 — 같은 데이터를 두 곳에 두지 않는다**
- REST 로 가져오는 서버 데이터(큐, 업로드 목록, 프로필)는 **TanStack Query** 가 소유한다. WebSocket 이벤트가 오면 캐시를 직접 patch 하고, 정보가 부족하면 invalidate 한다.
- 실시간 상태(위치, 출입, 주인, 잠금, 재생 시계, 말하는 중)는 **Zustand** 가 소유한다.
- 공간 단위 store 는 Provider 와 함께 생성·파괴한다. 셀렉터 훅 + `useShallow` 가 기본. `[pfplay-web ADR-001, TD-009/013]`
- 이벤트 처리기는 `Record<EventCase, Handler>` 로 만들어 누락을 컴파일 에러로 만든다. 처리기 안에서는 `store.getState()` 로 그 시점 상태를 읽는다.
- 소켓 클라이언트는 "원하는 구독 집합"을 단일 출처로 두고, 재연결 시 그것으로 맞춘 뒤 스냅샷을 받는다. 재연결은 지수 백오프 + jitter(상한 30초, 연결 뒤 첫 Pong 에서 시도 횟수 0).

**Phaser 격리**
- Phaser 는 맵 위젯 안에서만 import 한다(lint). React 와는 Zustand store 와 이벤트로만 통신한다.
- 위치처럼 자주 바뀌는 상태는 React 렌더를 거치지 않고 Zustand `subscribe` 로 Phaser 에 직접 반영한다.

## Consequences

- 경계 위반, 토큰 우회, env 직접 접근, 문자열 리터럴은 lint 단계에서 막힌다(커밋 훅의 lint-staged, merge 전 로컬 `pnpm lint`. CI 는 모든 마일스톤(M6) 이후까지 꺼 둠, `docs/TECH_DEBT.md` TD-002).
- 상태의 주인이 정해져 있어 "이 값은 어디서 바꾸나"가 분명하다. 대신 WebSocket 처리기가 Query 캐시와 Zustand 양쪽을 알아야 한다.
- 처음부터 i18n 키와 토큰을 쓰므로 초기 화면 작업이 조금 느리다.
- Phaser 를 맵 위젯 밖으로 꺼내 쓰고 싶어지면 이 ADR 을 먼저 고친다.
