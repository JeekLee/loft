# Loft 로드맵

**Spec:** `docs/superpowers/specs/2026-11-04-loft-design.md`

설계를 마일스톤으로 나눈다. 각 마일스톤은 별도 계획 문서(`docs/superpowers/plans/<date>-mN-<slug>.md`)를 가지며, 앞 마일스톤이 merge 된 뒤 그 시점의 코드를 보고 작성한다. 각 마일스톤은 단독으로 동작하고 테스트되는 결과를 낸다.

| # | 마일스톤 | 결과 | 설계 문서 근거 |
|---|---|---|---|
| M0 | 기반 공사 | 모노레포, 규칙 스킬 5개 + ADR, 백엔드 4모듈 + 품질 도구 + ArchUnit, 공통 예외, Protobuf 프로토콜, WebSocket 핑/퐁 + 시계 오프셋, 프론트 FSD 골격 + 린트 경계, 로컬 compose, CI, 운영 배포(집 서버 + 터널 `loft`, `loft.jeeklee.com`) | §10, §14 |
| M1 | 계정 | Google 로그인, 세션, 사용자, 서비스 관리자 역할(환경 변수 부트스트랩), WebSocket 인증 | §7, §10.3 |
| M2 | 건물과 이동 | `packages/art` 픽셀아트 파이프라인, 1층 맵 + 분양 층 템플릿(Tiled), 월드 액터, 이동·위치 동기화(층 단위), seq + 스냅샷 재수화, 끊김 유예, 엘리베이터, 텍스트 채팅, 이모지 | §4.1, §7, §9, §14.4 |
| M2b | 건물 다듬기 | M2 뒤의 다듬기(맵 테두리·방 크기, 말풍선 입력 등). 집 서버에 배포된 마지막 마일스톤 | §4.1, §7 |
| M7 | OCI 이전 | 집 서버(터널 `loft`)에서 OCI `prod-app-01` 로 서비스 전체 이전(ADR-0012): 고정 IP `140.245.68.250`, 집 서버에서 arm64 이미지 빌드 + SHA 태그 → ssh 배송(`deploy.sh`, 레지스트리·CI 없음), 터널 장착 마커(R2), LiveKit 공인 IP + UDP + TURN/TLS(Caddy L4, 프로필 `livekit`), 인스턴스 주체로 매일 DB 백업(`loft-backups-prod`, 14일), 컷오버·롤백 런북(`docs/runbooks/cutover-oci.md`). 환경은 계속 하나(`main` = 운영, ADR-0008). 상태: **완료(2026-11-05)**. 컷오버 2026-11-05 01:24–01:25 KST(2026-11-04 UTC), 중단 83초, 일회용 빌드 `0f283ca`(= 제품 `c7f5340` + 인프라 `fb15a61`, R16, 런북 실행 기록) | §10.4, §10.5 |
| M3 | 음성 | LiveKit 연동, 거리 기반 구독, 말하는 중 표시, 개인 음소거·차단·신고. **진입 항목(M7 뒤 첫 일반 배포, TD-013)**: 그 배포는 `main` 의 HEAD 를 내보내므로 플래너의 배포 잠금 아래에서 하고, 새 `backup-db.sh`(세션 제외)를 VM 에 설치한다. 끝나면 `deploy.sh --status`(`configured tag` = `running:` = 그 SHA, `marker tunnel-armed: SET`)와 수동 백업 한 번(`sudo systemctl start loft-db-backup.service` → `uploaded …`)으로 확인한다 | §7, §10.4 |
| S1 | 시제품: perform 싱크 | 고정 딜레이 방식 검증(버리는 코드). 결과에 따라 M6 방식 확정 | §6.2, §11 |
| M4 | 작업실과 분양 | 공개 작업실 2개, 작업실 출입·정원·작업실 음성/채팅, 분양 신청·승인·반려·회수·반납, 층 추가, 잠금, 서비스 관리자 화면 | §4.2 |
| M5 | 큐와 재생 | 큐(종류별 권한), YouTube + mp3 업로드(Object Storage, 1인 200MB), 가사(LRC/텍스트), 동기 재생 + 드리프트 보정, 지금 재생 화면, 오른쪽 패널 | §5, §8 |
| M6 | Perform | 부스 자동 이동, 공연자 목소리 싱크(S1 결과), 토크백, 공연자 화면 | §6 |

| M9 | SoundCloud 전환과 휴대폰 | SoundCloud 링크 + 업로드 mp3, YouTube 제거, Android Chrome 휴대폰 화면, 백그라운드 재생·Media Session, 자리 비움·10분 유예(ADR-0018·0019). [계획](2026-11-05-m9-soundcloud-mobile.md); 사용자 실기기 확인은 별도 | §3, §5, §7, §8 |

순서: M0 → M1 → M2 → M2b → **M7** → M3 → M4 → M5 → M6 → M8(화면 다듬기) → **M9**. M7 은 M3(음성)이 UDP 를 필요로 해서 앞당겼다(ADR-0012). S1 은 M3 이후 아무 때나 병렬로 진행할 수 있다.

환경은 하나다(ADR-0008). M0 부터 `main` 이 `https://loft.jeeklee.com` 운영이다. M2b 까지는 집 서버에서, M7 컷오버부터는 OCI `prod-app-01` 에서 Cloudflare 터널 `loft` 로 서비스한다(ADR-0012). dev/prod 를 나누지 않는다.

- M15 (2026-11-07): 가사 기능·규칙 제거, 모든 업로드 mp3 perform 허용(기존 능력 게이트 유지), 계약·DB 정리. ADR-0023.
- M23: 작업실·홀 이벤트, 친구 초대 쪽지, 문 앞 이젤·문 사진, LIVE/LISTEN 네온, 관리자 이벤트·내리기. 상태: **완료**(배포 `<DEPLOY-DATE>`, 오케스트레이터 기록 예정). [계획](2026-11-19-m23-events.md), ADR-0032·0030 M23 절.
