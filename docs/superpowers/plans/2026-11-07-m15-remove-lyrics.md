# M15 가사 기능 제거 — 계획

- 날짜: 2026-11-07
- GitHub 마일스톤: "M15 가사 기능 제거" (#20), 이슈 PLAN #371 · U0 #372 · U1 #373 · U2 #374 · WRAP #375
- 결정: 사용자 (2026-11-07). SoundCloud 곡엔 가사가 없고, LRC 요구가 perform 을 막았다. **가사 기능과 가사에 기댄 규칙·정책을 LRC·텍스트 모두 없앤다.**

## 사용자에게 보이는 기본값

- 내가 올린 mp3 는 가사와 상관없이 모두 perform 할 수 있다. 남는 게이트는 기존 브라우저·기기 능력 게이트(PC Chromium 계열, 터치 우선 기기 아님, ADR-0021)뿐이다.
- SoundCloud 곡은 지금처럼 perform 할 수 없다(`PLY-008` 은 이 거절만 뜻한다).
- 가방: "가사 있음/없음" 표시가 없다. "가사 수정" 버튼은 "곡 정보 수정" 이 되고, 대화상자는 제목과 커버만 고친다.
- mp3 올리기 폼에 가사 칸(붙여 넣기, .lrc/.txt 불러오기, 종류 고르기)이 없다.
- 지금 재생 중(작업실 패널·홀): mp3 는 커버(없으면 LP 그림) 옆에 막대 시각화만 보인다. 지금 가사 없는 mp3 가 보이는 모습 그대로다.
- perform 공연자 화면: 가사 영역(현재 줄·다음 줄·카운트다운·"노래를 준비해 주세요")이 사라진다. 지금 재생 중은 청중과 같은 곡 무대(커버/LP + 막대)를 보이고, 그 바로 아래에 토크백 받기 스위치와 "🎙 ○○ 님이 말하는 중" 상태가 남는다. 차례가 오면 패널을 여는 동작(폰은 시트를 펼침)과 차례 안내는 그대로다.
- perform 청중 화면: 지금 재생 중이 커버/LP + 막대를 보인다(가사 없음). 토크백 버튼 등 나머지는 그대로다.
- 기존 사용자의 가사 데이터는 지워진다(사용자가 전체 제거를 요청하며 받아들임). 복구 길은 배포 전 DB 백업뿐이다.

## 전역 제약

- 단위마다 main 에 머지된 상태가 배포 가능하고 앞뒤가 맞아야 한다(지워진 엔드포인트를 부르는 UI 없음). 순서: U0(서버가 LRC 요구를 버림) → U1(웹이 가사를 안 씀) → U2(서버가 가사를 지우고 컬럼을 드롭). 기능 플래그는 쓰지 않는다(각 PR 이 원자적으로 지운다).
- Protobuf: 번호를 바꾸지 않는다. 지운 필드·enum 은 `reserved`(번호와 이름 둘 다).
- Flyway: 머지 직전 rebase 시점의 다음 빈 번호(지금 main 은 V18 → V19 예상). 이미 머지된 마이그레이션은 고치지 않는다.
- 오류 코드: 죽은 코드는 지우고 번호는 NAMING 에 "폐기, 재사용 금지" 로 남긴다(`UPL-005`). `PLY-008` 은 남되 뜻이 "SoundCloud 곡은 perform 할 수 없음" 으로 좁아진다.
- 화면은 지금 모습에서 가사 부분만 뺀다. 새 화면·새 문구는 "곡 정보 수정" 하나뿐이다.

## 단위

### U0 — 서버: perform 의 LRC 요구 제거 (#372)
- `QueueService.addUpload` 의 `lyricsKind != LRC` → `PLY-008` 검사를 없앤다. SoundCloud perform 거절(`PlaybackController`, `QueueItem`)은 남기고 enum 상수 이름을 `PERFORM_NEEDS_UPLOAD`, 메시지를 "Perform needs an uploaded mp3" 로 바꾼다(코드 번호 `PLY-008` 그대로).
- 테스트: 가사 없는(`NONE`)·텍스트 가사 업로드도 perform 으로 넣어지는 단위·IT, SoundCloud perform 은 여전히 `PLY-008`.
- 문서: NAMING `PLY-008` 행, OpenAPI 설명, `QueueAddRequest` 스키마 설명. 가사 필드 자체는 건드리지 않는다(U2).
- 앞뒤: 옛 웹은 여전히 LRC 곡만 체크박스를 켜므로 사용자에게 바뀌는 게 없다.

### U1 — 웹: 가사 UI·사용 전부 제거 (#373, U0 머지 뒤 라이브 검증)
- perform 체크박스: `UploadPerform`, `BagTab`, `QueueAddDialog` 의 `lyricsKind` 조건과 `perform.add.needsLrc` 툴팁 제거. 능력 게이트(`performUnavailable`)만 남긴다.
- 가방: `InventorySongs`·`LibrarySongs` 의 가사 표시 제거, `inventory.edit` = "곡 정보 수정". `features/my-uploads`: `LyricsField`, `lyrics-draft`, 가사 검사 규칙, `EditUploadDialog` 의 가사 조회·편집, `UploadForm` 의 가사 칸.
- 재생: `widgets/now-playing` 의 `Lyrics`, `lyrics-scroll`, `UploadStage` 가 가사 때문에 미디어를 부르는 조건(커버만 남김). `widgets/perform-lyrics` → `widgets/perform-stage`(공연자 토크백 블록 `PerformTalkback` + `PerformTurnNotice`), `StudioPanel` 은 `NowPlaying` 아래에 토크백 블록을 놓는다. `WorldLayout` 의 `panelRequired` 는 동작 그대로, 주석만.
- `shared/lib/lrc` 삭제. 엔티티 타입·API 클라이언트(`uploads-api` 의 lyrics 조회·폼 필드, `playback-media`, `queue-api`), MSW 목, 픽스처, i18n 키(`inventory.lyrics/yes/no`, `playback.nowPlaying.lyrics/instrumental`, `upload.form.lyrics*`/`kind*`, `upload.editor.loadingLyrics`, `upload.errors.lyrics*`/`lrcWithoutTimes`, `perform.add.needsLrc`, `perform.lyrics.*`) 정리.
- 생성 파일 `shared/api/http/schema.d.ts` 는 손대지 않는다(U2 가 재생성). 그 안의 가사 필드를 읽지 않게만 한다.
- 테스트: 가사 테스트 삭제, perform 테스트는 가사 없는 업로드로 체크박스가 켜지고 perform 으로 넣어짐을 증명. hermetic + 라이브 perform 스펙(`perform.spec.ts`, `perform-ending.spec.ts`, `perform-load.spec.ts`)의 LRC 픽스처를 가사 없는 업로드로.

### U2 — 서버: 가사 필드·엔드포인트·프로토콜 제거 + 컬럼 드롭 (#374, U1 머지 뒤 rebase)
- upload BC: `Lyrics`, `LyricsKind`, `UploadMeta`·`Upload`·`UploadView`·`UploadLyrics`, `GET /api/uploads/{id}/lyrics`, 업로드 multipart 의 `lyrics`/`lyricsKind`, `PATCH` 의 가사 필드, `UploadErrorCode.INVALID_LYRICS`(`UPL-005` 폐기), JPA 엔티티·매퍼, `UploadLimits`.
- playback BC: `LyricsKind`, `UploadLookup`·`MediaUrls` 의 가사, `ItemView`, `PlaybackItemResponse.lyricsKind`, `PlaybackMediaResponse.lyrics/lyricsKind`, `PlaybackMessages`.
- library BC: `LibraryView`·`LibraryResponses`·포트의 `lyricsKind`.
- protobuf `playback.proto`: `PlaybackItem` 의 `lyrics = 10` → `reserved 10; reserved "lyrics";`, `enum LyricsKind` 삭제(파일 안 다른 곳이 쓰지 않으면). 생성 코드·`packages/protocol` 테스트.
- Flyway `V19__upload_drop_lyrics.sql`(번호는 rebase 시점): `uploads` 의 `uploads_lyrics_kind_ck`, `uploads_lyrics_none_ck` 제약과 `lyrics`, `lyrics_kind` 컬럼 드롭.
- OpenAPI `loft-api.json` 과 웹 `schema.d.ts` 재생성(생성기로만), 루트 typecheck 가 통과해야 한다.
- 문서: 설계 스펙(perform §, 업로드 §), NAMING(가사 용어·`UPL-005` 폐기·`PLY-008` 뜻), CONTEXT_MAP, ADR-0023 "가사 기능 제거", `infra/livekit/README.md` 등 남은 언급, `.claude/skills/loft-*` 의 가사 안내, KNOWN_ISSUES(지금 가사 항목 없음, 확인만).

### WRAP (#375)
- 원시 diff 최종 Codex 리뷰 → 수정 한 번 → 재리뷰, 전체 `e2e:live` 한 번, 스크린샷(데스크톱 1920 + 폰 412: 가방 곡 상세, 가사 없는 mp3 의 perform 체크박스가 켜진 큐 추가, 공연자·청중 perform 화면), 플래너 GO, 배포 잠금 아래 배포 전 DB 백업 → 배포 → 스모크.

## 검증 (단위마다)
- 루트 `corepack pnpm lint`·`typecheck`·`test`·`build`, hermetic e2e(관련 스펙), 범위 라이브 스펙. 서버를 건드리면 `cd apps/server && ./gradlew build integrationTest --no-daemon`.
- 마지막에 전체 `corepack pnpm e2e:live` 한 번. CI 는 꺼져 있다(TD-002).

## Review Focus
- 가사에 기댄 규칙이 남지 않았나(`lyricsKind`, `LRC`, `lyrics` 검색이 생성 파일·폐기 기록·마이그레이션 히스토리 밖에서 0).
- 머지 순서마다 배포 가능: U0 뒤 옛 웹, U1 뒤 옛 서버 필드, U2 뒤 컬럼.
- protobuf `reserved`, Flyway 번호, `UPL-005` 폐기 기록.
- perform 화면이 가사 없이도 빈 곳 없이 완결돼 보이나(토크백 블록, 무대).
