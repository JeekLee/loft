# M21 테스트 안정화 — 계획

- 날짜: 2026-11-13
- 마일스톤: GitHub "M21 테스트 안정화" (#27)
- 출발점: main 2c7fa419 (M20b 운영 배포)
- 원장: `.superpowers/sdd/2026-11-13-m21-test-stability/progress.md` (오케스트레이터 판정 T1… 이 이 계획보다 우선한다)
- 상환 대상: TD-039, KI-057·058·059·061 (원인이 밝혀지면 닫는다)

## 왜

사용자(2026-11-13): 새 기능보다 flaky 테스트를 먼저 고친다. M19–M20b 동안 hermetic(가끔 live) Playwright 실패가 돌 때마다 달라서(전체 6회 실행에 실패 6가지) 게이트를 다시 돌리고 R25 flake 경로를 써야 했다.
**목표: suite 를 믿을 수 있게 만든다. 빨간 실행은 진짜 버그를 뜻해야 한다.**

## 목표

1. **인벤토리**: 기본 workers(2)로 전체 hermetic 을 반복 실행하고(부하 조건 포함) 실패마다 trace 를 남긴다. 과거 기록과 합쳐 `spec:line → 증상 → 근본 원인 → 수정` 표를 만든다.
   - 근본 원인 분류: (a) 테스트 쪽 준비 대기, (b) 공유 fixture/하네스, (c) 포트·DB·저장소·시계 경합, (d) 진짜 제품 race.
2. **근본 원인을 고친다. 증상을 가리지 않는다.**
   - `apps/web/e2e/support/` 에 공용 준비 헬퍼를 둔다: 월드 소켓 연결, 기대 mapId 의 첫 지도 준비, 내 아바타 배치, HUD·패널 마운트, 프롬프트 표시, 오디오 요소 준비. 준비 전에 동작하는 spec 마다 suite 전체에 적용한다.
   - 고정 sleep(`waitForTimeout`)과 고정 시간 poll 을 이벤트·상태 대기로 바꾼다.
   - 공유 상태를 격리한다: 테스트별 데이터, 포트, 저장소, 시계.
   - 진짜 제품 race 는 제품 코드에서 고치고 단위마다 테스트를 붙인다.
3. **live suite**: perform·SoundCloud 부터 같은 방식으로 고친다. 외부 제공자(SoundCloud 실서비스, 실제 마이크)가 필요한 spec 은 결정적으로 만들거나 명시적 opt-in 으로 두고 이유를 적는다. `e2e:live` 는 의미를 잃지 않는다.
4. **게이트**: 안정되면 게이트 스크립트를 기본 workers 로 되돌린다. R25 flake 경로를 없앤다. KI-061 과 `loft-kit` 게이트 템플릿을 고친다. `.claude/skills/loft-frontend/SKILL.md` 에 "flaky 하지 않은 spec 쓰는 법"을 짧게 남긴다.
5. **종료 기준(구속력 있음)**: 최종 main 에서
   - 기본 workers 로 전체 hermetic **3회 연속 green** + 중간 CPU 제한(아래 정의) 아래 1회 green;
   - 전체 `e2e:live` **2회 연속 green** (opt-in spec 은 빼고 목록을 남긴다).
   - 그 뒤 TD-039 와 관련 KI 를 닫는다.

## 금지

- 전역 timeout 을 올리는 것을 수정으로 삼지 않는다. 실패를 가리려고 retries 를 넣지 않는다. 제품 검증(assertion)을 지우지 않는다.
- 근거 있는 국소 예산 변경은 허용한다. 그 자리에 주석으로 이유를 적고 단위 보고서에 남긴다.
- `test.skip`/`fixme` 로 흔들리는 시나리오를 숨기지 않는다(외부 제공자 opt-in 은 목표 3 의 규칙으로만).

## 실행 조건 정의

- **기본 workers**: `playwright.config.ts` 의 값(2). `--workers` 덮어쓰기 없음.
- **CPU 제한**: 실행 전체를 `taskset -c` 로 묶는다. 가벼운 제한 = 8코어(`0-7`), **중간 제한 = 4코어(`0-3`)**. 이 호스트는 20코어다. 재현 가능한 조건이라 합성 stress 대신 쓴다.
- 무거운 실행(전체 hermetic, `e2e:live`, root test/build, Gradle)은 `flock /tmp/loft-m21-heavy.lock` + 공용 `heavy.sh` 아래에서만 한다. 병렬 무거운 실행 자체가 flake 원인이기 때문이다.
- 국소 hermetic 실행(3개 spec 이하, `--workers=1`)은 잠금 없이 해도 되지만 단위마다 다른 `LOFT_E2E_PORT` 를 쓴다(포트 경합 방지).
- 실패 증거: `--trace=retain-on-failure` 와 `--output=<원장 경로>`.

## 단위와 순서

| 단위 | 범위 | 게이트 |
|---|---|---|
| PLAN | 이 문서 | 문서만 |
| INV | 인벤토리·진단. 코드 변경 없이 원장에 flake 표와 근본 원인, 수정 단위 제안을 남긴다. 기준선: 오케스트레이터의 main 실행(기본 3회, 8코어·4코어 각 1회)과 과거 기록. 필요하면 반복·제한 실행과 live 기준선 2회 | 없음(보고서) |
| H | 공용 준비 헬퍼 `e2e/support/` 와 기존 `hermetic-fixtures.ts`·`shell.ts`·`computer-navigation.ts`·`pong.ts` 정리, 헬퍼 자체의 결정성 증명, 첫 spec 묶음에 적용 | root, 전체 hermetic |
| A1…An | 헬퍼를 나머지 spec 묶음에 적용하고 sleep·고정 poll 을 상태 대기로 바꾼다. 묶음은 파일이 겹치지 않게 INV 결과로 나눈다 | root, 전체 hermetic |
| P1…Pn | INV 가 찾은 진짜 제품 race 마다 하나(제품 코드 + 단위 테스트 + 해당 e2e) | root, 전체 hermetic (+ server build·IT, 서버를 바꾸면) |
| L | live suite: perform·SoundCloud·그 밖에 흔들린 live spec, opt-in 정리와 이유 | root, 전체 `e2e:live` |
| G | 게이트·문서: R25 경로 제거, KI-061·TD-039 갱신, `loft-frontend` 스킬의 non-flaky spec 규칙, `playwright.config.ts` 주석 | root |
| FINAL | 최종 리뷰 수정 한 번, 종료 기준 실행 | 종료 기준 |

순서: PLAN → INV → H → (A1…An ∥ P… ∥ L, 파일이 겹치지 않을 때만, 동시 4개 이하) → G → 최종 리뷰 → FINAL → 종료 기준 실행.
INV 결과에 따라 단위를 더하거나 합치는 것은 원장 판정(T…)으로 한다.

## 단위 게이트와 flake

- 단위마다 root(`lint`·`typecheck`·`test`·`build`) + **기본 workers 전체 hermetic** 을 통과해야 merge 한다. 서버를 바꾸면 `./gradlew build integrationTest --no-daemon` 도 돈다.
- M21 동안 R25 flake 경로(≤2 실패 → 격리 ×3)는 쓰지 않는다. 전체 실행이 빨갛면 원인을 진단한다. 이미 INV 표에 있고 아직 고치지 않은 다른 단위 몫의 실패는 그 행을 가리키며 기록하고(`runs.tsv`), 그 단위의 실패로 따지지 않는다. 표에 없는 새 실패는 INV 표에 더하고 진단한다.
- CI 는 계속 꺼 둔다(TD-002).

## 헬퍼 원칙 (H 가 구체화한다)

- 준비는 **관찰 가능한 상태**로 판단한다: `window.__LOFT_E2E__` 의 `mapView()`(mapId, 카메라, 내 아바타), 소켓 연결 상태, DOM 의 HUD·패널·프롬프트, 오디오 요소의 `readyState`. 내부 엔진을 직접 만지지 않는다.
- 내비게이션 직후의 첫 지도 준비만 기존 `waitForFirstMap` 처럼 넉넉한 국소 예산을 가진다(엔진 lazy 로드). 그 뒤 동작의 대기는 기본 예산을 쓴다. 예산을 바꾸면 이유를 주석에 적는다.
- 가짜 `/ws` 는 공용 하네스에서 Ping 에 답하고 스냅샷을 보낸다. 각 spec 의 고유 시나리오(이벤트 순서)는 spec 에 남긴다.
- 시간에 기대는 spec 은 Playwright clock(`page.clock`) 또는 명시적 상태 대기를 쓴다.

## live 원칙 (L)

- SoundCloud 는 기본 실행에서 하네스의 가짜 제공자(`LOFT_E2E_SOUNDCLOUD_FAKE`)로 결정적이게 만들고, 실서비스가 필요한 검증은 opt-in 으로 남긴다.
- 실제 마이크·여러 브라우저의 오디오 시계에 기대는 perform 측정은 원인을 추적한다. 측정 판정 기준은 완화하지 않는다. 결정적으로 만들 수 없으면 opt-in 으로 두고 이유와 대체 검증을 적는다.
- opt-in 목록과 이유는 `apps/web/e2e/live` 의 README 또는 스킬 문서에 둔다.

## 전역 제약

- 제품 코드를 바꾸는 단위(P…)만 배포를 부른다. 테스트만 바꾸면 배포하지 않는다.
- Flyway 변경은 예상하지 않는다. 다음 ADR 이 필요하면 0030.
- 공유 hot file(`hermetic-fixtures.ts`, `playwright.config.ts`, i18n)은 작은 추가 diff 로만 바꾼다.

## Review Focus

- 고친 것이 원인인가, 증상 가리기인가(timeout 증가·retry·assertion 삭제·skip 이 숨어 있지 않은가).
- 준비 대기가 관찰 가능한 상태에 기대는가, 우연한 타이밍에 기대는가.
- 예산 변경마다 이유가 적혔는가.
- 제품 race 수정에 실패하던 테스트(RED)가 있는가.
- 게이트 규칙과 문서(KI-061, TD-039, 스킬)가 실제 스크립트와 맞는가.
