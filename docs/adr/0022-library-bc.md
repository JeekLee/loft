# ADR-0022: 가방 곡 보관함의 library BC

> 가사 관련 결정은 [ADR-0023](0023-lyrics-removed.md)으로 일부 대체됨 (superseded in part by ADR-0023).
- Status: Accepted (2026-11-07)
- 근거: M14 B1, 판정 R1·R3–R7·R11–R14, ADR-0011·0018

## Context

가방은 사용자가 보관한 곡과 폴더·소속의 수명주기를 소유한다. 작업실별 재생 큐와 다르고,
업로드 파일의 소유권·용량·객체 저장소와도 다르다. 재생이나 업로드가 폴더 규칙을 알게 하면
기존 BC의 책임과 의존 방향이 뒤섞인다.

## Decision

- 열 번째 BC `library`에 domain·app·infra·api 네 모듈을 둔다. `library → playback, upload`만
  허용한다. 자체 포트를 infra에서 playback-app·upload-app으로 구현하며 역방향 의존은 없다.
- `Library`는 한 사용자의 곡·폴더·소속을 불변 record로 묶는다. 폴더 깊이는 최상위부터 1,
  최대 10이다. 자기 자신·하위 폴더로의 이동, 하위의 최대 깊이를 초과하는 이동을 거절한다.
  이름은 strip 후 1–40 코드 포인트, 줄바꿈 없이 형제 사이 정확히 일치하면 중복이다.
  폴더는 200개, 새 SoundCloud 저장은 업로드를 포함한 전체 곡 수가 1,000 이상이면 거절한다.
  기존 SoundCloud 재저장과 자동 업로드 편입은 이 한도에서도 허용한다.
- DB는 `library_owner`, `library_folder`, `library_item`, `library_membership`이다.
  다른 BC로 FK를 만들지 않는다. 사용자 잠금 행을 INSERT ON CONFLICT 후 SELECT FOR UPDATE해
  조회 시 조정·모든 쓰기를 직렬화한다. 곡의 (owner, track_id)/(owner, upload_id) 및 형제 이름에
  유일 제약을 함께 둔다. JDBC 어댑터가 잠금 아래 읽은 원본과 최종 상태의 차이만 배치 저장한다.
  업로드 조정과 요청한 변경을 합친 뒤 한 번만 flush하고, 유지되는 곡·폴더·소속 행은 쓰지 않는다.
  실제 폴더 삭제의 소속 정리를 위해 folder_id 인덱스를 둔다. JPA 엔티티는 없으며
  내부 폴더 FK는 트랜잭션 끝에 검사한다.
- 업로드 생성 이벤트가 없으므로 조회·쓰기 때 `UploadQueries.mine`으로 조정한다.
  M14 이전 파일도 첫 가방 접근부터 포함된다. 제목·길이·가사 종류·커버 유무는 응답 시
  upload에서 읽는다. `UploadDeleted`는 AFTER_COMMIT에 받아 별도 REQUIRES_NEW 트랜잭션으로
  곡과 소속을 지운다. 조회 조정도 누락된 삭제를 복구한다. 파일 삭제는 기존 upload API만 한다.
- SoundCloud resolve·save는 기존 `SoundCloudUrl.fromShareText`와 `SoundCloudMetadata.lookup`만
  호출한다. 짧은 링크도 기존 M10b 경로를 쓴다. 제목의 ` by <author>` 접미사를 지우고 저자를
  별도 필드에 둔다. save는 항상 다시 resolve하고 길이 1초–20분을 LIB-010으로 검사한다.
  숫자 track id로 중복을 찾으며 기존 id·addedAt을 유지하고 메타데이터·playable을 갱신한다.
- 소속 추가는 합집합이고 기존 created_at은 유지한다. 교체 시에도 유지되는 소속의 시각은
  보존한다. Item의 `folderIds`와 `folderAddedAt`은 같은 키 집합이다(R14).
- enqueue는 기존 QueueService.addSoundCloud/addUpload만 호출한다. actor는 PlaybackActors가
  현재 이름·저장된 관리자 역할과 세션 역할을 합쳐 결정한다. public-1/public-2도 유효하므로
  studioId는 기존 playback과 같은 문자열이다. 안에 있는 비단골도 추가할 수 있고,
  OWNER_AND_REGULARS는 기존처럼 삭제·정렬·건너뛰기에만 적용된다.
- enqueue에는 외부 트랜잭션을 두지 않는다. PLY 오류는 그대로 전달하며 SoundCloud PLY-014만
  별도 REQUIRES_NEW 트랜잭션에서 playable=false로 저장한다. 단, enqueue 스냅샷의 곡별
  refresh_revision과 잠금 아래 다시 읽은 값이 같을 때만 적용한다. 성공한 재저장은 이 값을
  증가시키므로 이전 permalink의 늦은 실패가 복구된 곡을 덮어쓰지 못한다. 폴더·소속 변경은
  revision을 바꾸지 않는다. 외부 I/O 동안 사용자 DB 잠금을 잡지 않으며 PLY-015는 바꾸지 않는다.
  재생 불가 곡은 LIB-009로 거절하고 성공한 재저장으로 복구한다. 주기적 재검사는 없다.
- SoundCloud resolve·save는 기존 미리보기 예산 20회/분을, enqueue는 기존 큐 추가 예산
  10회/분을 공유한다. 새 경로로 기존 속도 제한을 우회할 수 없다.
- 서버 플래그 `loft.features.bag-library`는 기본 true이며 dev·e2e·IT에서도 켜진다. 운영 compose도 true를 명시하고 웹 Dockerfile의 `VITE_FEATURE_BAG_LIBRARY=true`와 맞춘다.
  `@LibraryFeature`로 컨트롤러를 조건부 등록하며 꺼져 있으면 COM-404다.

## Consequences

폴더 규칙과 보관함을 독립적으로 변경할 수 있고 재생·업로드 BC는 가방을 모른다.
첫 접근 시 업로드 행을 조정하는 DB 쓰기가 발생한다. 사용자별 잠금으로 동시 저장의 중복·한도
경쟁을 막지만 같은 사용자의 가방 요청은 직렬로 처리된다. SoundCloud 길이는 기존 큐처럼
클라이언트 위젯 측정값이므로 서버가 원본 길이를 독립적으로 보증하지 않는다.
