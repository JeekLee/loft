# M17 작업실 기본 재생목록 구현 계획

**목표:**
1. 작업실마다 반복 재생되는 **기본 재생목록**. 작업실 큐가 비어 있으면 이것이 나온다. ALLOCATED 작업실은 **주인**이 작업실 컴퓨터에서, PUBLIC 작업실은 **관리자**가 관리자 페이지에서 관리한다.
2. **여러 곡 넣기.** 기본 재생목록의 "곡 추가" 창과 지금의 큐 "곡 추가" 창 모두에서 가방 곡을 여러 개 체크해 한 번에 넣는다.
3. **의미 없이 반복되는 글자 지우기.** 창 제목·탭 이름·패널 머리말이 이미 말하는 것을 되풀이하는 제목·라벨을 지운다(사용자: "성의없어 보임", "의미없이 반복되는 것들은 다 제거해줘").

**왜(사용자, 2026-11-11):** 큐가 비면 방이 조용해서 비어 보인다. 주인은 자리에 없을 때도 작업실이 자기 취향을 틀어 주길 원한다.

**확정 디자인:** 목업 https://claude.ai/artifact/JyNxQmXhyBjNSuEMUFwcfS (아트보드 7개, 사본 `.superpowers/sdd/2026-11-11-m17-studio-playlist/mockup/project/*.dc.html`). 목업의 색·글꼴 대신 Loft 토큰, M8 창 프레임, Pretendard 를 쓴다. 오케스트레이터 판정은 레저 `.superpowers/sdd/2026-11-11-m17-studio-playlist/progress.md` 의 "Rulings"(R1…)이고, 이 문서와 다르면 판정이 이긴다.

## 사용자에게 보이는 기본값 (먼저 읽기)

- **재생 규칙(R1·R2):**
  - 큐가 비면 기본 재생목록이 순서대로 나오고, 마지막 곡 다음에는 처음으로 돌아간다.
  - 기본 재생목록 곡이 나오는 중에 누가 큐에 곡을 넣으면 **지금 곡은 끝까지** 나오고, 그다음 큐 곡이 나온다. 끊지 않는다.
  - 큐가 다시 비면 기본 재생목록은 마지막으로 나온 곡의 **다음 곡**부터 이어진다. 1번부터 다시 시작하지 않는다.
  - 방 안 모두가 같은 위치를 듣는다(홀 음악과 같은 서버 시계 동기화).
  - 주인이 있든 없든 손님에게 나온다. 빈 방은 지금처럼 아무것도 틀지 않고, 사람이 들어오면 커서 다음 곡부터 시작한다. 빈 재생목록 + 빈 큐 = 지금의 정적.
  - 서버가 다시 켜져도 커서는 남는다(DB). 재시작 때 나오던 곡은 다시 틀지 않고 그다음 곡부터(R2).
- **공연 없음:** 기본 재생목록 곡은 perform 표시가 절대 없다. 추가 화면에 공연 옵션이 없고, 서버는 요청을 거절한다(`PLY-017`).
- **주인 화면(①):** 작업실 컴퓨터 주인 탭의 마지막 탭 **"기본 재생목록"**. 두 줄 설명 → "N곡 · 최대 50곡" + "+ 곡 추가" → 번호 줄(디스크/아트, 제목, 아티스트 + 출처 줄, 지금 곡에 "지금 재생 중", ↑ / ↓, 빼기) → "공연은 큐에 곡을 넣을 때만 고를 수 있어요. 기본 재생목록 곡은 그대로 재생돼요." 작업실 이름 머리말 없음. 탭의 "새" 배지는 만들지 않는다(R16).
- **기본 재생목록 곡 추가 창(②):** 지금 큐 곡 추가와 같은 틀(가방에서 / 링크로 탭, 폴더 트리, 검색). 가방 줄마다 체크박스. 이미 재생목록에 있는 곡은 흐리게 + "✓ 이미 들어 있어요", 체크 불가. 아래 고정 막대 "N곡 골랐어요" · 선택 해제 · "N곡 넣기". 폴더를 바꿔도 선택이 남는다. **폴더 전체 선택 없음.** 링크로 = SoundCloud 링크 한 곡씩(지금처럼). 창 안 "새 mp3 올리기" 없음(목업에 없음).
- **큐 곡 추가 창(③):** 같은 체크박스와 아래 막대. 여러 곡 넣기는 모두 일반 재생. 공연은 곡마다 따로: 내 mp3 줄 옆 "공연으로 넣기" 버튼으로 한 곡씩. 지금 큐에 있는 곡(대기 또는 지금 나오는 큐 곡)은 흐리게 + "✓ 이미 들어 있어요". 한도(1인 대기 5곡, 전체 50곡)는 그대로: 넘치면 고른 순서대로 들어갈 만큼 넣고 "N곡만 넣었어요. 큐에는 한 사람당 5곡까지 넣을 수 있어요."
- **오른쪽 패널(④):** 기본 재생목록 곡이 나오는 동안 지금 곡 영역에 주황 칩 "기본 재생목록" + "i / N".
  - **A 큐 비어 있음:** "곡을 넣으면 지금 곡이 끝난 뒤에 나와요." + "기본 재생목록 다음 곡" 목록(최대 2–3곡).
  - **B 재생목록 곡 + 큐에 곡 있음:** 칩 옆 "다음: 큐 곡 <제목>", 큐 위 안내 "지금 곡이 끝나면 큐 곡이 나와요."
  - **C 큐 마지막 곡 재생 중:** 칩 "큐" + "다음: 기본 재생목록 <제목>", 빈 큐 안내 "큐 곡이 끝나면 기본 재생목록이 다음 곡부터 이어져요."
  - 홀 음악 막대는 그대로.
- **손님 화면(⑤):** 주인이 아닌 사람이 컴퓨터를 열면 기본 재생목록을 보기만 한다(앞 4곡 + "외 N곡", "지금 재생 중" 표시). 재생목록이 비면 그 구역을 숨긴다(R15).
- **관리자(⑥):** 새 관리자 탭 **"공개 작업실 음악"**. 왼쪽에서 공개 작업실을 고른다(비어 있으면 주황 "0곡 · 비어 있음"). 오른쪽에서 그 작업실의 재생목록을 홀 플레이리스트처럼 관리한다(곡 추가는 ② 창, 관리자의 가방).
- **폰(⑦):** M9 레이아웃에서 같은 여러 곡 선택, 아래 고정 "N곡 넣기" 막대, 터치 목표 44px.
- **반복 글자 지우기(목표 3, 플래그 없음):** 작업실 컴퓨터 주인 탭마다 위에 반복되는 작업실 이름 + 위치 머리말을 지운다(이름·잠금이 편집 대상인 "기본 관리" 안에서만 남긴다). 그다음 설정, 가방, 게시판, 큐 곡 추가, 사람/친구 패널, 관리자, 홀 막대를 훑어 창 제목·탭 라벨·패널 머리말을 되풀이하기만 하는 제목·라벨을 지운다. 고유 정보(개수, 상태, 주인, 화면 다른 곳에 없는 위치)는 지우지 않는다. 애매하면 남기고 후보로 보고한다.

## 전역 제약

- **기능 플래그(병렬 규칙 11, R11):** 웹 `VITE_FEATURE_STUDIO_PLAYLIST` → `features.studioPlaylist`, 서버 `loft.features.studio-playlist`(`LOFT_FEATURES_STUDIO_PLAYLIST`, 기본 false). dev·e2e·vitest·IT 에서는 켬. **꺼져 있으면 오늘 동작 그대로**: 재생목록·관리자 요약·일괄 추가 API 404, 엔진은 재생목록 레인을 무시(대체 재생 없음, 상태 필드 비움), 웹은 새 탭·칩·패널 문구·관리자 탭 없음, **큐 곡 추가 창은 지금의 한 곡씩 넣기 그대로**, 손님 화면 그대로. 분기마다 플래그 끔 테스트. 목표 3 글자 지우기는 플래그 없이 바로 반영. LAUNCH 커밋에서 켠다.
- **BC:** 새 BC 없음. 재생목록은 playback BC 의 작업실 채널 안 두 번째 레인(R1, ADR-0025). 일괄 추가는 가방(library) BC 가 소유(이미 있는 간선 library → playback). 새 BC 간선 없음.
- **Flyway:** merge 직전 rebase 시점의 다음 빈 번호(지금 V21). 작업자는 높은 임시 번호(`V960__…`)로 쓰고 오케스트레이터가 바꾼다. **Protobuf:** 추가만, 번호 재사용·변경 금지. 이번에는 새 oneof 케이스가 필요 없다(기존 메시지에 필드 추가만).
- **오류 코드:** `PLY-016`…, `LIB-011`…, `docs/NAMING.md` 에 등록(아래 표).
- 공유 핫 파일(`PlaybackEngine`, `Timeline`, 오른쪽 패널, `StudioComputer`, `ko.json`, `application*.yml`)은 작고 추가적인 diff 만.

## 도메인 모델 (R1–R8)

- **한 채널, 두 레인(R1):** 작업실 채널 `studio:<id>`(종류 QUEUE)의 항목은 `lane = QUEUE | PLAYLIST` 를 가진다. 타임라인은 하나: 다음 곡 = QUEUE 레인에서 방금 끝난 곡이 아닌 첫 곡, 없으면(플래그 켬) PLAYLIST 레인에서 **재생목록 커서 다음 곡**(끝이면 처음으로; 커서 곡이 지워졌으면 그 위치 다음 첫 곡). QUEUE 레인 곡은 끝나면 지우고 PLAYLIST 레인 곡은 남긴다. 기존 규칙 그대로: 재생 중일 때 추가는 아무것도 바꾸지 않으므로(지금 곡이 끝까지) 끼어들기 없음, IDLE + 사람 있음 + 추가 → 바로 시작, 빈 방은 틀지 않음.
- **재생목록 커서(R2):** 마지막으로 **시작한** 재생목록 곡(id + 위치). 재생목록 곡이 시작될 때마다 같은 변경 트랜잭션에서 `playback_channel` 에 저장한다. 큐 곡이 끼어도 커서는 그대로라 큐가 비면 다음 곡부터 이어진다. 빈 방 → 다시 들어옴, 서버 재시작 → 커서 다음 곡.
- **지금 재생목록 곡을 빼기(R3):** 다음 곡이 바로 나온다(홀·큐의 빼기와 같음). 순서 바꾸기는 지금 곡을 끊지 않고, 다음 곡은 새 순서에서 지금 곡 다음 곡.
- **건너뛰기(R4):** 재생목록 곡 건너뛰기는 ALLOCATED 주인(어디서든) 또는 PUBLIC 의 관리자(어디서든)만, 나머지 `PLY-006`. 큐 권한(큐 권한 탭)은 재생목록에 적용되지 않는다. 패널은 재생목록 곡의 건너뛰기 버튼을 이 사람들에게만 보여 준다. 큐 곡 규칙은 그대로.
- **업로드 삭제(R5):** 그 업로드를 가리키는 재생목록 곡은 바로 지운다(기존 `removeUpload` 경로, 재생 중이면 다음 곡). 재생목록 곡은 mp3 삭제를 절대 막지 않는다.
- **반납·회수·재분양·주인 탈퇴(R6):** 기존 채널 닫기(`StudioQueueCleanup` → `engine.close`)가 두 레인을 모두 지운다. 새 주인은 빈 재생목록에서 시작.
- **한도·출처(R7):** 재생목록 최대 50곡(지금 곡 포함, 1인 한도 없음), 같은 출처(같은 업로드 id / 같은 SoundCloud 트랙 id) 중복 `PLY-016`, perform `PLY-017`. 주인: SoundCloud 링크 + 자기 업로드만(`PLY-013`). 관리자(공개 작업실): 홀 규칙(SoundCloud + 관리자 자기 업로드). 큐 레인 한도(대기 50, 1인 5)는 그대로이고 재생목록 곡은 큐 한도에 세지 않는다.
- **권한(R8):** 재생목록 쓰기 = ALLOCATED 주인(어디서든) / PUBLIC 관리자(어디서든), 나머지 `PLY-006`. 읽기 = 그 작업실 안에 있는 사람, 주인(어디서든), 공개 작업실의 관리자; 나머지 `PLY-005`.

## 데이터 모델 (P1)

- `playback_item.lane varchar(16) not null default 'QUEUE'`, CHECK `lane in ('QUEUE','PLAYLIST')`, CHECK `lane = 'QUEUE' or not perform`. 위치 유일성은 채널 안에서 그대로(레인을 섞은 위치여도 레인마다 순서만 맞으면 된다 — 레인별 순서는 위치 오름차순). 인덱스 `(channel_id, lane, position)`.
- `playback_channel.playlist_cursor_item_id uuid null`, `playback_channel.playlist_cursor_position bigint null`.
- 같은 채널 재생목록의 같은 출처 중복은 서비스에서 검사(`PLY-016`); DB 부분 유니크 인덱스 `(channel_id, source, source_ref) where lane = 'PLAYLIST'` 로도 막는다.

## REST 계약 (P1·P2 가 구현, F1·F2 가 소비)

모두 로그인 필요, 플래그 꺼짐 404. 항목 표현은 기존 `PlaybackItem` 응답(perform 은 항상 false).

- `GET /api/studios/{studioId}/playlist` → `{studioId, items: PlaybackItem[], max: 50, nowPlayingItemId: string|null}` (권한 R8 읽기). `nowPlayingItemId` = 지금 나오는 재생목록 곡(큐 곡이 나오면 null).
- `POST /api/studios/{studioId}/playlist` `{source: "SOUNDCLOUD", url, durationMs}` 또는 `{source: "UPLOAD", uploadId}` → 201 `PlaybackItem`. `perform: true` 가 오면 `PLY-017`.
- `GET /api/studios/{studioId}/playlist/soundcloud/resolve?url=` → 큐 resolve 와 같은 응답(권한 R8 쓰기).
- `DELETE /api/studios/{studioId}/playlist/{itemId}` → 204 · `PUT /api/studios/{studioId}/playlist/{itemId}/position` `{index}` → 204(재생목록 전체 안 인덱스, 잘라 맞춤).
- 건너뛰기: 기존 `POST /api/studios/{studioId}/playback/skip {currentItemId}` 가 두 레인을 모두 다룬다(R4).
- `GET /api/admin/studio-playlists` → `[{studioId, name, count}]` 공개 작업실만, 이름순(관리자).
- **일괄 추가(P2):** `POST /api/library/items/enqueue-batch` `{studioId, target: "QUEUE"|"PLAYLIST", itemIds: string[]}` (가방 곡 id, 1–50개, 아니면 `LIB-011` 400) → 200 `{added: [{itemId, queued: PlaybackItem}], skipped: [{itemId, reason: "DUPLICATE"|"QUEUE_FULL"|"UNPLAYABLE"|"NOT_FOUND"|"UNAVAILABLE"|"FAILED", code: string}]}`.
  - 요청 순서대로, 곡마다 하나의 채널 변경(한 번의 HTTP 왕복). 한도 경쟁은 곡 단위: 앞선 곡이 자리를 먹으면 뒤 곡은 `QUEUE_FULL` 로 건너뛴다.
  - 출처 단위 멱등: 요청 안 반복 id 는 한 번만, PLAYLIST 는 이미 있는 출처를 `DUPLICATE`, QUEUE 는 지금 큐 레인에 있는(대기·재생 중) 같은 출처를 `DUPLICATE`. 일괄 추가로는 perform 없음.
  - 요청 전체 거절(방 밖 `PLY-005`, 권한 `PLY-006`, 채널 `PLY-010`, 개수 `LIB-011`)은 오류 상태로 응답, 아무것도 넣지 않는다.
  - 기존 한 곡 `POST /api/library/items/{id}/enqueue` 는 그대로(공연으로 넣기·플래그 끔).

| 코드 | HTTP | 뜻 |
|---|---|---|
| `PLY-016` | 409 | 이미 들어 있는 곡(재생목록 같은 출처; 일괄 추가의 DUPLICATE) |
| `PLY-017` | 400 | 기본 재생목록 곡은 공연할 수 없음 |
| `LIB-011` | 400 | 일괄 추가 곡 수가 1–50 밖 |

## 실시간 (P1)

`PlaybackState` 와 REST `Playback` 응답에 필드 추가(추가만):

- `NowPlaying.from_playlist = 4` (bool) / REST `nowPlaying.fromPlaylist`.
- `PlaybackState.playlist_next = 7` (repeated PlaybackItem): 커서 다음 재생목록 곡 최대 3개(재생 순서, 처음으로 돌아감 포함, 지금 곡 제외, 곡이 1개뿐이면 빈 목록). 재생목록이 비거나 플래그 끔이면 빈 목록. REST `playlistNext`.
- `PlaybackState.playlist_size = 8` (uint32), `PlaybackState.playlist_index = 9` (uint32, 지금 재생목록 곡의 1부터 위치, 아니면 0). REST `playlistSize`, `playlistIndex`.
- `upcoming` 은 계속 **큐 레인 대기 곡만**(재생목록 곡은 넣지 않음). 재생목록 변경도 상태 버전을 올려 방송한다.

## 작업 분할

- **W1:** G1 ∥ P1 (파일 안 겹침: G1 = apps/web 글자, P1 = apps/server + packages/protocol + 생성 파일).
- **W2:** P2(P1 뒤) ∥ F1(G1 뒤) ∥ F2(G1·P1 뒤). F1 과 F2 는 `ko.json` 만 겹친다(추가만).
- **W3:** L(P2·F1·F2 뒤) → WRAP.

### Task G1 — 반복 글자 지우기 (web, 플래그 없음)
작업실 컴퓨터 `Owner` 의 이름+위치 머리말 삭제(기본 관리 안의 이름·잠금 편집은 남김), 이어서 설정·가방·게시판·큐 곡 추가·사람/친구 패널·관리자·홀 막대를 훑는다. 지운 것 각각을 보고서 표(파일, 지운 글자, 되풀이한 대상)로 남기고, 애매한 것은 남기고 후보 표에 적는다. 테스트는 지운 글자가 사라졌음을, 고유 정보가 남았음을 확인. 검증: 루트 lint·typecheck·test·build + 관련 hermetic(studio-computer, settings, library, board, friends, admin, hall).

### Task P1 — playback 코어 (server + protocol)
레인 도메인(R1·R3·R7), Timeline 대체 재생 + 커서(R2), 영속(V960→V21), 엔진(재생목록 레인 곡 안 지움, 커서 저장, 플래그 끔이면 레인 무시), `StudioPlaylistService` + REST(목록·한 곡 추가·resolve·빼기·순서·관리자 요약), 건너뛰기 권한(R4), 업로드 삭제(R5), 닫기(R6) 검증, 프로토콜 필드와 상태 채우기, 플래그, ADR-0025, NAMING, openapi + `schema.d.ts` + 프로토콜 TS 재생성. 도메인 테스트는 규칙마다(끼어들기 없음, 다음 곡부터 이어짐, 순환, 빈 방, 재시작 커서, 빼기·순서, 중복·한도·perform). IT: REST 권한·플래그 끔 404·재시작 커서. **타임라인을 바꾸므로 기존 live 재생 spec(playback, playback-hall, queue-library, perform)을 일찍 돌린다.**

### Task P2 — 일괄 추가 + 관리자 (server)
library 의 `enqueue-batch`(위 계약), playback 의 한 곡 추가에 "출처가 이미 있으면 DUPLICATE" 선택지, 공개 작업실 관리자 권한 경로, `LIB-011`. IT: 부분 성공(한도 경쟁 포함), 중복, 순서, 전체 거절, 플래그 끔 404. openapi/schema 재생성.

### Task F1 — 여러 곡 고르기 (web)
가방 체크박스 선택기(폴더를 바꿔도 선택 유지, 이미 있는 곡 흐림·체크 불가, 아래 고정 막대, 폰 44px), 큐 곡 추가 창 ③(일괄 + 내 mp3 "공연으로 넣기", 한도 문구), 기본 재생목록 곡 추가 창 ②(가방에서 일괄 / 링크로 한 곡, 공연 없음, 주인·관리자 모드), 폰 ⑦. 플래그 끔이면 지금 큐 창 그대로. MSW 는 위 계약. 검증: 루트 + hermetic queue-library/library + 새 hermetic spec.

### Task F2 — 재생목록 화면 (web)
주인 탭 ①(목록·↑↓·빼기·지금 재생 중·안내), 손님 ⑤, 관리자 탭 ⑥, 오른쪽 패널 ④(칩, A/B/C 문구, 재생목록 다음 곡, 주인·관리자에게만 재생목록 곡 건너뛰기), 폰. "+ 곡 추가" 는 F1 의 창을 위젯에서 연결(F1 이 먼저 merge 되면 그대로 쓰고, 아니면 render prop 자리만 두고 rebase 뒤 연결). 검증: 루트 + hermetic playback-panel/studio-computer/admin.

### Task L — live spec
진짜 서버로: 주인이 재생목록을 채움 → 빈 큐에서 재생목록 재생 → 큐 곡 추가가 지금 곡을 끊지 않음 → 큐가 비면 다음 곡부터 이어짐; 두 사람이 같은 곡; 여러 곡 넣기(한도 부분 성공 문구); 관리자 공개 작업실 재생목록; 손님 읽기 전용. 데스크톱 + 폰.

### WRAP
최종 Codex 리뷰(원본 diff) → 수정 한 번 → 재리뷰 → LAUNCH(플래그 켬, 배포 스크립트·번들 확인) → 전체 e2e:live 한 번 → 스크린샷(데스크톱 1920 + 폰 412: 아트보드별 실제 화면, 패널 A/B/C, 목표 3 지우기 전/후) → 플래너 GO → 배포 잠금 → 배포 전 DB 백업 → 배포 → 스모크 → 해제.

## Review Focus

- 끼어들기 없음과 "다음 곡부터" 가 타임라인 수준에서 정확한가(큐 곡이 끼어도 커서 불변, 재시작·빈 방 뒤 커서 다음).
- 재생목록 레인 곡이 끝나도 지워지지 않고, 큐 레인 곡만 지워지는가. 업로드 삭제·채널 닫기가 두 레인 모두에 적용되는가.
- 플래그 끔에서 오늘과 똑같은가(엔진 대체 재생 없음, 한 곡씩 큐 창).
- 일괄 추가가 한 왕복, 순서 유지, 곡 단위 한도 경쟁, 출처 멱등, 전체 거절 시 아무것도 안 넣는가.
- 권한: 손님은 재생목록을 바꾸거나 재생목록 곡을 건너뛸 수 없다(큐 권한과 무관).
- 목표 3: 고유 정보를 지우지 않았는가.
