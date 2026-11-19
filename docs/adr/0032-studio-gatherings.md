# ADR-0032: 작업실 이벤트와 네온

- Status: Accepted (M23, 2026-11-19)
- References: ADR-0003, ADR-0004, ADR-0011, ADR-0027, ADR-0030; M23 R1–R16

## 새 gathering BC

사용자에게는 이벤트, 코드에는 `StudioGathering`이다. studio 안에 넣으면 기존 social → studio와 이벤트의 친구 조회 studio → social이 순환한다. gathering은 identity, studio, social의 app 포트를 infra 어댑터에서 호출한다. message 간선은 INV의 초대 전달·모더레이션 지우기를 위해 예약하며 G는 message에 의존하지 않는다. 다른 BC는 gathering에 의존하지 않는다.

장소는 `StudioVenue(studioId)` 또는 `HallVenue`이다. 분양 작업실 주인은 자기 활성 작업실을, DB의 현재 관리자는 홀·공개 작업실 1/2를 관리한다. 관리자는 모든 작업실의 이력을 읽고 내릴 수 있다. 관리자의 장소는 owner가 없고 createdBy만 기록한다. BC를 넘는 FK가 없다.

## 일정과 불변식

입력 날짜·시각은 Asia/Seoul, 저장과 전송은 UTC instant다. 끝이 시작 이하이면 다음 날이다. `24:00`은 자정 끝 입력으로 허용한다. 길이는 30분–12시간이고 만들 때 시작은 현재 분 이상, 지금부터 30일 미만이다. 예정만 장소당 최대 5개다. 진행 중 시작은 고정, 끝은 현재보다 뒤여야 한다.

취소 시각을 우선하고 시작·유효 종료와 now로 SCHEDULED/LIVE/ENDED/CANCELLED를 계산한다. 상태 전이 작업은 없다. 일찍 끝내기는 원래 endsAt을 보존하고 endedEarlyAt만 기록한다. effectiveEndsAt은 생성 열이다. 서로 붙는 `[a,b)`, `[b,c)`는 겹치지 않는다.

변경은 장소 advisory transaction lock 아래에서 권한·버전·상한·겹침을 다시 읽는다. 소유자 잠금은 생성과 탈퇴 정리의 경합을 막고, 생성의 clientId 잠금과 `(created_by,client_id)` 부분 unique index는 중복 만들기를 막는다. DB의 `btree_gist` exclusion constraint가 서비스 검사를 우회한 겹침도 거부하며 SQLSTATE 23P01은 같은 GTH-007로 매핑한다. 앱 역할이 extension을 만들 수 없는 환경에서는 배포 전에 권한을 해결해야 한다. 운영 compose와 Testcontainers 모두 PostgreSQL 17이고 동일 설정의 앱 역할로 extension과 마이그레이션 적용을 확인했다.

## REST와 실시간

콘텐츠의 진실은 gathering REST다(R9). 공개 목록은 진행 중 먼저, 이후 예정 시작 순, 30일 미만이다. 주인·관리자만 지난 90일과 invitedCount를 읽는다. notifyFriends는 주인 응답에만 있다. TAKEDOWN 공개 단건은 id/state/takenDown만 반환한다.

`GatheringsChanged { revision }`는 ServerMessage 241, seq 0 직접 힌트다. 커밋 후에만 모든 연결(아직 JoinWorld하지 않은 탭 포함)에 보내며 1초에 최대 1회로 합친다. 클라이언트는 힌트와 재연결에 REST를 다시 읽고, serverNow/nextChangeAt으로 시각 전이를 갱신한다. 전달은 best effort이며 outbox는 없다(ADR-0003).

`VisitGatheringStudio`는 ClientMessage 240이다. gathering-app에서 LIVE/STUDIO를 확인한 뒤 기존 `StudioEntryRequests`의 bounded executor와 `StudioPasswords`를 사용해 `WorldCommand.VisitStudio`로 전달한다. 잠금·단골·입장 금지·정원·lockVersion 검사는 기존 문/방문 경로와 같다. 알 수 없음·홀·예정·끝남은 GTH-016이다.

## 모더레이션과 수명

M19와 같이 방문자 신고 버튼은 없다. 관리자의 분양 작업실 목록은 활성 개수로 진입하고, 읽기 전용 이력에서 TAKEDOWN한다. `GatheringInvitationRedactor` 포트는 같은 트랜잭션에서 호출한다. G는 no-op이며 INV가 message-app 어댑터를 붙인다. 생성은 notifyFriends를 저장하고 invitedCount=0을 돌려준다. 초대 팬아웃은 INV의 후속 작업이다.

반납·회수 AFTER_COMMIT는 새 트랜잭션으로 해당 작업실의 예정·진행 중을 STUDIO_CLOSED 취소한다. 계정 삭제는 그 소유자의 것만 OWNER_DELETED 취소하고 관리자 장소의 createdBy 이력은 유지한다. 이후 같은 커밋 힌트를 보낸다.

종료·취소 후 90일을 보관한다. 매일 04:45 KST에 500개 이하의 REQUIRES_NEW 배치, 최대 200배치로 정리하며 삭제에서 보관 조건을 재확인한다. 시간은 주입한 Clock만 쓴다.

## 플래그

`loft.features.studio-events` 기본은 false, dev/e2e/IT는 true다. 꺼지면 컨트롤러가 없고 힌트를 내보내지 않으며 방문은 일반 알 수 없는 명령 COM-400이다. 기존 인증·온보딩·관리자 보안 필터는 그대로 적용된다. 초대는 messages도 켜져 있어야 한다. 네온은 별도 studio-neon 플래그다.

## 네온

<!-- NS의 검증된 내용을 오케스트레이터가 병합한다 (R26). -->
