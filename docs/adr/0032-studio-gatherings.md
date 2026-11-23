# ADR-0032: 작업실 이벤트와 네온

- Partly superseded by [ADR-0034](0034-studio-absorbs-gathering.md): hall events removed; studio owns StudioEvent and partners with social through ports. Earlier policy and wire contracts remain in force.
- Status: Accepted (M23, 2026-11-19)
- Partly superseded by [ADR-0033](0033-social-absorbs-message-and-blocks.md) (social ownership and dependency edges; earlier policy decisions remain in force).
- References: ADR-0003, ADR-0004, ADR-0011, ADR-0027, ADR-0030; M23 R1–R29

## 새 gathering BC

사용자에게는 이벤트, 코드에는 `StudioGathering`이다. studio 안에 넣으면 기존 social → studio와 이벤트의 친구 조회 studio → social이 순환한다. gathering은 identity, studio, social의 app 포트를 infra 어댑터에서 호출한다. gathering-infra → message-app 간선은 초대 전달·모더레이션 지우기에 사용한다. 다른 BC는 gathering에 의존하지 않는다.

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

M19와 같이 방문자 신고 버튼은 없다. 관리자의 분양 작업실 목록은 활성 개수로 진입하고, 읽기 전용 이력에서 TAKEDOWN한다. `GatheringInvitationRedactor` 포트는 같은 트랜잭션에서 호출한다. message-app `GatheringInvitations.redact` 어댑터가 초대 본문을 지운다.

소유자 생성 트랜잭션이 커밋된 뒤 같은 요청의 `GatheringCreation`이 새 생성에만 동기 fan-out한다. notifyFriends와 messages/studio-events 플래그가 켜지고 createdBy=owner일 때 기존 GatheringFriends 포트에서 친구를 모은다. 수신자별 전달은 독립 짧은 트랜잭션이며 이후 gathering의 invitedCount를 저장하고 201에 돌려준다. R29: 보내는 동안 바깥 DB 트랜잭션이나 gathering 잠금을 잡지 않는다. 먼저 활성 상태를 읽고, 수신자별 REQUIRES_NEW 보내기가 모두 끝난 뒤 별도의 짧은 트랜잭션이 owner → venue 잠금을 잡아 최신 gathering을 다시 읽고 invitedCount를 저장한다. 그 사이 TAKEDOWN이 됐다면 같은 트랜잭션에서 redact를 다시 호출하여 늦게 보낸 본문·대화 미리보기·R28 inbox 미리보기도 중립화한다. 중간 push는 잠깐 보일 수 있지만 두 요청이 끝나면 제목은 남지 않는다. 뒤 수신자에서 실패한 경우에도 이 마무리 트랜잭션을 시도해 먼저 커밋된 초대를 지운다. 중복 clientId 생성은 다시 보내지 않고, 관리자 생성·수정·취소도 보내지 않는다. 실패는 로그에 남기고 생성은 유지하며 count=0을 돌려준다(이미 커밋된 수신자별 전달은 되돌리지 않는다). friendCount는 기존 목록 조회에서 같은 친구 포트로 계산한다.

반납·회수 AFTER_COMMIT는 새 트랜잭션으로 해당 작업실의 예정·진행 중을 STUDIO_CLOSED 취소한다. 계정 삭제는 그 소유자의 것만 OWNER_DELETED 취소하고 관리자 장소의 createdBy 이력은 유지한다. 이후 같은 커밋 힌트를 보낸다.

종료·취소 후 90일을 보관한다. 매일 04:45 KST에 500개 이하의 REQUIRES_NEW 배치, 최대 200배치로 정리하며 삭제에서 보관 조건을 재확인한다. 시간은 주입한 Clock만 쓴다.

## 플래그

`loft.features.studio-events` 기본은 false, dev/e2e/IT는 true다. 꺼지면 컨트롤러가 없고 힌트를 내보내지 않으며 방문은 일반 알 수 없는 명령 COM-400이다. 기존 인증·온보딩·관리자 보안 필터는 그대로 적용된다. 초대는 messages도 켜져 있어야 한다. 네온은 별도 studio-neon 플래그다.

## 네온

네온은 이벤트 일정과 독립적으로 playback 채널의 발행 상태에서 계산한다. 작업실의 perform 곡 재생은 `LIVE`, 일반 곡과 기본 재생목록 재생은 `LISTEN`, IDLE 및 닫힌 채널은 `OFF`다. 홀 채널에는 네온이 없다. `TimelineTest.anEmptiedChannelStopsAndTheCutItemCountsAsPlayed`가 빈 작업실의 재생 중단을 검증한다.

`playback-app.StudioSignFeed`는 커밋된 상태를 받아 `playback-infra.world.WorldStudioSigns`의 전용 단일 스레드 실행기에 넣기만 한다. `StudioSignDebouncer`는 주입한 Clock/PlaybackScheduler로 작업실마다 2초 동안 유지된 마지막 값만, 직전 발행 값과 다를 때 발행한다. world 호출과 디바운스는 채널 잠금 아래에서 실행하지 않는다. 기존 `playback → world` 간선으로 world-app `StudioSigns.set(studioId, sign)`를 호출하며 `api.realtime.WorldRuntime`은 `SetStudioSign` 액터 명령만 큐에 넣는다.

액터는 작업실별 표시를 보관하고 문이 있는 층에 `StudioNeonChanged`(ServerMessage 240)를 순번 있는 방송(seq ≥ 1)으로 보낸다. 공개 작업실 두 곳은 홀 층(1층), 분양 작업실은 그 작업실 층을 사용한다. 층 스냅샷 `Snapshot.neons`(7)는 해당 층의 켜진 표시만 담으며 방 스냅샷에는 비운다. 디렉터리에서 작업실이 사라지면 켜진 표시의 OFF를 방송하고 상태를 삭제한다. 부팅 시에는 모두 OFF다.

`neon.proto`: `NeonSign` = OFF(0), LISTEN(1), LIVE(2); 3은 향후 JAM용 주석만 둔다. `StudioNeon { studio_id=1; sign=2; }`, `StudioNeonChanged { neon=1; }`. `loft.features.studio-neon`/`LOFT_FEATURES_STUDIO_NEON` 기본 false이며 dev/e2e/IT에서는 true다. 꺼져 있으면 발행기는 동작하지 않고 방송은 없으며 스냅샷 네온도 비어 있다. 운영 compose 기본값은 출시 전까지 false로 둔다.

## 이젤

M23 이젤은 활성 분양 작업실의 소개·주인·문 사진 버전·활성 공지를 로그인한 누구에게나 문 앞에서 제공한다. ADR-0027의 공지 열람 범위(방 청중·주인·공개 작업실 관리자)는 이젤 API에 한해 문 앞의 모든 회원으로 넓어진다. 기존 방 안 API의 청중 검사는 유지하며 새 테이블은 없다. 활성 공지의 모양과 정렬은 방문자 조회를 그대로 재사용한다. `nextChangeAt`은 같은 조회의 다음 경계(예정 공지 시작 또는 활성 공지 만료 중 먼저 오는 시각, 없으면 null)를 재사용한다(R23a). 이젤 REST·문 앞 스프라이트·상호작용·소개 이동은 studio-events 플래그로 함께 켜지고, 꺼지면 기존 문 소개 말풍선과 신고 동작을 유지한다.

### Easel announcement invalidation (final review F-web-I1)

`StudioAnnouncementsChanged { studio_id = 1; repeated studio_ids = 2 }` (ServerMessage 242) is a world-wide direct REST invalidation hint (`seq = 0`, no scope), delivered through the existing socket FIFO queues after an announcement transaction commits. It reuses the studio application's committed change event, including create/edit and owner/admin take-down. It is enabled only by `studio-events`; the existing room revision and suppression of announcement-only corridor slot updates remain unchanged. No actor state or snapshot fields are added, so no floor/room sequence can gain a gap. R34 bounds publication to **at most one world-wide hint per second**, independent of edit count or number of studios. The after-commit listener only adds ids to a synchronized deduplicating set. A scheduled/manual flush snapshots and clears that set and advances the last-send time before enqueueing ONE hint carrying all dirty ids in field 2; changes arriving during delivery remain dirty for the next eligible window. Empty windows produce nothing. Field 1 remains available for compatibility and the web reads both shapes; new senders populate only field 2. The web cancels older reads and invalidates each matching `studio-easel` query once per batch; socket opens invalidate all easel queries to recover missed hints. Existing `serverNow`/`nextChangeAt` refresh handles scheduled starts and expiry without a mutation. Occupancy, lock, and plate changes do not refetch easel metadata.

### End-early minute boundary (R31)

An early end uses the current minute boundary, clamped to the scheduled start. This frees the form's current minute immediately, including the first minute of an event. An empty half-open interval overlaps nothing in both domain validation and PostgreSQL's V30 exclusion constraint; the existing inclusive early-end CHECK permits it, so no migration is needed.
