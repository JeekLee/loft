# M20 알림 구현 계획

**목표:**
1. **새 `notification` BC.** 사용자마다 알림함(저장, 읽음, 안 읽은 개수, 접속 중인 사람에게 실시간 전달, 30일 보관)을 소유한다. 다른 BC 는 도메인 이벤트만 낸다("신청 승인됨", "친구 요청 받음" …). notification BC 가 그 이벤트를 받아 알림을 만든다. **어떤 BC 도 notification BC 를 직접 불러 "알림 보내기" 를 하지 않고**, notification BC 도 다른 BC 의 표를 읽지 않는다.
2. **작업실 신청 결과(승인·거절·회수) 이전.** studio BC 는 이벤트를 내고, 남아 있는 확인 안 한 `studio_notice` 는 알림함으로 옮긴다(데이터 이전). `StudioNotice` protobuf 는 일반 알림 push 로 바뀐다(추가만, 옛 메시지는 deprecated).
3. **친구 알림.** "○○님이 친구 요청을 보냈어요", "○○님이 친구 요청을 수락했어요" 가 알림이 되어 실시간으로 온다. 친구 목록 20초 폴링은 push 로 바뀐다.
4. **알림함 UI(알림함)**, 승인된 목업대로.

**왜(사용자, 2026-11-12):** 알림을 가진 BC 가 없다. 작업실 결과는 studio BC 의 `studio_notice`(V6)에, 친구 요청은 알림 없이 20초 폴링에 흩어져 있다. 먼저 있는 것을 새 BC 로 모으고 알림함을 더한다. 쪽지·단골 작업실 라이브 같은 새 종류는 다음 마일스톤에서 이 BC 위에 얹는다.

**승인된 디자인:** 목업 https://claude.ai/artifact/6bkHMNuRS56SuYuQ67hwG9 (아트보드 6개: ① 닫힘·종, ② 열림·목록, ③ 거절 이유 펼침·친구 수락 뒤, ④ 빈 상태, ⑤ 폰 종, ⑥ 폰 시트). 사본: `.superpowers/sdd/2026-11-12-m20-notifications/mockup/project/*.dc.html`. 목업과 아래 내용은 구속력이 있다.

오케스트레이터 판정은 레저 `.superpowers/sdd/2026-11-12-m20-notifications/progress.md` 의 "Rulings"(R1…)이고, 이 문서와 다르면 판정이 이긴다.

## 이름

- BC·모듈: `notification` (`notification/notification-{domain,app,api,infra}`). 도메인 `Notification`(알림 하나), `NotificationKind`, `Inbox`(한 사람의 알림 모음 = 개념 이름, 표 아님).
- 화면 글자: "알림"(창 제목), 종 버튼 aria "알림 N개".
- 이미 있는 이름과 헷갈리지 않기: `StudioNotice`/`studio_notice`(옛 신청 결과, 이번에 이전), `StudioAnnouncement`(M19 작업실 공지, 그대로), bulletin `Notice`(게시판 공지, 그대로). 이번 기능은 어디서도 "notice" 라는 새 이름을 만들지 않는다.

## 사용자에게 보이는 기본값 (먼저 읽기)

- **종(①, 폰 ⑤):** 월드 화면 오른쪽 위, **설정 톱니 왼쪽**. 홀·복도·작업실 어디서나 같은 자리. 안 읽은 개수 배지, 10개 이상이면 "9+", 0 이면 배지 없음. 44px.
- **열기(②):** 데스크톱은 종 아래 드롭다운, 폰은 바텀 시트(44px 목표, ✕ 닫기). 최신순. 행 = 종류별 작은 픽셀 아이콘, 한 줄 문장, 상대 시간("방금", "3분 전", "1시간 전", "어제", "11월 3일"), 안 읽은 행은 점 + 조금 밝은 배경. **열면 보이는 알림이 읽음이 된다.** 머리말 "알림" + "30일 지나면 저절로 지워져요". 모두 지우기 없음.
- **빈 상태(④):** "새 알림이 없어요."
- **종류와 동작:**

| 종류 | 행 글자 | 동작 |
|---|---|---|
| 신청 승인 | 작업실 신청이 승인됐어요 · **2층 3번** | "작업실로 이동하기" (`VisitOwnStudio`, R12) |
| 신청 거절 | 작업실 신청이 거절됐어요 | "이유 보기 ⌄" → 이유를 행 안에 펼침(③) |
| 회수 | 작업실이 회수됐어요 · 3층 1번 | "이유 보기 ⌄" |
| 친구 요청 받음 | **○○**님이 친구 요청을 보냈어요 | 행 안 **수락 / 거절**. 누른 뒤 결과("친구가 됐어요" / "거절했어요") |
| 친구 요청 수락됨 | **○○**님이 친구 요청을 수락했어요 | 누르면 오른쪽 패널 친구 탭 |

- 다른 곳에서 이미 수락·거절·취소된 친구 요청은 버튼 대신 마지막 상태를 보인다. 낡은 동작은 절대 내지 않는다.
- **작업실 결과 카드는 남는다.** 오늘처럼 들어올 때 크게 뜬다. 카드의 "확인" = 그 알림 읽음, 알림함에서 읽음 = 카드 확인. 승인 카드·행의 "작업실로 이동하기"는 `VisitOwnStudio`로 현재 자기 작업실에 바로 입장하고 성공 시 읽음 처리한다(이미 안에 있거나 회수·반납된 경우 숨김, R12). 단 하나의 진실: 알림 항목.
- **범위 밖:** 모바일 push, 메일, 종류별 끄기, 쪽지, 게시판·작업실 공지(각 BC 의 콘텐츠로 남음).
- Loft 토큰·프레임·픽셀 스타일, M17 반복 글자 금지. 한국어 문장은 `word-break: keep-all`(M19 공지 글자와 같이).

## 전역 제약

- **기능 플래그(병렬 규칙 11):** 웹 `VITE_FEATURE_NOTIFICATIONS` → `features.notifications`, 서버 `loft.features.notifications`(`LOFT_FEATURES_NOTIFICATIONS`, application.yml 기본 false). dev·e2e·vitest·IT 에서 켬. **꺼져 있으면 오늘 그대로:** 알림 API 404, push 없음, 종 없음, 작업실 결과 카드는 지금처럼 `GET /api/me/studio` 의 `notices` 로, 친구 목록은 지금처럼 20초 폴링. LAUNCH 커밋에서 켠다.
- **서버는 플래그와 상관없이 같은 데이터를 쓴다(R4):** studio BC 는 이번 릴리스 동안 `studio_notice` 도 계속 쓰고(플래그 off 경로), 같은 트랜잭션에서 이벤트를 낸다. notification BC 는 플래그와 상관없이 이벤트를 받아 알림을 저장한다(사용자에게 안 보이는 서버 변경). 플래그는 REST·push·웹만 가른다. 그래서 켜고 끄기가 양방향으로 안전하다. `studio_notice` 와 그 쓰기, `StudioNotice` push 는 다음 릴리스에서 지운다(TECH_DEBT 에 기록).
- **BC 경계:** studio·social 은 자기 `application/event` 에 이벤트 record 를 두고 `ApplicationEventPublisher` 로 낸다. notification-infra 의 어댑터가 받는다(기존 `playback-infra/studio/StudioQueueCleanup` 과 같은 방향). notification BC 는 studio·social 의 표나 서비스로 알림을 만들지 않는다. 이름 표시는 identity 의 공개 조회 포트로(기존 `IdentitySocialMembers` 와 같은 방식). `docs/CONTEXT_MAP.md` 에 간선 추가.
- **Flyway:** 작업자는 `V960__…` 로 쓰고 오케스트레이터가 merge 직전 다음 빈 번호로 바꾼다(지금 V24). **ADR:** 0028, S1 이 쓴다.
- **Protobuf:** 추가만. 새 파일 `notification.proto`, `ServerMessage` oneof 블록 **M20 = 220–229**. `StudioNotice studio_notice = 65` 는 `[deprecated = true]` 로 두고 번호 재사용 금지.
- **오류 코드:** 접두 `NTF-`(`docs/NAMING.md` 에 등록).
- **텍스트 안전:** 알림 글자는 일반 텍스트로만 렌더(HTML 금지). 이유(reason)는 줄바꿈 유지.

## 데이터 모델 (S1)

`notification`:

| 열 | 형 | 설명 |
|---|---|---|
| `id` | varchar | UUID v7 문자열(기존 id 방식) |
| `recipient_id` | uuid | 받는 사람(identity `UserId`) |
| `kind` | varchar check | `STUDIO_APPROVED`, `STUDIO_REJECTED`, `STUDIO_REVOKED`, `FRIEND_REQUEST_RECEIVED`, `FRIEND_REQUEST_ACCEPTED` |
| `actor_id` | uuid null | 이름을 보일 상대(친구 종류). 이름은 저장하지 않고 읽을 때 identity 에서 푼다 |
| `payload` | jsonb | 종류별 값: 작업실 = `studioName`, `floor`, `slot`, `reason`; 친구 요청 받음 = `state`(`PENDING`/`ACCEPTED`/`DECLINED`/`CANCELLED`) |
| `dedupe_key` | varchar unique | 이벤트 하나 = 알림 최대 하나(R6) |
| `created_at` | timestamptz | |
| `read_at` | timestamptz null | |

색인: `(recipient_id, created_at desc, id desc)` 최신순 페이지, `(recipient_id) where read_at is null` 안 읽은 개수, `(created_at)` 보관 정리.

**데이터 이전(V24, 추가만):** 표를 만들고, `acked_at is null` 인 `studio_notice` 를 `STUDIO_*` 알림으로 복사한다(`dedupe_key = 'studio-notice:' || id`, `read_at` null, `created_at` 그대로, 30일 넘은 것은 옮기지 않음). 실시간 경로도 같은 키를 쓰므로 겹쳐도 하나만 남는다. `studio_notice` 는 지우지 않는다(R4).

## REST 계약 (S1 구현, W1·W2 소비)

모두 로그인 필요, 자기 알림만. 플래그 off = 404.

| 메서드·경로 | 몸통 / 응답 |
|---|---|
| `GET /api/me/notifications?before=<id>&limit=<1..50, 기본 20>` | `{ items: NotificationItem[], unreadCount, nextBefore: string \| null }` 최신순(30일 이내) |
| `GET /api/me/notifications?filter=unread-studio` | 30일 이내 안 읽은 `STUDIO_*`, 오래된 순 최대 50개, 같은 응답 모양·`nextBefore=null` (R23) |
| `POST /api/me/notifications/read` | `{ ids: string[] }` (1–100개, 남의 id·없는 id 는 조용히 무시) → `{ unreadCount }` |

`NotificationItem` = `{ id, kind, createdAt, read, actor: { userId, displayName, tag } \| null, studio: { name, floor, slot, reason } \| null, friendRequest: { state } \| null }`. 탈퇴한 상대는 `actor.displayName = null` → 웹이 "탈퇴한 사용자"(기존 문구)로 보인다(R10).

## 실시간 (S1)

- `NotificationsChanged`(= 220): `{ repeated NotificationItem upserted = 1; uint32 unread_count = 2; }`. **받는 사람 자신의 연결에만, direct(seq 0)**, 월드 범위. 새 알림, 친구 요청 상태 변경, 읽음 처리(R21: 이 요청이 실제 읽음으로 바꾼 항목만 `read=true`로 upsert + 개수; 이미 읽음·남의 id·없는 id 제외, 변경 없으면 개수만 push)마다 보낸다.
- **저장 먼저, 그다음 push.** push 는 커밋 뒤에만. 오프라인이면 다음 로드에 REST 로.
- **재연결·resume 은 이벤트가 아니다(M19 R18):** 연결될 때(처음·재연결) 웹은 REST 첫 페이지를 다시 받는다. 카드는 "안 읽은 작업실 알림" 상태에서 그려지므로 resume 이 카드를 새로 띄우지 않는다.

## 웹 (W1, W2)

- `entities/notification`: 타입, `notificationApi`, 쿼리 키 `["me", "notifications"]`(페이지)·`["me", "notifications", "unread-studio"]`(카드), push 적용(R21: 읽음 항목도 upsert + 개수), 배지 값, 상대 시간 형식, 행 문장(종류 → 문장).
- `widgets/notification-inbox`: 종 + 데스크톱 드롭다운 + 폰 시트 + 행. `GameHud` 는 설정 톱니 왼쪽 자리(slot prop)를 열고, `pages/home` 이 플래그 켜졌을 때 종을 넣는다(위젯끼리 import 금지).
- 작업실 결과 카드(`widgets/studio-notice`): 플래그 켜지면 `entities/notification` 의 별도 `unread-studio` 쿼리(R23)로 안 읽은 `STUDIO_*` 알림을 오래된 순 카드로, "확인" = `read { ids:[id] }`. 꺼지면 오늘 그대로.
- 친구 행(W1, R19): 수락·거절은 **기존 social 엔드포인트**(`useFriendMutations`), 성공 뒤 서버 push 가 행 상태를 바꾼다(낙관적 표시보다 서버 상태 우선). 수락됨 행의 친구 탭 열기도 W1 소유다.
- 친구 갱신(W2, R22): `FriendsChanged`·친구 종류 알림이 무효화한다. presence에는 이벤트가 없어 목록이 열리고 문서가 보일 때만 30초 갱신하며 focus/visibility 갱신도 유지한다. 플래그 off는 기존 20초다.

## 오류 코드 (`docs/NAMING.md`)

| 코드 | 뜻 |
|---|---|
| `NTF-001` | 읽음 요청의 `ids` 가 비었거나 100개 초과 |
| `NTF-002` | `limit`/`before` 가 잘못됨 |

(남의 알림은 오류 없이 무시 = 존재를 드러내지 않는다.)

## 작업 분할

| 단위 | 내용 | 의존 |
|---|---|---|
| PLAN | 이 문서 | — |
| S1 | notification BC 4모듈 + V24(표·이전) + 작업실 이벤트 소비 + REST + proto 220 + push 어댑터 + 30일 정리 + 계정 삭제 + 플래그 + ADR-0028 + NAMING·CONTEXT_MAP. 친구 종류는 **계약(종류·payload·proto)까지** 정의 | PLAN |
| S2 | social 이벤트(요청 보냄·수락·닫힘) + notification 의 친구 소비자(받음/수락됨 생성, 요청 상태 갱신 + push) | S1 |
| W1 | `entities/notification` + 종·드롭다운·시트·행(모든 종류의 그림과 글자, 작업실 동작·친구 수락/거절/상태·친구 탭 열기) + 카드 이전 (R19) | S1 계약 |
| W2 | 친구 폴링·presence 30초 갱신·push 무효화만 (R19·R22) | W1 entity 커밋, S2 계약 |
| L | live spec: 친구 요청 실시간 배지, 알림함에서 수락, 승인 카드 ↔ 알림 읽음, resume 중복 없음, 플래그 off | S1·S2·W1·W2 |
| WRAP | 최종 리뷰, FW, LAUNCH(플래그 켬), 전체 e2e 1회, 스크린샷 GO, 배포 | 모두 |

### Task S1 — notification BC (server + packages/protocol)
판정 R1–R8, R10, R11. 레저 `S1-spec.md`.

### Task S2 — 친구 이벤트 (server)
판정 R6, R7, R13. 레저 `S2-spec.md`.

### Task W1 — 알림함 (apps/web)
판정 R8, R12, R14–R16. 목업 ①–⑥. 레저 `W1-spec.md`.

### Task W2 — 친구 갱신 (apps/web)
판정 R19, R22. 레저 `W2-spec.md`.

### Task L — live spec
레저 `L-spec.md`.

### WRAP
최종 리뷰 → FW → LAUNCH → 전체 `e2e:live` 1회 → 스크린샷(1920·412) GO → 배포 잠금 → 정리.

## Review Focus

- 이벤트 하나 = 알림 하나(같은 이벤트 두 번, 이전과 실시간이 겹침, 재시도).
- 저장 실패 때 원래 동작(승인 등)과 알림이 같이 롤백되는가, push 는 커밋 뒤에만 나가는가.
- 남의 알림을 읽거나 읽음 처리할 수 없는가(id 추측 포함).
- 플래그 off 에서 오늘과 완전히 같은가(카드, 폴링, API 404, push 없음).
- resume·재연결이 알림을 중복하거나 카드를 새로 띄우지 않는가.
- 낡은 친구 동작(이미 끝난 요청의 수락 버튼)이 절대 안 보이는가.
- 30일 정리가 짧은 트랜잭션으로 나뉘는가. 계정 삭제 때 그 사람 알림함이 지워지는가.
