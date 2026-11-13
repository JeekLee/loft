# ADR-0029: 옛 작업실 결과 전달 제거

- Status: Accepted (2026-11-13)
- ADR-0028의 옛 결과 병행 저장·플래그 롤백(R4)과 옛 확인 → 알림 읽음 다리(R26)를 일부 대체한다. 폐기된 푸시(R17)도 제거한다.

## Context

M20 알림함이 작업실 승인·거절·회수 결과를 저장하고 전달한다. 홈 카드는 알림함의 `?filter=unread-studio`를 읽는다(R23). 사용자는 대체된 전달 경로와 알림 기능 플래그의 즉시 제거를 승인했다.

## Decision

- 옛 결과 테이블·쓰기·저장소·확인 서비스와 API, 월드 푸시, 웹 카드 및 게시판 확인 경로를 제거한다. 작업실 도메인 이벤트와 알림함 저장·읽음·푸시는 유지한다.
- 알림함은 항상 켜진 동작으로 통합한다. 친구 목록은 열려 있고 문서가 보일 때만 30초마다 재조회하며 포커스·가시성 복귀 재조회도 유지한다.
- 결정 식별키(B5)는 승인 `studio-decision:application:<applicationId>:approved`, 거절 `studio-decision:application:<applicationId>:rejected`, 회수 `studio-decision:allocation:<studioId>:revoked`다. 신청은 한 번만 결정되고 분양 ID는 새 분양마다 생성되므로 재전송은 같은 키이며 승인과 회수는 별개의 키다. 새 네임스페이스는 V24가 옮긴 `studio-notice:<id>`와 충돌하지 않는다. 공개 작업실 회수 금지는 유지한다.
- Protobuf 봉투의 번호 65와 이름 `studio_notice`를 영구 예약한다. 메시지 이름 `StudioNotice`와 enum 이름 `StudioNoticeKind`도 폐기하고 재사용하지 않는다.

## Consequences

- V25가 `studio_notice` 테이블과 인덱스·제약을 제거하는 파괴적 마이그레이션이다. V24는 이미 30일 이내 미확인 행을 알림함에 복사했다. 그보다 오래되거나 확인된 옛 행은 삭제되어 사라진다.
- 배포 전 DB 백업 생성·복원 검증 및 객체 이름 기록은 필수다. V25 이전으로 롤백할 때는 서버 중지 → 배포 전 백업 복원([런북](../runbooks/db-backup-restore.md)) → 이전 이미지 배포 → 서버 시작 순서다. 복원한 V24 DB에 M20b 서버를 먼저 시작하면 V25가 다시 실행되므로 절대 먼저 시작하지 않는다.
- `GET /api/me/studio`의 `notices`는 사라지고 `POST /api/me/studio/notices/{id}/ack`는 제거된다. 배포 전에 열어 둔 탭은 새로고침한다. 옛 탭의 확인 요청은 `404 COM-404`를 받는다.
- 작업실 공지 `StudioAnnouncement`와 게시판 공지 `Notice`는 별개의 기능으로 유지한다. studio의 옛 `NoticeId`·`NoticeKind`만 폐기하며 bulletin의 동명 타입은 유지한다. 옛 확인은 `COM-404`를 썼으므로 추가로 폐기할 전용 에러 번호는 없다.
