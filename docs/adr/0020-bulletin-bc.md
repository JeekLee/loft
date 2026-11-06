# ADR-0020: 게시판 공지의 bulletin BC와 마지막 확인 시각

- Status: Accepted (2026-11-06)
- 근거: M11 계획 Task N1, 판정 R3·R5·R6, ADR-0011

## Context

1층 게시판 공지는 모든 회원이 읽고 관리자가 작성한다. 작업실 신청 결과를 전달하는
`studio`의 `StudioNotice`와 수명주기·대상·읽음 규칙이 다르다. `admin`은 관리자 화면용
유스케이스라는 역할이며, 회원이 읽는 게시판 공지의 소유자가 되기에는 맞지 않는다.

## Decision

- 아홉 번째 BC `bulletin`이 `Notice`와 사용자별 `NoticeReader`를 소유한다.
  ADR-0011에 따라 domain·app·infra·api 네 모듈을 만들고 조립 루트는 api만 붙인다.
- 다른 BC에 대한 유일한 의존 방향은 `bulletin → identity`다. bulletin-app의 자체 포트
  `BulletinMembers`를 bulletin-infra에서 identity-app `UserRepository`로 구현해 현재 관리자
  역할과 작성자의 이름·태그를 읽는다. 세션의 역할만 신뢰하지 않는다(KI-005).
- `Notice`의 id는 UUID v7, 작성자는 bulletin 자체 값 객체 `AuthorId`다. 제목은 앞뒤 공백
  제거 후 1–60 코드 포인트, 본문은 1–2000 코드 포인트다. 본문은 CRLF·CR을 LF로 바꾸고
  줄바꿈을 유지한다. 수정은 `updatedAt`만 바꾸며 `createdAt`을 보존한다.
- 읽음은 공지별 행 대신 `bulletin_reader(user_id, last_seen_at)` 한 행으로 저장한다.
  공지 탭을 열 때 서버의 주입된 `Clock` 시각을 upsert한다. 아직 본 적이 없거나
  `lastSeenAt`이 null이면 공지가 하나라도 있을 때 unread다. 그 외에는 전체 공지 중
  `createdAt > lastSeenAt`인 것이 있으면 unread다. 수정은 다시 unread로 만들지 않는다.
- 회원 목록은 고정 먼저, 그 안에서 생성 시각 내림차순(동률이면 id 내림차순), 최대 50개다.
  unread는 이 제한 밖의 공지까지 검사한다. 관리자 목록은 같은 정렬의 전체 목록이다.
- 테이블은 `bulletin_notice`, `bulletin_reader`이며 다른 BC로의 FK는 두지 않는다.
  `UserDeletedEvent`를 AFTER_COMMIT에 받아 새 트랜잭션에서 reader를 지우고 작성자 id를
  null로 바꾼다. 공지 자체와 만든 시각은 남긴다.
- 실시간 push나 기능 플래그는 추가하지 않는다. 클라이언트는 앱 시작·1층 도착·창 포커스에
  다시 조회한다(R3·R11). API 속도 제한은 회원 목록 60/분, seen 30/분, 관리자 쓰기 합계 30/분이다.

## Consequences

읽음 저장량은 사용자 수에 비례하며 여러 기기에서 공유된다. 중요한 수정 내용을 다시
알리려면 새 공지를 작성해야 한다. 실시간 push가 없어 새 공지 점은 다음 조회 때 나타난다.
관리자 작성 기능과 회원 읽기 기능은 한 언어·한 BC를 쓰며 작업실 분양 결과 알림과 섞이지 않는다.
