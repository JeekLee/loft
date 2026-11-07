# M14 가방 곡 보관함 구현 계획

> **에이전트 작업자용:** Orca 오케스트레이터가 단위마다 구현 워커(Codex) → 읽기 전용 리뷰 워커(Codex) → 수정 라운드(최대 5) → rebase merge PR(`Closes`)로 실행한다. 판정 번호(R1…)는 원장 `.superpowers/sdd/2026-11-07-m14-bag-library/progress.md` 의 "Rulings" 를 가리키며, 계획과 다르면 원장이 우선한다.

**목표:** 가방 › 내 노래를 "내 곡 보관함"으로 바꾼다. 내가 올린 mp3, 링크로 담은 SoundCloud 곡, 남이 튼 SoundCloud 곡을 한곳에 두고, 여러 단계 폴더로 정리하고, 작업실 큐의 "곡 추가" 에서 가방의 곡을 한 곡씩 넣는다. 기준 코드는 운영 `39046731`(M12 출시).

**디자인(사용자 승인, 구속력 있음):** 목업 https://claude.ai/artifact/Ksj7ixU7h137krM9wTcTx7 의 7 아트보드. 소스 사본은 `.superpowers/sdd/2026-11-07-m14-bag-library/mockup/project/*.dc.html`(① `Main` 가방 데스크톱, ② `AddLink` 링크로 담기, ③ `SaveFromPlayer` 남이 튼 곡 담기, ④ `Phone` 폰 가방, ⑤ `PhonePick` 폰 폴더 고르기, ⑥ `QueueFromBag` 큐 곡 추가·가방에서, ⑦ `PhoneQueue` 폰 큐 곡 추가). 목업의 색·글꼴(Noto Sans KR)은 그림일 뿐이고, 실제 화면은 Loft 토큰·M8 창 프레임·Pretendard 를 쓴다. 배치·문구·동작은 목업을 따른다.

## 사용자에게 보이는 기본값 (먼저 읽기)

| 항목 | 기본값 | 근거 |
|---|---|---|
| 가방 › 내 노래 | 내 곡 보관함. 내가 올린 mp3(지금처럼 자동으로 들어 있음, M14 전에 올린 곡 포함), 링크로 담은 SoundCloud 곡, 남이 튼 곡에서 담은 SoundCloud 곡이 함께 보인다. 곡마다 출처 표시(`mp3` / `SoundCloud`) | 사용자 결정 1 |
| 가방의 "큐에 넣기" | **없앤다**(데스크톱 상세, 폰 목록 모두). 큐에는 큐의 "곡 추가 › 가방에서" 로 넣는다 | 사용자 결정 1, 5 |
| 폴더 | 내가 만든다. 폴더 안에 폴더, **최대 10단계**. 만들기·이름 바꾸기·지우기·옮기기(다른 폴더 아래나 맨 위로). 한 곡이 **여러 폴더**에 들어갈 수 있다 | 사용자 결정 2 |
| 전체 곡 | 늘 맨 위에 있는 가상 폴더. 모든 곡이 보인다. 지우거나 옮길 수 없다 | 사용자 결정 2 |
| 폴더 지우기 | 확인을 받은 뒤 그 폴더와 하위 폴더를 지운다. 곡은 지워지지 않고 전체 곡에 남는다 | 사용자 결정 2 |
| 곡 빼기·지우기 | 폴더 안에서는 "이 폴더에서 빼기"(그 폴더에서만 빠짐). 곡을 가방에서 완전히 지우는 건 **전체 곡에서만** "가방에서 지우기". mp3 는 지금의 업로드 삭제(저장 용량이 돌아옴)와 같다 | 사용자 결정 2 |
| 곡 상세 | 커버, 제목, 아티스트·길이, SoundCloud 곡이면 "SoundCloud에서 보기" 아이콘+링크(퍼머링크), "들어 있는 폴더" 칩, "폴더 정리"(체크박스 트리로 소속 폴더 고치기), "이 폴더에서 빼기" 또는 "가방에서 지우기". mp3 는 지금의 편집(제목·가사·커버) 그대로 | 사용자 결정 2, 목업 ① |
| + 곡 추가 | 목록 머리(경로 줄)의 "가방에서 찾기" 옆 버튼 하나. 누르면 메뉴: **링크로 추가**(SoundCloud 링크·공유 문구) / **mp3 올리기**(남은 용량 표시, 지금의 올리기). 새 곡은 지금 열린 폴더에 들어간다(전체 곡이면 폴더 없음). 탭(내 노래/아바타)보다 아래 위계, 큰 추가 버튼을 탭 아래에 두지 않는다 | 사용자 결정 3 |
| 링크로 담기 창 | 링크 입력 → 미리보기(커버·제목·아티스트·길이). 공유 문구째 붙여 넣어도 되고 짧은 링크(`on.soundcloud.com`)도 된다. "담을 폴더 (여러 개 고를 수 있어요)" 체크박스 트리, 지금 열린 폴더가 미리 체크됨, 전체 곡은 늘 체크·비활성. "+ 새 폴더". 버튼 "가방에 담기 · N개 폴더" | 사용자 결정 3, 목업 ② |
| 담기(남이 튼 곡) | 작업실 오른쪽 패널의 지금 곡과 큐 줄(다음 곡), 폰 미니 플레이어·시트에 "담기". 누를 때마다 폴더 고르기(데스크톱 팝오버, 폰 바텀 시트; 체크박스 트리 + "+ 새 폴더" + "담기"). 담은 뒤 토스트 "'<제목>'를 <폴더>에 담았어요"(폴더를 안 고르면 "가방에", 여러 개면 "<첫 폴더> 외 N개 폴더에") | 사용자 결정 4, 목업 ③ ⑤ |
| 담을 수 있는 곡 | SoundCloud 곡만. 남이 올린 mp3 는 "담을 수 없음"(버튼 대신 글자). 내가 올린 mp3 는 "가방에 있음" | 사용자 결정 4 |
| 같은 곡 두 번 | 새 곡을 만들지 않고 고른 폴더만 더한다. 같은 SoundCloud 트랙(숫자 트랙 id)이면 같은 곡이다 | 사용자 결정 4 |
| 큐 곡 추가 | 작업실 큐의 "곡 추가" 창에 탭 **가방에서 | 링크로**(가방에서가 먼저). 링크로 = 지금의 SoundCloud 링크 흐름 그대로. 가방에서 = 폴더 트리(데스크톱 왼쪽 열, 폰은 경로 줄 + 하위 폴더 줄로 들어가기) + "가방에서 찾기" + 곡마다 "넣기" | 사용자 결정 5, 목업 ⑥ ⑦ |
| 넣기 | 한 곡씩. 폴더째 넣기 없음. 넣으면 그 줄이 "✓ 넣었어요" 가 되고 창은 열린 채로 있다. 큐 권한(M12 주인·단골 정책)·큐 한도(대기 50곡, 내 대기 5곡)·작업실 밖 같은 거절은 그 자리에 빨간 글로 보인다 | 사용자 결정 5 |
| perform | 가방에서 탭의 mp3 줄에 지금의 "perform" 체크(LRC 가사, 보정) 그대로(`VITE_FEATURE_PERFORM` 켜졌을 때) | R10 |
| 재생할 수 없는 곡 | SoundCloud 에서 내려갔거나 더 이상 열리지 않는 곡은 가방에 남되 흐리게, "재생할 수 없어요". 큐의 넣기는 비활성. 같은 링크로 다시 담기에 성공하면 되살아난다. 주기적 백그라운드 재검사는 하지 않는다 | 사용자 결정 6, R7 |
| 한도 | 가방 1,000곡(출처 모두 합쳐). mp3 용량 200MB 그대로. 폴더 깊이 10. 폴더 이름 1–40자(앞뒤 공백 제거, 줄바꿈 불가), 같은 상위 폴더 안에서 이름 중복 불가. 폴더 200개 | 사용자 결정 7, R6 |
| 폰 | M9 폰 배치 그대로: 탭(내 노래/아바타) 아래 "N곡 · mp3 X / 200 MB", 경로 줄(‹ 상위로, 경로, "+ 곡 추가"), 하위 폴더 줄 → 곡 줄(⋯ 에서 폴더 정리·빼기·지우기). 폴더 고르기는 바텀 시트. 터치 대상 44px | 사용자 결정 8, 목업 ④ ⑤ ⑦ |
| SoundCloud 약관 | 검색 없음(링크만). 공개 oEmbed 와 공식 위젯 API 만(비공식 API 없음). 곡이 보이는 곳마다 퍼머링크로 가는 SoundCloud 표시를 둔다 | 사용자 결정, ADR-0018 |
| 글꼴 | 창·패널·대화상자·토스트는 Pretendard. 픽셀 글꼴은 월드 캔버스에만 | 사용자 규칙(M11b) |

## 전역 제약

- **기능 플래그(병렬 규칙 11):** 웹 `VITE_FEATURE_BAG_LIBRARY`(`features.bagLibrary`), 서버 `loft.features.bag-library`. 출시 커밋(WRAP) 전까지 운영은 꺼짐, dev·e2e·테스트는 켬. **꺼져 있으면 지금의 가방(mp3 목록 + "큐에 넣기")과 지금의 큐 곡 추가(SoundCloud | 내 업로드 탭)가 한 줄도 바뀌지 않아야 한다.** 켜져도 기존 큐 추가 API(`POST /api/studios/{id}/queue`)는 그대로다. 플래그 꺼짐/켜짐 두 경우를 모두 단위 테스트로 지킨다.
- **BC(R1):** 새 BC `library`(`library/library-{domain,app,infra,api}`). 간선 `library → playback`(SoundCloud 메타데이터·큐 추가), `library → upload`(내 업로드 목록·삭제 이벤트), `library → identity`(필요하면). `docs/CONTEXT_MAP.md` 표·Gradle 간선·ArchUnit 허용 목록을 같은 PR 에서 맞춘다. 결정 기록 `docs/adr/0022-library-bc.md`. playback·upload 는 library 를 모른다(순환 없음).
- **Flyway(규칙 2):** B1 은 임시 `V940__library.sql` 로 쓰고 merge 직전 다음 빈 번호로 바꾼다(지금 main 은 V17 → 아마 V18).
- **에러 코드:** 접두 `LIB-`(B1 이 `LIB-001`… 를 정하고 `docs/NAMING.md` 에 등록). 큐 쪽 거절은 기존 `PLY-*` 를 그대로 돌려준다(웹은 `playbackErrorKey` 로 같은 문구).
- **SoundCloud:** 링크 해석은 기존 `SoundCloudUrl.fromShareText` + `OEmbedSoundCloudMetadata`(짧은 링크 리디렉트 1회, M10b) 만 쓴다. 길이는 지금처럼 브라우저의 공식 위젯이 잰 값(1초–20분)을 받는다(oEmbed 에는 길이가 없다).
- **FSD(웹):** features 는 features 를 import 하지 않는다. 폴더 트리·폴더 고르기 트리·API 훅은 `entities/library`(B2 소유), 동작은 `features/library-*`, 조립은 widgets. API 클라이언트는 `shared/api/library.ts`.
- **게이트:** 단위마다 루트 `corepack pnpm lint`·`typecheck`·`test`·`build` + 헤르메틱 e2e 전체 + 바뀐 면의 live 스펙. 서버를 건드리면 `cd apps/server && ./gradlew build integrationTest --no-daemon`. 스타일만 고치는 수정은 루트 검사만. 전체 `e2e:live` 는 마지막(WRAP)에 한 번. 무거운 실행은 `heavy.sh` 로.
- **병렬:** 핫픽스 `hf-door` 가 `widgets/world-map` 을 건드린다. M14 는 `widgets/world-map` 을 건드리지 않는다.

## REST 계약 (R3; B1 이 구현, B2–B4 가 소비)

모두 로그인 필요, `@LibraryFeature`(플래그 꺼지면 매핑 안 됨 → 404 `COM-404`). 본문·응답은 JSON, id 는 UUID 문자열.

| 메서드·경로 | 본문 | 응답 | 비고 |
|---|---|---|---|
| `GET /api/library` | — | `200 {folders: Folder[], items: Item[], limits: {maxItems, maxFolders, maxDepth, folderNameMax}}` | 가방 전체를 한 번에(≤1,000곡). 업로드는 자동으로 곡이 된다(R4). 트리·검색·정렬은 웹이 한다 |
| `POST /api/library/folders` | `{name, parentId: string\|null}` | `201 Folder` | 깊이·개수·이름 검사 |
| `PATCH /api/library/folders/{id}` | `{name}` | `200 Folder` | 이름 바꾸기 |
| `POST /api/library/folders/{id}/move` | `{parentId: string\|null}` | `200 Folder` | null = 맨 위. 자기·하위로 옮기기 거절, 옮긴 뒤 하위 포함 깊이 ≤ 10 |
| `DELETE /api/library/folders/{id}` | — | `204` | 하위 폴더까지 지움, 곡은 남음 |
| `POST /api/library/soundcloud/resolve` | `{input}` | `200 {url, trackId, title, artist, artworkUrl\|null}` | 링크·공유 문구·짧은 링크 → 미리보기. 작업실 안에 있을 필요 없음. 거절은 `PLY-014`/`PLY-015` |
| `POST /api/library/items/soundcloud` | `{url, durationMs, folderIds: string[]}` | `201 Item`(새 곡) 또는 `200 Item`(이미 있던 곡: 폴더만 더함, `playable` 다시 true) | 링크로 담기와 남이 튼 곡 담기가 같은 끝점(R5). 1,000곡 한도 |
| `POST /api/library/items/upload` | `{uploadId, folderIds}` | `200 Item` | 방금 올린 mp3 를 지금 폴더에 넣을 때. 내 업로드만 |
| `PUT /api/library/items/{id}/folders` | `{folderIds}` | `200 Item` | 폴더 정리(소속 통째로 바꿈) |
| `DELETE /api/library/items/{id}/folders/{folderId}` | — | `204` | 이 폴더에서 빼기 |
| `DELETE /api/library/items/{id}` | — | `204` | SoundCloud 곡만 가방에서 지움. mp3 곡은 거절(`LIB-*`): 웹은 지금의 `DELETE /api/uploads/{id}` 를 쓰고, 업로드 삭제 이벤트가 곡과 소속을 지운다 |
| `POST /api/library/items/{id}/enqueue` | `{studioId, perform?: boolean}` | `201 PlaybackItem`(큐 추가와 같은 모양) | 기존 큐 경로(`QueueService.addSoundCloud`/`addUpload`)로. 권한·한도·작업실 밖 거절은 `PLY-*` 그대로. SoundCloud 가 그 곡을 더 이상 못 찾으면(`PLY-014`) 곡을 재생 불가로 표시하고 `PLY-014` 를 돌려준다. 재생 불가 곡은 `LIB-*` 로 거절 |

`Folder = {id, parentId|null, name, createdAt}`. `Item = {id, source: "UPLOAD"|"SOUNDCLOUD", uploadId|null, trackId|null, url|null(퍼머링크), title, artist|null, durationMs, artworkUrl|null, hasCover, lyricsKind("NONE"|"TEXT"|"LRC"), playable, folderIds: string[], addedAt}`. 업로드 곡의 제목·길이·가사·커버는 업로드에서 그때그때 읽는다.

## 단위와 웨이브 (R2)

| 단위 | 내용 | 이슈 | 웨이브 |
|---|---|---|---|
| PLAN | 이 계획 | #353 | 0 |
| B1 | 서버: `library` BC, Flyway, 위 REST 전부(가방에서 큐에 넣기 포함), 플래그, `LIB-` 코드, ADR-0022, CONTEXT_MAP·NAMING, 통합 테스트 | #354 | 1 |
| B2 | 웹: `shared/api/library`·`entities/library`(타입, 쿼리, 폴더 트리, 폴더 고르기 트리), 가방 › 내 노래(폴더 트리·경로·목록·상세·폴더 정리·빼기·지우기·폴더 관리), "+ 곡 추가" 메뉴, 링크로 담기 창, mp3 올리기 후 지금 폴더에 넣기, 큐에 넣기 제거, 폰 배치, MSW 목, 설계 문서 갱신 | #355 | 1 |
| B3 | 웹: 담기(지금 곡·큐 줄, 폰 미니 플레이어·시트) + 폴더 고르기 팝오버/바텀 시트 + 토스트 | #356 | 2 |
| B4 | 웹: 큐 곡 추가 창 탭 가방에서 | 링크로, 가방에서 탭(트리·드릴다운·검색·넣기·✓ 넣었어요·인라인 에러·perform), 플래그 꺼지면 지금 탭 그대로 | #357 | 2 |
| WRAP | 원본 diff 최종 리뷰·수정 한 번·재리뷰, 출시 커밋(플래그 켬), 전체 e2e:live, 스크린샷, 배포 | #358 | 3 |

B1 ∥ B2(B2 는 계약대로 MSW 목으로 시작하고 B1 merge 뒤 rebase 해서 live 스펙을 돌린다). B3 ∥ B4 는 B2 merge 뒤(둘 다 `entities/library` 를 쓴다). B3 는 `widgets/now-playing`·`widgets/play-queue`·폰 미니 플레이어, B4 는 `features/queue-add` 만 건드린다.

## Task B1 — 서버

- 모듈 4개 + `@LibraryFeature`(`loft.features.bag-library`, `application.yml` 기본 false, dev·e2e·IT 켬).
- 테이블(예): `library_item(id, owner_id, source, upload_id, track_id, url, title, artist, duration_ms, artwork_url, playable, created_at)` — `(owner_id, track_id)` 유일(SoundCloud), `(owner_id, upload_id)` 유일; `library_folder(id, owner_id, parent_id, name, depth, created_at)` — 같은 부모 안 이름 유일; `library_membership(item_id, folder_id, created_at)`. 다른 BC 테이블로 FK 없음.
- 업로드 곡(R4): 내 업로드는 자동으로 가방 곡이다. M14 전 업로드도 포함한다(조회·쓰기 때 맞추기 또는 이관; 방법은 B1 이 정하고 보고). 업로드 삭제(`UploadDeleted`) → 그 곡과 소속을 지운다. 1,000곡 한도는 SoundCloud 담기만 막는다(업로드는 200MB 용량이 따로 막는다).
- 동시성: 같은 사람의 담기·폴더 쓰기는 사용자 단위로 직렬화하거나 유일 제약으로 막아 중복 곡·한도 초과가 없게 한다.
- 가방에서 큐에 넣기: SoundCloud 곡은 저장된 퍼머링크와 길이로 `QueueService.addSoundCloud`(oEmbed 를 다시 보므로 내려간 곡이 드러난다), mp3 곡은 `addUpload(perform)`. 권한·한도는 playback 이 그대로 판단한다.
- 통합 테스트: 폴더 CRUD·이동·깊이·순환, 중복 담기, 한도, 업로드 자동 포함·삭제, 넣기 성공·`PLY-006`·`PLY-004`·재생 불가 표시, 플래그 꺼짐 404. 문서: ADR-0022, CONTEXT_MAP, NAMING(`LIB-*`), 설계 문서 §(가방·재생) 서버 부분.

## Task B2 — 웹 가방

- 목업 ①②④ 그대로. 데스크톱: 왼쪽 세로 탭(내 노래/아바타) → 머리("내 노래", 설명, 용량) → 폴더 트리 열(전체 곡 + 트리, 펼침/접힘, "+ 새 폴더", 개수) | 경로·"가방에서 찾기"·"+ 곡 추가 ▾" + 곡 목록 | 상세 열. 폰: 목업 ④(경로 드릴다운, ⋯ 메뉴).
- 폴더 관리(이름 바꾸기·옮기기·지우기)는 폴더 줄의 메뉴(데스크톱 우클릭/⋯, 폰 ⋯)로. 지우기는 확인 대화상자("하위 폴더도 지워져요. 곡은 전체 곡에 남아요").
- 링크로 담기 창: 기존 `features/queue-add/model` 의 공유 문구 파서·미리보기 훅을 재사용한다(필요하면 `shared/lib/soundcloud` 쪽으로 옮겨 features 간 import 를 피한다; 옮길 때 queue-add 는 동작이 같아야 한다).
- 플래그 꺼지면 `InventorySongs` 는 지금 그대로(큐에 넣기 포함). 켜지면 새 보관함.

## Task B3 — 담기

- 목업 ③⑤. 지금 곡 영역(오른쪽 패널 `widgets/now-playing`)과 큐 줄(`widgets/play-queue`), 폰 미니 플레이어·시트에 담기 버튼(아이콘+글자, 큐 줄은 아이콘 버튼 + `aria-label`).
- 버튼 상태: SoundCloud → 담기; 내 mp3(`addedBy.id` = 나, `source` UPLOAD) → "가방에 있음"; 남의 mp3 → "담을 수 없음".
- 폴더 고르기는 `entities/library` 의 체크박스 트리를 쓰는 팝오버(데스크톱)/바텀 시트(폰). "+ 새 폴더" 는 그 자리에서 만들고 체크. 저장 = `POST /api/library/items/soundcloud {url: item.sourceUrl, durationMs: item.durationMs, folderIds}`. 성공 토스트, 실패는 팝오버 안 빨간 글.
- 홀 음악 막대(`hall-music-bar`)는 이번 범위가 아니다(R8).

## Task B4 — 큐 곡 추가 탭

- 목업 ⑥⑦. 플래그 켜지면 탭 = 가방에서 | 링크로(기본 가방에서), 꺼지면 지금 그대로(SoundCloud | 내 업로드).
- 가방에서: 데스크톱 왼쪽 트리 열 + 오른쪽 검색·곡 목록, 폰은 경로 줄 드릴다운. 곡 줄마다 "넣기" → `POST /api/library/items/{id}/enqueue`. 성공하면 그 줄 "✓ 넣었어요"(창 유지), 실패는 그 줄 아래 빨간 글(`playbackErrorKey`). 재생 불가 곡은 흐리게 + 넣기 비활성. mp3 의 perform 체크는 지금 UploadsTab 동작을 옮긴다. 가방이 비었으면 "링크로" 탭과 가방 열기를 안내한다.

## Review Focus

- 플래그 꺼짐에서 지금 가방·큐 추가가 그대로인가(테스트로).
- 중복 담기·한도·깊이·순환을 서버가 막는가(웹 검사만으로 막지 않는다).
- 큐 권한·한도를 우회하는 길이 없는가(넣기는 기존 `QueueService` 경로만).
- SoundCloud: 검색·비공식 API 없음, 퍼머링크 표시.
- FSD 경계, i18n(`ko.json`), 44px 터치 대상, 목업과 배치·문구 일치.
