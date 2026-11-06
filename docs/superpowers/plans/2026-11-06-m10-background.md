# M10 백그라운드 재생 안정화 구현 계획

> **에이전트 작업자용:** Orca 오케스트레이터가 단위마다 구현 워커(Codex) → 읽기 전용 리뷰 워커(Codex) → 수정 라운드(최대 5) → rebase merge PR(`Closes`)로 실행한다. 판정 번호(R1…)는 원장 `.superpowers/sdd/2026-11-06-m10-background/progress.md` 의 "Rulings" 를 가리키며, 계획과 다르면 원장이 우선한다.

**목표:** 안드로이드(삼성 인터넷 30 / 크롬 143 기반)에서 화면을 끄거나 브라우저를 뒤로 보내도 (1) 곡이 끝나면 다음 곡이 이어지고, (2) 연결이 끊겼다 붙어도 음악이 다시 나오며, (3) 앱으로 돌아온 내가 나 자신을 "자리 비움"으로 보지 않게 한다. 기준 코드는 운영 `bb42f02d`.

## 사용자에게 보이는 기본값 (먼저 읽기)

| 항목 | 기본값 | 근거 |
|---|---|---|
| 곡 사이 | 채널이 재생 중이면 곡과 곡 사이에 페이지가 소리 없는 상태로 남지 않는다(다음 곡 미리 준비, 리드 시간에는 무음 루프). 들리는 결과는 지금과 같다 | R3, R4 |
| 숨긴 상태의 다음 곡 | 타이머를 기다리지 않고 바로 시작한다(위치는 0 이상으로 자름). 돌아오면 타임라인에 다시 맞춘다 | R4 |
| SoundCloud 곡 사이 | iframe 하나를 계속 쓰고 `widget.load` 로 다음 곡을 연다(위젯이 깜빡이지 않음) | R5 |
| 멈춘 재생 | 돌아올 때(화면 켜짐·포커스·첫 터치·재연결·같은 상태 재수신) 재생해야 하는데 안 하고 있으면 다시 시작한다. 자동재생이 막혔으면 기존 "소리 켜기" 알약 | R6 |
| "이 곡을 재생할 수 없어요" | 일시적 실패(숨김 중 시간 초과 등)는 다시 시도한다. 계속 실패할 때만 다음 곡까지 표시 | R6, R7 |
| OS 오디오 포커스 | 전화·다른 앱 소리로 멈췄다가 돌아오면 다시 재생한다. 잠금 화면 재생/일시정지는 지금처럼 **내 음소거만** | R8 |
| 연결 감시 | 화면이 보일 때는 지금과 같다. 숨김 중에는 마지막 Pong 뒤 **45초** 지나야 끊긴 것으로 본다 | R9 |
| 내 "자리 비움" | 화면이 보이고 연결돼 있으면 나는 내 줄에서 "자리 비움"을 보지 않는다 | R10 |
| 다른 사람이 보는 나 | 백그라운드에서 음악을 듣고 있어도 **자리 비움** 그대로(M9 결정) | R11 |

## 전역 제약

- 타임라인 수식(`startedAt + D`)과 M6 공연 정밀 경로(48 kHz 공유 컨텍스트, `precise-mp3`)는 바뀌지 않는다. 보이는 상태의 재생 시점은 지금과 같아야 한다.
- 서버는 단일 인스턴스 액터 규칙(ADR-0002/0010)을 지킨다. 프로토콜 변경은 없다(필요하면 오케스트레이터에게 먼저 묻는다).
- 단위마다 루트 `corepack pnpm lint`·`typecheck`·`test`·`build`, 헤르메틱 e2e 전체, 바뀐 면을 건드리는 live 스펙. 서버를 건드리면 `cd apps/server && ./gradlew build integrationTest`. 전체 `e2e:live` 는 마지막에 한 번. 부하 실행 없음(R12).
- 숨김·정지 타이머 흉내: 단위 테스트는 가짜 타이머 + `document.visibilityState` 덮어쓰기, 헤르메틱은 `visibilitychange` 발생 + 시계 앞당기기.

## 단위와 병렬 웨이브 (R1, R2)

| 단위 | 내용 | 이슈 | 웨이브 |
|---|---|---|---|
| PLAN | 이 계획 | #273 | 0 |
| P1 | 끊김 없는 곡 전환(A) + SoundCloud 단일 iframe | #274 | 1 |
| P3 | 숨김 중 연결 감시(C) + 서버 종료 코드 로그 | #276 | 1 |
| P4 | 내 자리 비움 지우기(D) | #277 | 1 |
| P2 | 복구 `session.recover()`(B), 오디오 포커스, SoundCloud 시간 초과 | #275 | 2 (P1 병합 뒤) |

P1 과 P2 는 같은 파일(`playback-session.ts`, `audio-element-player.ts`, `soundcloud-player.ts`)을 크게 바꾸므로 차례로 한다.

## Task P1: 끊김 없는 곡 전환 (#274)

**Files:** `entities/playback/model/playback-session.ts`, `ports.ts`, `features/playback-player/lib/audio-element-player.ts`, `soundcloud-player.ts`, `app/playback-binding.ts`(작게), 테스트.

- [ ] 가짜 타이머 단위 테스트 먼저(RED): mp3→mp3 경계에서 이전 소스가 다음 소스가 들릴 때까지 남는다, 숨김 상태에서 다음 곡이 타이머 없이 시작한다, SoundCloud→SoundCloud 에서 iframe 이 다시 만들어지지 않는다(`widget.load` 호출).
- [ ] mp3: 다음 곡을 두 번째 `<audio>` 에 미리 불러 경계에서 바꾼다. 리드 시간·URL 가져오기 사이에는 무음 루프로 오디오 세션을 잡아 둔다.
- [ ] SoundCloud: iframe 하나, `widget.load(url, { callback })`. 컨테이너가 바뀔 때(`mount`)만 다시 만든다.
- [ ] 헤르메틱: 숨긴 상태에서 시계를 앞당겨 다음 곡이 시작되는지 확인. live `playback`·`playback-hall`·`perform`·`perform-ending`.
- [ ] 커밋 `fix(playback): keep audio alive across item transitions`.

## Task P2: 멈춘 재생 복구 (#275)

**Files:** `playback-session.ts`, `soundcloud-player.ts`, `audio-element-player.ts`, `media-session.ts`, `app/playback-binding.ts`·`app/realtime-connection.ts`(연결 지점만), 테스트.

- [ ] `session.recover()`: 재생해야 하는데 `playing` 이 아니면 — 시작 시각 지난 waiting → 바로 재생, blocked → 제스처 안에서 다시 시도하거나 "소리 켜기", unplayable·오래된 loading → 지금 위치로 다시 시작. 호출: visible, `pageshow`, `focus`, 첫 `pointerdown`, 소켓 재연결, 같은 버전 PlaybackState.
- [ ] SoundCloud READY/PLAY 시간 초과는 숨김 중 멈추고 보이면 다시 건다. 일시적 실패는 unplayable 로 굳지 않는다.
- [ ] `<audio>` 의 `pause`/`stalled`/`ended` 와 Media Session 처리로 OS 중단 뒤 복구.
- [ ] 단위(가짜 타이머)·헤르메틱(숨김→보임, 정지 타이머) + 새 live 스펙(재연결 후 재생 재개). live `playback`·`playback-hall`·`away`.
- [ ] 커밋 `fix(playback): recover stalled playback on return`.

## Task P3: 숨김 중 연결 감시와 종료 코드 로그 (#276)

**Files:** `shared/api/realtime/socket-client.ts`(+테스트), 서버 `RealtimeWebSocketHandler.afterConnectionClosed`(+테스트), `docs/KNOWN_ISSUES.md`(KI-024 갱신).

- [ ] 숨김 중에는 마지막 Pong 뒤 벽시계 45초로 판단하고, 판단 전에 쌓인 메시지를 먼저 처리한다. 보일 때 규칙(연속 2개 미응답)은 그대로.
- [ ] 서버: 닫힘마다 code, reason, 사용자 id 해시, 세션 나이를 한 줄 로그.
- [ ] 단위(가짜 타이머·숨김), 서버 테스트, live `world`·`away`·`intentional-exit`.
- [ ] 커밋 `fix(realtime): judge hidden sockets by wall-clock pong age`.

## Task P4: 내 자리 비움 지우기 (#277)

**Files:** 원인에 따라 `app/realtime-connection.ts`, `entities/world/model/world.ts`, 필요하면 서버 월드 액터의 away 처리, 테스트.

- [ ] 원인을 먼저 찾고 보고서에 적는다(스크린샷: 앱 앞, 홀, 내 줄 "자리 비움").
- [ ] 보이고 연결된 상태면 내 away 를 지운다(visible + 재연결 때 SetAway(false) 보장). 다른 사람에게는 M9 규칙 그대로(R11).
- [ ] 단위·헤르메틱 + live `away`·`intentional-exit`.
- [ ] 커밋 `fix(world): clear my own away state when I am back`.

## 마무리

최종 리뷰(Codex, 원본 diff) → 수정 웨이브 한 번 + 범위 재리뷰 → 전체 `e2e:live` 한 번 → 배포 잠금 받고 배포·스모크 → 삼성 인터넷 실기기 확인 목록을 기획자에게 → worktree 정리.

## Review Focus

1. 곡 경계·리드 시간·URL 가져오기 동안 소리 없는 구간이 없는가, 보이는 상태의 시작 시점이 그대로인가.
2. 복구가 반복 루프(재시작 ↔ 실패)를 만들지 않는가, 리스너 잠금(M9 R8)과 부딪히지 않는가.
3. 숨김 감시가 진짜 끊긴 소켓을 무한히 붙들지 않는가(45초 상한).
4. 내 away 지우기가 다른 사람에게 보이는 away 규칙(M9 R11/R18/R36)을 바꾸지 않는가.
