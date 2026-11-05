# M9 SoundCloud 전환과 모바일 구현 계획

> **에이전트 작업자용:** 이 계획은 Orca 오케스트레이터가 단위마다 구현 워커(Codex) → 읽기 전용 리뷰 워커(Codex) → 수정 라운드(최대 5) → rebase merge PR 로 실행한다. 단계는 체크박스(`- [ ]`)로 추적한다. 판정 번호(R1…)는 원장 `.superpowers/sdd/2026-11-05-m9-soundcloud-mobile/progress.md` 의 "Rulings" 를 가리킨다.

**목표:** YouTube 를 완전히 걷어 내고 음원 출처를 **SoundCloud 링크 + 업로드 mp3** 둘로 줄인다. 안드로이드 크롬 휴대폰에서 화면을 꺼도 음악과 음성이 이어지고, 잠깐 나가도 "자리 비움"으로 남으며, 작은 화면에서 쓸 수 있게 한다.

## 사용자에게 보이는 기본값 (먼저 읽기)

| 항목 | 기본값 | 근거 |
|---|---|---|
| 음원 출처 | SoundCloud 트랙 링크, 업로드 mp3. **YouTube 없음** | 사용자 결정 |
| 기존 YouTube 곡 | 배포 때 큐·홀에서 모두 삭제(Flyway) | 사용자 결정 |
| SoundCloud 링크 | `soundcloud.com/<아티스트>/<트랙>` (모바일·`on.soundcloud.com` 짧은 링크 허용). 세트·플레이리스트·좋아요·사용자 페이지·비공개(시크릿 링크 포함)는 "이 링크는 추가할 수 없어요" | R5 |
| 곡 길이 | 추가하는 사람 브라우저의 위젯이 잰다. 1초–20분 | R6 |
| Go+ 미리듣기 곡 | 추가할 때 "미리듣기만 되는 곡이라 추가할 수 없어요". 듣는 쪽에서 미리듣기로만 나오면 "미리듣기만 가능한 곡"을 보이고 다음 곡까지 조용히 | R6 |
| 지금 재생 (SoundCloud) | SoundCloud 위젯(작은 클래식 플레이어)을 그대로 보이고 클릭은 막는다. 아래에 "SoundCloud에서 듣기 · <아티스트>" 링크 | R7, R8 |
| 듣는 사람 조작 | 볼륨·음소거만. 위젯에서 멈추거나 넘기면 서버 위치로 되돌린다 | R8 |
| 홀 플레이리스트 | **빈 상태로 시작**. 관리자가 관리자 화면에서 SoundCloud 링크나 mp3 를 넣는다. 시드 곡과 시더는 없다 | R16 |
| 백그라운드 재생 | 화면을 끄거나 다른 앱으로 가도 작업실·홀 음악(SoundCloud, mp3)과 음성이 이어진다 | R9 |
| 잠금 화면 | 곡 제목·아티스트·커버. 재생/일시정지 버튼 = **내 음소거만** (공유 재생에 영향 없음) | R10 |
| 자리 비움 | 탭을 숨기거나 연결이 끊기면 아바타와 사람 목록에 "자리 비움". **10분** 뒤에 나간 것으로 처리. 자리·좌석·작업실은 유지 | R11 |
| 돌아오면 | 다시 붙고 지금 곡 위치로 맞춘다 | R12 |
| 휴대폰 화면 | 폭 767px 이하 또는 높이 500px 이하. 패널은 아래 시트(세로)/옆 서랍(가로), 창은 전체 화면, 터치 대상 44px. 모양은 사용자가 승인한 S0 목업을 따른다 | R15 |
| 이동 | 탭해서 이동(있음). 가상 조이스틱 없음 | R13 |
| 휴대폰에서 공연 | 듣기·토크백·큐 추가는 된다. 공연 시작은 "공연은 PC에서 해 주세요" | R14 |
| 아이폰 | 지금처럼 크롬 계열 전용 안내(ADR-0016) | 사용자 결정 |

**구조:** 서버 재생 BC(`apps/server/playback/*`)에 SoundCloud 출처를 더하고 YouTube 를 뺀다. 웹은 `features/playback-player` 에 SoundCloud 위젯 어댑터를 더하고 mp3 일반 재생을 Web Audio 밖으로 뺀다. 월드 BC 에 "자리 비움" 상태를 더한다(프로토콜 추가만). 휴대폰 레이아웃은 기존 게임 셸(`widgets/world-layout`, `game-hud`, `quick-bar`, 창)에 반응형 분기를 더한다.

**기술:** Java 21 + Spring Boot 3(BC 별 모듈, ADR-0011), Flyway, Protobuf(`packages/protocol`), React + Vite + FSD, SoundCloud Widget API(`https://w.soundcloud.com/player/api.js`, `SC.Widget`), Media Session API, Vitest, Playwright(안드로이드 기기 에뮬레이션 `devices['Pixel 7']`).

## 전역 제약

- 출처는 갈아끼울 수 있는 구조를 유지한다(설계 §5.2). `PlaybackSource`/`ItemSource` 는 SOUNDCLOUD 와 UPLOAD 만 남는다. YouTube enum 번호 1 은 `reserved` 로 남기고 다시 쓰지 않는다.
- 프로토콜 oneof 새 번호는 **150–179**(R3). 병합된 필드 번호를 바꾸지 않는다. 새 enum 값 `PLAYBACK_SOURCE_SOUNDCLOUD = 3`.
- Flyway 는 rebase 직전에 다음 빈 번호를 쓴다(병렬 규칙 2). 병합된 마이그레이션은 고치지 않는다.
- 오류 코드는 기존 `PLY-` 다음 빈 번호를 쓰고 `docs/NAMING.md` 에 등록한다.
- 서버는 SoundCloud API 키를 쓰지 않는다. 바깥 호출은 공개 oEmbed 하나뿐이며 시간 제한·재시도 규칙은 기존 YouTube 클라이언트(R34)와 같게 한다.
- 단일 인스턴스 액터 규칙(ADR-0002/0010)과 seq·스냅샷 규칙(`loft-realtime`)을 지킨다. 자리 비움은 액터 상태 하나와 `PresenceUpdated` 로만 알린다.
- perform 은 **mp3 + LRC 전용**, 공유 48 kHz 컨텍스트 경로를 그대로 쓴다. 일반 재생만 Web Audio 를 거치지 않는다(R9).
- UI: FSD, 문구는 i18n, Midnight Studio 토큰과 Galmuri/Pretendard, 대비 4.5:1, 키보드·포커스. 휴대폰 터치 대상 44px. UI 설계·구현 워커와 리뷰어는 UI UX Pro Max 스킬을 UX·접근성·반응형 점검에 쓴다(팔레트·글꼴 추천은 따르지 않는다).
- 설계 문서와 `docs/superpowers/specs/assets/` 에 없는 UI 는 먼저 묻는다: 휴대폰 레이아웃은 S0 목업 승인 뒤에만 구현한다.
- 테스트 관문(사용자 규칙): 스타일만 바꾸면 루트 lint/typecheck/test/build. 수정 라운드는 루트 검사 + 헤르메틱 e2e + 바뀐 화면을 건드리는 live 스펙만. 전체 `e2e:live` 는 마일스톤 끝에 한 번. 부하 실행은 실시간·타임라인 동작을 바꾸는 단위(S4)만.
- 기능 플래그는 쓰지 않는다(R2). 단위마다 main 이 그대로 배포 가능해야 한다: S1 이 SoundCloud 를 넣은 뒤에 S2 가 YouTube 를 뺀다.
- CI 는 켜지 않는다(TD-002).

## 병렬 웨이브

- **웨이브 1(지금, 동시 5개):** S0 목업 ∥ S1a 서버 ∥ S1b 웹(합의된 계약) ∥ S3 백그라운드 mp3·Media Session ∥ S4 자리 비움. 한 단위의 리뷰는 다른 단위 구현 중에 돈다.
- **웨이브 2:** S2(YouTube 제거)는 S1a·S1b 병합 뒤 — 같은 서버 서비스·프로토콜 enum·곡 추가 대화상자·지금 재생 파일을 지우고 고치므로 실제 파일 충돌. S5(휴대폰 레이아웃)는 S0 사용자 승인 뒤 — 설계에 없는 UI 는 먼저 묻는다는 규칙.
- **웨이브 3:** S6 마무리, 최종 리뷰, 전체 e2e 1회, 배포.
- 동시에 살아 있는 워커는 약 5개까지(빌드·e2e 경합).

## Review Focus

1. **리스너 잠금 루프:** 위젯 PAUSE/SEEK 이벤트로 되돌릴 때 우리가 부른 `seekTo`/`play` 가 다시 이벤트를 내도 무한 반복하지 않아야 한다 → S1b 의 어댑터 테스트가 "스스로 시작한 동작" 표시를 고정한다.
2. **YouTube 잔재 0:** 코드·설정·CSP·i18n·테스트·문서·OpenAPI 에 `youtube`/`ytimg`/`LOFT_YOUTUBE_API_KEY` 가 남지 않는다(역사 기록인 ADR·지난 계획·지난 보고서는 예외) → S2 가 `rg -i youtube` 결과를 보고서에 붙인다.
3. **데이터 마이그레이션 안전:** YouTube 항목 삭제 뒤 큐 `position` 유일 제약과 지금 재생 중인 채널이 깨지지 않는다 → S2 가 Testcontainers IT 로 "YouTube 항목이 섞인 큐 → 마이그레이션 → 남은 항목 순서 유지"를 고정한다.
4. **백그라운드 mp3:** 일반 재생 `<audio>` 가 `createMediaElementSource` 를 거치지 않고, perform 경로는 그대로 거친다 → S3 단위 테스트.
5. **자리 비움과 정원·좌석·음성:** 자리 비움 사람은 10분 동안 좌석·정원·작업실 청중에 남고, 10분 뒤 한 번만 나가며, 그 전에 돌아오면 `PresenceJoined/Left` 없이 이어진다 → S4 의 액터 테스트와 IT.
6. **휴대폰 레이아웃:** 시트·서랍을 닫아도 재생 인스턴스가 유지되고(M8 Review Focus 2), 데스크톱(≥768px·높이 >500px) 화면은 바뀌지 않는다 → S5 의 시각 비교와 테스트.

---

## Task S0: 휴대폰 레이아웃 목업과 승인 (#247)

레포 코드는 바꾸지 않는다. 목업은 원장 폴더 `mockups/` 에 두고, 승인된 PNG 는 S5 가 `docs/superpowers/specs/assets/m9/` 로 옮긴다.

- [ ] 실제 앱 스크린샷 위에 정적 HTML/CSS 목업: 세로(412×915, Pixel 7) 홀·작업실·패널 시트 열림/닫힘·창(설정·인벤토리) 전체 화면, 가로(915×412) 홀·작업실, 자리 비움 표시(아바타·사람 목록), 공연 안내, SoundCloud 지금 재생.
- [ ] PNG 렌더(기기 배율 1 과 2.625), README(한국어): 어디로 무엇이 갔는지, 터치 대상, 대비.
- [ ] 기획자를 통해 사용자 승인.

## Task S1a: SoundCloud 출처 — 서버와 프로토콜 (#248)

**Files:**
- Create: `apps/server/playback/playback-domain/.../model/SoundCloudUrl.java`(모양 검사·정규화), `playback-app/.../port/SoundCloudMetadata.java`, `playback-infra/.../soundcloud/*`(oEmbed 클라이언트), Flyway `V<next>__playback_soundcloud.sql`(check 제약에 `SOUNDCLOUD`, `source_url varchar(512)` 추가), `docs/adr/0018-soundcloud-source.md`
- Modify: `ItemSource`, `QueueItem`, `QueueService`, `HallPlaylistService`, `ItemView`, 요청·응답 DTO(`QueueAddRequest`, `HallAddRequest`, `PlaybackItemResponse` 에 `sourceUrl`), `packages/protocol/proto/loft/v1/playback.proto`(`PLAYBACK_SOURCE_SOUNDCLOUD = 3`, `PlaybackItem.source_url`), 생성 코드, `openapi/loft-api.json`, `PlaybackErrorCode`, `docs/NAMING.md`, `application.yml`(oEmbed 시간 제한)
- Test: `SoundCloudUrlTest`, oEmbed 클라이언트 테스트(가짜 HTTP), `QueueServiceIT`, `PlaybackApiIT`, `PlaybackProtocolRoundTripTest`, `packages/protocol/test/playback.test.ts`

**Interfaces (Produces, S1b 가 쓴다):**
- 큐 추가 `POST …/queue` 와 홀 추가: `{ source: "SOUNDCLOUD", url: "<사용자가 붙인 링크>", durationMs: <위젯이 잰 값> }`. 응답 항목 `{ source: "SOUNDCLOUD", sourceRef: "<트랙 숫자 id>", sourceUrl: "<정규 permalink>", title, thumbnailUrl, durationMs, … }`.
- WS `PlaybackItem`: `source = PLAYBACK_SOURCE_SOUNDCLOUD`, `source_ref` = 트랙 숫자 id, `source_url` = permalink, `thumbnail_url` = oEmbed 썸네일(`i1.sndcdn.com`).
- 오류: 모양이 틀림·세트·사용자 페이지·시크릿 = "이 링크는 추가할 수 없어요"(PLY-0xx), oEmbed 404/403 = 비공개·없음(같은 문구), oEmbed 장애 = 일시 오류(기존 PLY-011 처럼 재시도 안내).

- [ ] **첫 커밋 = 프로토콜만**: `PLAYBACK_SOURCE_SOUNDCLOUD = 3`, `PlaybackItem.source_url`, 생성물, `packages/protocol/test` — `feat(protocol): add the SoundCloud playback source`. S1b 가 cherry-pick 한다.
- [ ] URL 규칙 테스트 먼저(RED): 허용 `https://soundcloud.com/a/b`, `m.soundcloud.com`, `www.`, 쿼리·조각 제거; 거절 `/a/sets/x`, `/a`, `/a/likes`, `/a/b/s-xyz`, 다른 호스트. `on.soundcloud.com/<code>` 는 서버가 리다이렉트 한 번만 따라가 다시 검사(호스트 화이트리스트).
- [ ] oEmbed 클라이언트(GREEN): `https://soundcloud.com/oembed?format=json&url=<정규 URL>` → title, author_name, thumbnail_url, html 의 `api.soundcloud.com/tracks/<id>`(없으면 거절).
- [ ] 큐·홀 추가에 SoundCloud 경로, 길이 1초–20분 필수(R6), 출처별 제한 그대로(50곡, 5곡/사람, 비율 제한). perform 은 UPLOAD 만.
- [ ] 프로토콜·OpenAPI 갱신, `corepack pnpm --filter @loft/protocol build` 생성물 커밋.
- [ ] ADR-0018(SoundCloud 출처, oEmbed·키 없음, 위젯 길이, 표시·출처 표기 판정 R5–R8).
- [ ] `cd apps/server && ./gradlew build integrationTest`, 루트 lint/typecheck/test/build.
- [ ] 커밋 `feat(playback): accept SoundCloud track links`.

## Task S1b: SoundCloud 출처 — 웹 플레이어와 곡 추가 (#249)

S1a 와 **동시에** 시작한다. 위 S1a 의 Interfaces 계약에 맞춰 MSW 목으로 일한다. S1a 의 **첫 커밋은 프로토콜만**(`playback.proto` + 생성물)이고 S1b 는 오케스트레이터가 알려 주면 그 커밋을 cherry-pick 한다. 생성 코드를 손으로 고치지 않는다. `schema.d.ts` 는 S1a 병합 뒤 rebase 때 S1a 의 OpenAPI 로 다시 생성한다(R1). 숨김 상태에서 위젯 오차 보정을 완화하는 것(백그라운드 SoundCloud)도 여기서 한다.

**Files:**
- Create: `apps/web/src/features/playback-player/lib/soundcloud-api.ts`(api.js 한 번만 로드), `soundcloud-player.ts`(위젯 어댑터), `apps/web/src/features/queue-add/model/soundcloud-url.ts`, `soundcloud-preview.ts`(숨은 미리보기 위젯으로 길이·Go+ 판정)
- Modify: `features/playback-player/index.ts`, `entities/playback/model/{types,ports,playback-session}.ts`(출처 SOUNDCLOUD), `widgets/now-playing/ui/NowPlaying.tsx`(위젯 + 출처 표기 링크 + 클릭 가림막), `features/queue-add/ui/QueueAddDialog.tsx`("SoundCloud 링크" 입력), `pages/admin/ui/HallPlaylistTab.tsx`("SoundCloud 링크 추가"), `shared/api/playback/*`, `shared/api/http/schema.d.ts`, MSW 목(`shared/api/mocks/playback.ts`), `nginx/security-headers.conf`(+`test/security-headers.test.ts`): `script-src https://w.soundcloud.com`, `frame-src https://w.soundcloud.com`, `img-src https://i1.sndcdn.com`(필요한 sndcdn 호스트), i18n `ko.json`
- Test: 어댑터 단위 테스트(가짜 `SC.Widget`), `QueueAddDialog.test.tsx`, `NowPlaying.test.tsx`, `HallPlaylistTab`/`PlaybackAdmin.test.tsx`, 헤르메틱 `e2e/playback-panel.spec.ts`(가짜 위젯)

**Interfaces:** 어댑터는 기존 플레이어 포트(`entities/playback/model/ports.ts`)를 구현한다: load(트랙) → `seekTo`/`play`/`pause`/`setVolume`, `getPosition` 으로 오차 측정(M5 R7: 1초마다, 0.2초 넘으면 seek, seek 뒤 3초 조용히), READY/PLAY/PAUSE/SEEK/FINISH/ERROR 이벤트. 위젯 URL: `https://w.soundcloud.com/player/?url=https%3A//api.soundcloud.com/tracks/<id>&auto_play=false&visual=false&show_comments=false&show_user=true&show_reposts=false&show_teaser=false&hide_related=true&sharing=false&buying=false&download=false&single_active=false`.

- [ ] 어댑터 테스트 먼저(RED): 타임라인 위치로 seek 후 재생, 우리가 시작하지 않은 PAUSE/SEEK 은 되돌림(R8), 스스로 부른 동작은 무시, 오류 시 "이 곡을 재생할 수 없어요" + 곡 길이만큼 조용히, 미리듣기(SNIP)면 "미리듣기만 가능한 곡".
- [ ] 곡 추가 대화상자: 링크 → 클라이언트 모양 검사 → 숨은 미리보기 위젯으로 길이·`policy` 확인 → 서버 추가. SNIP·길이 범위 밖은 대화상자에서 거절.
- [ ] 지금 재생: 위젯 보이기(R7), 클릭 가림막, "SoundCloud에서 듣기 · <아티스트>" 링크(새 탭, `rel="noopener"`), 접힌 패널에서도 인스턴스 유지(M8 Review Focus 2).
- [ ] 홀 관리자 "SoundCloud 링크 추가".
- [ ] CSP 갱신과 테스트. YouTube 코드는 S2 가 지운다(여기서 건드리지 않는다).
- [ ] 루트 lint/typecheck/test/build, 헤르메틱 e2e, live `playback` 스펙(가능하면 실제 SoundCloud 공개 트랙 하나 — 바깥 네트워크가 막히면 보고서에 적는다).
- [ ] 화면 증거 PNG(작업실 지금 재생, 홀, 곡 추가 대화상자).
- [ ] 커밋 `feat(web): play SoundCloud tracks in studios and the hall`.

## Task S2: YouTube 제거와 데이터 마이그레이션 (#250)

S1a·S1b 병합 뒤.

**Files:**
- Delete: `features/playback-player/lib/youtube-*.ts`, `features/queue-add/model/youtube-*.ts`, 서버 `YouTubeUrl`, `VideoId`, `YouTubeMetadata`, `playback-infra/.../youtube/*`, `HallPlaylistSeeder`(+`HallSeedAdmin`, `HallSeedLedger`, 시드 IT·테스트), 관련 테스트
- Create: Flyway `V<next>__playback_drop_youtube.sql`: YouTube 항목 삭제(채널별 `position` 다시 매김), check 제약 `source in ('SOUNDCLOUD','UPLOAD')`, 시드 영수증 테이블 삭제
- Modify: `playback.proto`(`PLAYBACK_SOURCE_YOUTUBE` → `reserved 1; reserved "PLAYBACK_SOURCE_YOUTUBE";`), 생성 코드, OpenAPI, `application.yml`(YouTube 키·시드 설정 삭제), `infra/` 의 `LOFT_YOUTUBE_API_KEY`(compose, env 예시, 배포 스크립트, 스모크), `nginx/security-headers.conf`(YouTube 호스트 삭제), `StartAudioPill`, i18n, 목, e2e 스펙, `docs/KNOWN_ISSUES.md`(KI-036, KI-044 를 "해결: YouTube 제거" 로 닫고 SoundCloud 위젯 접힘 동작으로 대체), `docs/CONTEXT_MAP.md`, `docs/NAMING.md`, 스킬 문서 `.claude/skills/loft-{frontend,backend,infra}/SKILL.md`
- Test: 마이그레이션 IT(Review Focus 3), `FeatureFlagDefaultsTest`, 보안 헤더 테스트

- [ ] 마이그레이션 IT 먼저(RED) → 마이그레이션(GREEN).
- [ ] 서버·웹·프로토콜·인프라에서 YouTube 삭제. 운영 비밀 `LOFT_YOUTUBE_API_KEY` 는 서버가 더 읽지 않게 하고, 배포 스크립트의 필수 비밀 목록에서 뺀다(VM 의 값 삭제는 배포 단계에서 오케스트레이터가 한다).
- [ ] `rg -i 'youtube|ytimg|youtu\.be'` 결과 0(예외: `docs/adr/`, `docs/superpowers/plans/` 지난 계획, 지난 보고서, 이 계획). 결과를 보고서에 붙인다.
- [ ] `./gradlew build integrationTest`, 루트 검사, 헤르메틱, live `playback`·`admin` 스펙.
- [ ] 커밋 `refactor(playback)!: remove YouTube as a source`.

## Task S3: 백그라운드 재생과 Media Session (#251)

처음부터 S1 과 **동시에** 시작한다. Media Session 은 출처와 무관하게 지금 곡(`entities/playback`)에서 제목·아티스트·커버를 읽으므로 SoundCloud 어댑터를 기다리지 않는다. SoundCloud 백그라운드 보정은 S1b 몫이다. 겹치는 파일(`playback-binding.ts`, `features/playback-player/index.ts`)은 작고 더하기만 하며, 두 번째로 병합하는 쪽이 충돌을 푼다.

**Files:**
- Modify: `features/playback-player/lib/audio-element-player.ts`(일반 재생 = 그냥 `<audio>` + `element.volume`, perform 만 `createMediaElementSource`), `app/playback-binding.ts`, `app/shared-audio*`(백그라운드에서 공유 컨텍스트를 일부러 멈추지 않는지 확인), - Create: `shared/lib/media-session/*` 또는 `features/playback-player/lib/media-session.ts`(제목·아티스트·커버, play/pause = 로컬 음소거, 나머지 핸들러 null)
- Test: 일반/공연 경로 단위 테스트(Review Focus 4), Media Session 테스트(가짜 `navigator.mediaSession`), 숨김 상태 테스트(`document.visibilityState`)

- [ ] 테스트 먼저(RED) → 구현(GREEN).
- [ ] 음성: 탭이 숨겨져도 LiveKit 원격 오디오와 마이크가 끊기지 않는지 코드로 확인(공유 컨텍스트 `suspend` 호출 경로 없음). 끊기는 경로가 있으면 고치고 테스트.
- [ ] Playwright 안드로이드 에뮬레이션(`devices['Pixel 7']`)으로 페이지를 숨김 상태로 만들어(`visibilitychange` 발생) 재생 시각이 계속 흐르는지 확인하는 헤르메틱 스펙.
- [ ] 실기기 확인 목록 초안(보고서에): 화면 끄기 5분, 다른 앱 전환, 잠금 화면 제어, 이어폰 분리.
- [ ] 루트 검사, 헤르메틱, live `playback` 스펙.
- [ ] 커밋 `feat(web): keep music playing in the background on Android`.

## Task S4: 자리 비움과 복귀 재동기화 (#252)

S1a 와 병렬(프로토콜 생성물 충돌은 rebase 때 다시 생성).

**Files:**
- Modify: `packages/protocol/proto/loft/v1/world.proto`(`Presence.away = 11`), `client.proto`(`SetAway set_away = 150`), 생성 코드; 서버 `world/world-domain`(presence 상태), `world-app/.../actor/*`(연결 끊김 → 자리 비움, 유예 10분, SetAway, 다시 붙으면 해제), `WorldSettings`, `application.yml`(`grace: 10m`, 기존 10s 를 대체), `runnable/server/.../api/realtime/*`(메시지 연결); 웹 `entities/world`(away), `widgets/world-map`(아바타 흐리게 + "자리 비움" 표시), `widgets/people-panel`(목록 표시), `app/realtime-connection.ts`(숨김 → `SetAway(true)`, 보임 → `SetAway(false)`, 숨김 동안에도 재연결), 재생 재동기화(보임/재연결 시 `RequestPlayback` 과 플레이어 resync), i18n, `docs/adr/0019-away-presence.md`
- Test: 액터 테스트(끊김 → away → 10분 → 한 번 Left, 그 전 복귀 → Joined/Left 없음, 정원·좌석·작업실 청중 유지), `PresenceUpdated` seq 테스트, 웹 단위 테스트, 헤르메틱 e2e(두 브라우저: 한쪽 숨김 → 다른 쪽이 "자리 비움" 을 봄), 부하 실행 1회(실시간 동작 변경)

- [ ] 서버 테스트 먼저(RED) → 구현(GREEN). 시계는 주입된 `Clock`/스케줄러로 테스트(실제 10분 대기 금지).
- [ ] 음성: 자리 비움이 들리는 사람 집합(AudibleSet)을 바꾸지 않는다(R11).
- [ ] 웹 표시와 재동기화.
- [ ] ADR-0019.
- [ ] `./gradlew build integrationTest`, 루트 검사, 헤르메틱, live `world`·`voice` 스펙, 부하 1회(`docs/runbooks` 의 부하 절차).
- [ ] 커밋 `feat(world): keep backgrounded people as away`.

## Task S5: 휴대폰 레이아웃과 터치 (#253)

S0 승인 뒤. S1b·S3 병합 뒤에 시작하면 충돌이 적다.

**Files:**
- Modify: `widgets/world-layout`, `widgets/game-hud`, `widgets/quick-bar`, `widgets/inventory-window`, `widgets/settings-window`, `shared/ui`(창 전체 화면 변형, 바텀 시트), `shared/ui/tokens/layout.ts`(휴대폰 분기점), `widgets/world-map`(카메라 안전 영역, 탭 이동 그대로), 공연 시작 버튼(`features/perform-*` 또는 해당 위젯: 터치 위주 기기 → "공연은 PC에서 해 주세요", R14), i18n
- Create: `docs/superpowers/specs/assets/m9/*.png`(승인 목업)
- Test: 단위 테스트(분기점, 시트 열고 닫아도 재생 인스턴스 유지, 공연 안내), 헤르메틱 e2e `devices['Pixel 7']` 세로·가로(홀 입장, 시트 열기, 창 전체 화면, 탭 이동), 데스크톱 1920·1366 이전/이후 화면 비교

- [ ] 테스트 먼저 → 구현.
- [ ] 접근성: 시트 포커스 이동·Esc·뒤로, 터치 대상 44px, 가로 모드 안전 영역(`env(safe-area-inset-*)`).
- [ ] 루트 검사, 헤르메틱, live `world`·`playback` 스펙(휴대폰 프로젝트).
- [ ] 화면 증거 PNG(세로·가로, 데스크톱 비교).
- [ ] 커밋 `feat(web): lay out the game shell for phones`.

## Task S6: 마무리 (#254)

- [ ] 설계 §5.1·§5.2·§5.3·§5.4(홀: 빈 플레이리스트, SoundCloud/mp3), §8(휴대폰 화면, 자리 비움), §3 비목표에서 "모바일" 정리, 로드맵, `docs/KNOWN_ISSUES.md`, `docs/TECH_DEBT.md`(휴대폰 공연 TD, R14), 런북(운영 YouTube 키 제거).
- [ ] 최종 리뷰(Codex, 가장 강한 모델) → 수정 한 번 → 범위 재리뷰.
- [ ] 전체 `corepack pnpm e2e:live` 한 번.
- [ ] 이전/이후·휴대폰 화면을 기획자에게 → 사용자 GO → 배포 잠금 아래 배포, 스모크(SoundCloud 링크 경로, YouTube 없음), 안드로이드 실기기 확인 목록 전달.
