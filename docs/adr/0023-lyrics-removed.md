# ADR-0023: 가사 기능 제거

- Status: Accepted (2026-11-07)
- ADR-0017·ADR-0018·ADR-0022의 가사 관련 결정을 일부 대체한다.

## Context

사용자는 2026-11-07 가사 기능과 가사에 기댄 모든 규칙·정책을 없애기로 결정했다. SoundCloud 곡에는 가사가 없고, 업로드의 LRC 요구가 perform을 막았다. 텍스트 가사도 함께 제거한다.

## Decision

- 업로드·수정·조회·재생·가방·실시간 프로토콜에서 가사를 제거한다. 제목과 커버 수정은 "곡 정보 수정"으로 유지한다.
- 모든 업로드 mp3는 perform 가능하다. 기존 브라우저·기기 능력 게이트(PC Chromium 계열, 터치 우선 아님, ADR-0021)만 유지한다. SoundCloud 곡은 perform 불가다.
- 공연자와 청중의 지금 재생은 커버(없으면 LP) + 막대 비주얼라이저다. 공연자는 작업실 패널 무대 바로 아래·탭 위의 작은 토크백 블록에서 받기 스위치와 발화자 상태를 본다. 차례 안내와 패널 자동 열기는 유지한다.
- U0(서버 perform 규칙) → U1(웹 사용 제거) → U2(서버 계약·DB 제거) 순으로 배포 가능한 상태를 유지한다.

## Consequences

- V19 마이그레이션이 `uploads_lyrics_kind_ck`, `uploads_lyrics_none_ck` 제약과 `uploads.lyrics`, `uploads.lyrics_kind` 컬럼을 제거하여 기존 데이터를 삭제한다.
- V19 이전으로 롤백할 때는 서버를 중지하고 → 배포 전 DB 백업을 복원하고([런북](../runbooks/db-backup-restore.md)) → 이전 이미지를 배포한 뒤 서버를 시작한다. 복원한 V18 DB에 M15 서버를 먼저 시작하면 V19가 다시 적용되므로 시작하지 않는다.
- `PLY-008`은 SoundCloud perform 거절로 좁아진다. 상수는 `PERFORM_NEEDS_UPLOAD`, 메시지는 "Perform needs an uploaded mp3"다.
- `UPL-005`는 폐기하며 번호를 재사용하지 않는다.
- Protobuf `PlaybackItem`의 필드 번호 10과 이름 `lyrics`를 영구 예약한다. enum 이름 `LyricsKind`도 폐기하며 재사용하지 않는다.
- 이전 클라이언트가 보내는 추가 multipart 파트와 JSON 속성은 기존 Spring/Jackson 설정대로 무시한다. 응답에는 제거된 필드가 없으므로 웹 사용 제거가 먼저 배포돼야 한다.
- 배포 전에 열어 둔 탭은 새로고침한다. 옛 가사 편집기는 제거된 API에서 `404 COM-404`를 받으며, 새로고침하면 제목·커버 편집기로 바뀐다.
