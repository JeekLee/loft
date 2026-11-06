# M12 작업실 관리 고도화 구현 계획

> **에이전트 작업자용:** Orca 오케스트레이터가 단위마다 구현 워커(Codex) → 읽기 전용 리뷰 워커(Codex) → 수정 라운드(최대 5) → rebase merge PR(`Closes`)로 실행한다. 판정 번호(R1…)는 원장 `.superpowers/sdd/2026-11-06-m12-studio-mgmt/progress.md` 의 "Rulings" 를 가리키며, 계획과 다르면 원장이 우선한다.

**목표:** 분양받은 작업실의 주인이 작업실 컴퓨터(M11)의 "작업실 관리" 창에서 문 사진, 명판 색, 한 줄 소개, 단골, 내보내기, 큐 권한을 관리한다. 같은 층의 모든 사람이 문에서 사진·명판 색·소개를 보고, 문 사진은 신고할 수 있으며 관리자가 내릴 수 있다. 기준 코드는 운영 `c395430e`(M11/M11b).

## 사용자에게 보이는 기본값 (먼저 읽기)

| 항목 | 기본값 | 근거 |
|---|---|---|
| 문 사진 | 주인이 올린 사진이 그 작업실 문의 네모난 창 패널에 보인다. 같은 층의 모든 사람에게 보인다. 사진이 없으면 지금 문 그대로 | 사용자 결정 1 |
| 사진 픽셀화 | 고를 때 브라우저에서 정사각형으로 자르고(위치 조정 가능) **20×20 픽셀**로 줄인 뒤 Loft 아트 팔레트 색으로만 바꾼다(디더링 없음). 올리기 전에 미리보기를 보여 준다 | R2, R3, R4 |
| 원본 사진 | 서버로 보내지 않는다. 서버는 픽셀화된 20×20 PNG 만 받아 저장한다 | R2 |
| 사진 제한 | jpg·png·webp, 5MB 이하(가로·세로 8192px 이하). 사진 올리기·바꾸기는 1시간에 6번까지 | R2, R7 |
| 사진 내리기 | 주인은 언제든 지우거나 바꾼다. 관리자는 관리자 화면(신고 탭의 문 사진 신고, 작업실 탭)에서 내린다 | 사용자 결정 1, R11 |
| 사진 신고 | 사진이 걸린 문 앞에 서면 보이는 소개 말풍선의 "신고" 버튼으로 M3 신고 양식(사유·설명)을 연다. 신고는 관리자 신고 탭에 "문 사진" 으로 뜬다 | R10 |
| 명판 색 | 8색 중 하나: 보라·민트·호박·분홍(지금 색) + 하늘·주황·잎새·상아(새 색, 아트 팔레트, 이름 글자와 대비 확인). 기본은 지금처럼 칸 번호 색(1 보라, 2 민트, 3 호박, 4 분홍) | R8 |
| 한 줄 소개 | 0–80자, 한 줄(줄바꿈은 공백으로). 문 앞에 서면 문 위에 픽셀 글꼴 말풍선으로 보이고, 게시판 작업실 탭의 작업실 줄에도 보인다. 신청 때 쓴 소개(관리자 심사용, 0–200자)와는 따로다 | R9 |
| 단골 | 주인이 `이름#1234` 를 정확히 입력하거나 "안에 있는 사람" 에서 골라 추가·삭제. 최대 50명. 단골은 잠긴 작업실에 비밀번호 없이 들어간다. 목록은 주인만 본다. 단골에게 따로 알리지 않는다 | R12 |
| 내보내기 | 주인이 안에 있는 사람(주인 자신 제외)을 고르고 "내보내기" 또는 "내보내고 10분 / 30분 / 60분 동안 못 들어오게" 를 고른 뒤 확인. 내보내진 사람은 문 앞으로 나가고 화면 가운데 알림을 본다: "작업실 주인이 내보냈어요" (+ "N분 뒤에 다시 들어갈 수 있어요"). 금지 시간 동안 들어오려 하면 "N분 뒤에 들어갈 수 있어요". 관리자는 금지에 막히지 않는다. 단골이어도 금지가 우선한다 | R13, R14 |
| 큐 권한 | 분양 작업실 주인이 고른다: **누구나**(기본, 지금 규칙) / **주인과 단골만**. "주인과 단골만" 이면 남이 넣은 곡의 삭제·건너뛰기와 모든 곡의 순서 바꾸기는 안에 있는 주인·단골만 한다. 자기가 넣은 곡의 삭제·건너뛰기는 계속 넣은 사람이 한다. 공개 작업실은 M4 규칙 그대로(넣은 사람 + 관리자) | R15 |
| 관리 창 | 작업실 컴퓨터 "작업실 관리" 창에 섹션을 더한다(배치·탭 구성은 목업에서 정하고 사용자가 승인). 주인이 아닌 사람의 "작업실 정보" 에는 사진·명판 색·소개가 읽기 전용으로 보인다 | 사용자 결정 |
| 글꼴 | 창·패널·대화상자는 Pretendard. 픽셀 글꼴(Galmuri)은 월드 캔버스 글자(이름표, 프롬프트, 문 명판, 문 소개 말풍선)에만 | 사용자 규칙(M11b) |

## 전역 제약

- **UI 는 목업 승인 뒤에 구현한다**(K0 → 플래너 → 사용자). 서버·데이터·프로토콜·팔레트 내보내기(K1, K2, K2Q)는 승인 전에 시작한다.
- UI 작업자는 UI UX Pro Max 스킬(`~/.agents/skills/ui-ux-pro-max`)을 Loft 토큰(`apps/web/src/shared/ui/tokens`)과 M8 창 프레임(C 프레임, 각진 모서리·챔퍼, 왼쪽 세로 탭, 휴대폰 전체 화면) 위에서 쓴다. 터치 대상 40px, i18n(`ko.json`), FSD. 화면 가운데 알림은 M11b 규칙(상호작용 결과가 아닌 알림 → 화면 가운데, 하나만, 포인터 통과, 2.5–3초)을 따른다.
- 서버는 BC 규칙(ADR-0011, `docs/CONTEXT_MAP.md`, ArchUnit, Gradle `loft.module-boundaries`)과 단일 액터 규칙(ADR-0002/0010)을 지킨다. 새 BC 간선은 둘뿐이다: `studio → upload`(K1, R5), `moderation → studio`(K5, R10). CONTEXT_MAP 표와 ArchUnit 허용 목록을 같은 커밋에서 맞춘다.
- 프로토콜 변경은 추가만 한다(필드·메시지·enum 값 추가, 번호 재사용 없음): K1 `StudioSlot` 꾸밈 필드, K2 `KickFromStudio`·`StudioExitReason.KICKED`·금지 시각, K2Q `PlaybackState` 큐 권한.
- Flyway 는 단위에서 임시 `V9xx`(K1 `V914`, K2 `V915`, K2Q `V916`, K5 `V917`)로 쓰고 merge 때 다음 빈 번호로 바꾼다(지금 V13 다음 = V14).
- 에러 코드 범위를 미리 나눈다: K1 `STU-015`–`019`, K2 `STU-020`–`029`, K5 `MOD-008`–`009`. 큐 권한 거절은 기존 `PLY-006`.
- 게이트: 스타일만 바꾸는 단위 = 루트 `corepack pnpm lint`·`typecheck`·`test`·`build`. 기능 단위 = 루트 + 헤르메틱 e2e 전체 + 바뀐 면을 건드리는 live 스펙. 서버를 건드리면 `cd apps/server && ./gradlew build integrationTest`. 전체 `e2e:live` 는 마지막에 한 번.
- M11b(가운데 알림, 소파)가 같은 때 돌 수 있다. `world-notice`·`world-map` 프롬프트를 건드리는 단위(K3, K4)는 자주 rebase 한다.

## 단위와 웨이브 (R1)

| 단위 | 내용 | 이슈 | 웨이브 |
|---|---|---|---|
| PLAN | 이 계획 | #313 | 0 |
| K0 | 목업(정적 HTML/PNG, 실제 맵 캡처, 1920 + 412×915) | #314 | 1 |
| K1 | 서버: 문 꾸밈(사진 검증·저장·제공, 명판 색, 한 줄 소개), 관리자 사진 내리기, 팔레트 내보내기, `StudioSlot` 필드 | #315 | 1 |
| K2 | 서버: 단골, 내보내기·금지, 입장 판정, `KickFromStudio` | #316 | 1 |
| K2Q | 서버: 큐 권한 설정(playback) | #317 | 2 (K2 뒤) |
| K3 | 월드: 명판 8색 스프라이트, 문 창 패널, 사진·명판 색·소개 그리기, 게시판 작업실 탭 소개 | #318 | 2 (승인 + K1 뒤) |
| K5 | 문 사진 신고(moderation 대상 + 웹 흐름) + 관리자 내리기 UI | #320 | 2 (승인 + K1 뒤) |
| K4 | 작업실 관리 창 섹션 + 정보 보기 + 내보내진 사람 가운데 알림 | #319 | 3 (승인 + K1·K2·K2Q 뒤) |
| K6 | 문서: 설계 §4.2, NAMING, CONTEXT_MAP, 목업 자산 | #321 | 4 |

## Task K0: 목업 (#314)

- 정적 HTML/CSS + PNG, 저장소 밖 `.superpowers/sdd/2026-11-06-m12-studio-mgmt/mockups/`. 배경은 실제 맵 캡처(MSW 개발 목업 또는 live e2e 하네스).
- 데스크톱 1920×1080 + 휴대폰 412×915:
  1. 복도의 문: 사진 + 색 명판(픽셀화 전 원본과 20×20 픽셀화 결과 나란히, 줌 2·3·4), 명판 8색 견본과 대비 표, 문 앞 소개 말풍선(+ 신고 버튼).
  2. 관리 창 섹션: 사진 올리기·자르기·미리보기·지우기, 명판 색 고르기, 한 줄 소개, 단골(목록·`이름#1234` 추가·안에 있는 사람에서 추가·삭제·50명 꽉 참), 내보내기(사람 고르기·시간 고르기), 큐 권한. 주인 아닌 사람의 정보 보기.
  3. 내보내기 확인 대화상자와 내보내진 사람의 가운데 알림, 금지 중 입장 시도 알림.
  4. 문 사진 신고 흐름.
  5. 관리자 화면에서 사진 내리기(신고 탭, 작업실 탭).
- `mockups/README.md`(한국어): 파일별 설명, 스킬 질의, 대비 4.5:1 확인, 사용자에게 물을 것.

## Task K1: 문 꾸밈 서버 (#315)

**Files:** `apps/server/studio/*`, `apps/server/upload/*`(작은 이미지 객체 유스케이스), `setting/database` 마이그레이션, `protocol`/`packages/protocol`(`StudioSlot`), `world-infra` 의 작업실 어댑터(슬롯 채우기), `packages/art`(팔레트 JSON 내보내기), ArchUnit·CONTEXT_MAP(`studio → upload`), 웹 생성 타입(`gen:api`).

- [ ] 팔레트: `packages/art` 가 아트 팔레트를 `palette.json`(이름·RGB, 순서 고정)으로 내보내고 커밋한다. 서버는 Gradle 이 클래스패스로 복사(맵과 같은 길), 웹은 패키지에서 읽는다. 테스트가 `palette.py` 와 일치를 확인한다.
- [ ] 도메인: `DoorPlateColor`(8개: `VIOLET`·`MINT`·`AMBER`·`PINK`·`SKY`·`ORANGE`·`LEAF`·`BONE`, null = 칸 기본색), `DoorIntro`(NFC, 줄바꿈 → 공백, 앞뒤 공백 제거, 0–80 코드 포인트), `DoorPhoto`(객체 키 + 버전). 분양 작업실만, 끝난 작업실은 `STU-013`.
- [ ] 사진 검증(R2): 받은 바이트가 PNG, 정확히 20×20, 모든 픽셀 불투명이고 팔레트 색, 16KB 이하. 서버가 다시 인코딩해(메타데이터 제거) 저장한다. 어긋나면 `STU-0xx`.
- [ ] 저장(R5, R6): upload BC 에 작은 공개 이미지 유스케이스(넣기·지우기·읽기, M5 `ObjectStore`·지연 삭제 대기열 재사용). 키 `door-photos/<studioId>/<version>.png`. 바꾸면 옛 객체를 지우고, 반납·회수·탈퇴 때도 지운다.
- [ ] API(주인, CSRF, 속도 제한): `PUT /api/me/studio/door-photo`(PNG 본문 또는 multipart) 6/시간, `DELETE /api/me/studio/door-photo`, `PUT /api/me/studio/door-plate` `{color|null}`, `PUT /api/me/studio/door-intro` `{intro}` 30/분. 읽기: `GET /api/studios/{id}/door-photo?v=<버전>` → `image/png`(같은 출처, 버전이 맞으면 `Cache-Control: private, max-age=31536000, immutable`, 서버 메모리 캐시). `GET /api/studios/{id}` 와 `/api/me/studio` 에 꾸밈 필드 추가. 관리자 `DELETE /api/admin/studios/{id}/door-photo`.
- [ ] 이벤트 `StudioDoorChanged` → world 가 그 층에 `StudioSlotUpdated` 를 보낸다. `StudioSlot` 에 `plate_color`(문자열, 빈 값 = 기본), `intro`, `photo_version`(0 = 없음) 추가. 게시판 작업실 탭이 쓰는 `FloorList` 도 같은 `StudioSlot` 이다.

## Task K2: 단골·내보내기 서버 (#316)

**Files:** `apps/server/studio/*`, `world/*`(액터 명령·입장 판정·어댑터), `runnable/server` 실시간 어댑터, `protocol`, 마이그레이션.

- [ ] 단골(R12): 테이블 `studio_regular(studio_id, member_id, added_at)`, 작업실당 50명(`STU-0xx`), 주인 자신 불가. API `GET /api/me/studio/regulars`(이름#태그), `POST /api/me/studio/regulars` `{nickname}` 또는 `{userId}`, `DELETE /api/me/studio/regulars/{userId}`. 이름#태그는 정확히 일치만(검색·자동완성 없음). 탈퇴하면 행을 지운다.
- [ ] 입장 판정: 잠긴 작업실에서 단골은 비밀번호 없이 들어간다. 금지 중이면(관리자 아님) `STU-0xx` + 남은 시간. 판정은 액터 밖(비밀번호 확인과 같은 길).
- [ ] 내보내기(R13): 클라이언트 → 서버 `KickFromStudio{user_id, ban_minutes ∈ {0,10,30,60}}`. 액터가 보낸 사람 = 그 방 작업실의 주인, 대상이 방 안·주인 아님을 확인하고, 금지가 있으면 먼저 저장(`studio_ban(studio_id, member_id, until)`)한 뒤 대상을 문 앞으로 내보낸다(`StudioExited` 이유 `KICKED`, 금지 끝 시각). 주인에게 결과/에러를 직접 답한다.

## Task K2Q: 큐 권한 (#317)

**Files:** `apps/server/playback/*`, 마이그레이션, `protocol`(`PlaybackState`), 웹 생성 타입.

- [ ] `QueuePolicy`(`ANYONE` 기본, `OWNER_AND_REGULARS`)를 분양 작업실 채널 설정으로 저장. `PlaybackPermissions` 에 R15 규칙. 단골 여부는 기존 `StudioDirectoryView` 포트를 넓혀 studio 에서 읽는다. API `PUT /api/studios/{id}/playback/queue-policy`(주인만, 지연 D 와 같은 규칙). `PlaybackState` 에 정책을 싣고, 웹이 버튼을 같은 표로 보이게 한다(단골 여부는 `GET /api/studios/{id}` 의 `viewerIsRegular`).

## Task K3: 문 그리기 (#318)

**Files:** `packages/art`(명판 4색 추가, 문 창 패널과 사진 자리 속성), `maps`(필요하면), `apps/web/src/widgets/world-map`, 게시판 작업실 탭.

- [ ] 명판 8색 스프라이트(팔레트 스왑), 명판 글자 대비 4.5:1, 문 창 패널에 20×20 사진 자리(타일 속성). 엔진: 슬롯의 `plate_color` 로 스프라이트, `photo_version` 이 있으면 `GET /api/studios/{id}/door-photo?v=` 를 텍스처로(픽셀 그대로, 줌 2–4), 문 앞에 서면 소개 말풍선(픽셀 글꼴). 게시판 작업실 탭 줄에 소개.

## Task K4: 작업실 관리 창 (#319)

**Files:** `apps/web/src/widgets/studio-computer`, `features/*`(사진 자르기·픽셀화, 단골, 내보내기, 큐 권한), `entities/world`(쫓겨남 처리), `widgets/world-notice`, `ko.json`.

- [ ] 승인된 목업대로 섹션을 만든다. 픽셀화는 `palette.json` 으로 브라우저에서(정사각형 자르기 → 20×20 → 팔레트 최근접색). 내보내진 사람·금지 중 입장은 가운데 알림.

## Task K5: 문 사진 신고와 관리자 내리기 (#320)

**Files:** `apps/server/moderation/*`(신고 대상), CONTEXT_MAP·ArchUnit(`moderation → studio`), 마이그레이션, `apps/web`(신고 흐름, `pages/admin` 신고·작업실 탭).

- [ ] 신고에 대상 종류(사람 / 문 사진: 작업실 id + 사진 버전)를 더한다. 문 사진 신고의 대상 사람은 서버가 작업실 주인으로 정한다(클라이언트가 보내지 않음). 사진 없는 작업실은 `MOD-0xx`. 관리자 신고 탭에 사진(지금 사진, 신고 뒤 바뀌었으면 표시)과 "사진 내리기".

## Task K6: 문서 (#321)

- [ ] 설계 §4.2(작업실 관리), NAMING(단골, 내보내기, 문 사진, 명판 색, 한 줄 소개, 큐 권한), CONTEXT_MAP(새 간선·테이블), 승인된 목업을 `docs/superpowers/specs/assets/m12/` 로.

## Review Focus

- 원본 사진이 서버·저장소·로그 어디에도 남지 않는가. 서버 검증이 크기·팔레트·불투명을 모두 강제하는가(손본 클라이언트 가정).
- 권한: 꾸밈·단골·내보내기·큐 권한은 활성 분양 작업실 주인만, 관리자 내리기는 DB 역할(KI-005), CSRF, 속도 제한.
- 내보내기: 주인·관리자 경계, 금지 저장이 내보내기보다 먼저, 금지가 관리자를 막지 않음, 단골보다 금지가 우선, 액터 안에서 I/O 없음.
- 큐 권한: 공개 작업실 규칙 불변, 자기 곡 예외, 웹 버튼 표와 서버 표 일치.
- 프로토콜은 추가만, 생성 코드 재생성, 옛 클라이언트가 새 필드 없이 동작.
