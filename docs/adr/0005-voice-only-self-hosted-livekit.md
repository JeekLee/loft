# ADR-0005: 음성 전용, LiveKit 직접 호스팅

- Status: Accepted (2026-11-04). 갱신: ADR-0012(2026-11-05) — 운영은 이제 OCI `prod-app-01` 이다. LiveKit 은 고정 IP `140.245.68.250` 에서 Caddy L4 뒤에 있다(`lk.loft.jeeklee.com` 시그널링, `turn.loft.jeeklee.com` TURN/TLS). 갱신: ADR-0013(2026-11-05, M3) — 구독 권한은 서버가 아니라 **발화자 브라우저**가 SFU 에 건다(발행자 쪽 구독 권한, 서버가 계산한 대칭 듣기 집합대로). 서버의 LiveKit 일은 토큰 발급과 탈퇴 시 참가자 제거뿐이다.
- 근거: 설계 문서 §3, §4.1, §7, §10.4, §10.5

## Context

Loft 의 차별점은 2D 공간에서 돌아다니며 가까운 사람과 떠드는 것이다(§2). 음성은 거리 기반이고, 서버가 "누가 누구를 들을 수 있는지"를 계산한다(§7). 운영은 지금 집 서버에서 하고, M7 에서 기존 OCI Always Free 환경(`prod-app-01`, Ubuntu 24.04 ARM64)으로 옮긴다(§10.5, ADR-0008).

- 카메라는 비목표다. 부스 공연자 카메라도 없다(§3, §7).
- 웹과 WebSocket 은 Cloudflare 터널로 노출하는데, 터널은 UDP 를 넘기지 못한다(§10.4).

## Decision

- **음성 전용**. 카메라 트랙은 쓰지 않는다.
- 오픈소스 SFU **LiveKit 을 Docker 로 직접 호스팅**한다. 관리형 LiveKit Cloud 로 옮길 수 있게 접속 정보(URL, API 키·시크릿)는 설정으로 둔다.
- 건물 전체를 LiveKit 방 하나로 두고, 서버가 계산한 "들을 수 있는 사람" 목록으로 **구독 권한**을 제어한다. 클라이언트는 그 범위의 트랙만 구독하고 거리에 따라 음량을 줄인다.
- 서버는 LiveKit 서버 SDK(JVM)로 입장 토큰 발급과 구독 권한 관리를 한다. 이 연동은 `voice` BC 가 담당한다(`docs/CONTEXT_MAP.md`).
- 노출: LiveKit 만 VM 공인 IP 로 직접 노출한다. OCI NSG 에서 LiveKit UDP 포트 범위를 열고, 공인 IP 를 고정 IP 로 바꾼다. UDP 가 막힌 사용자를 위해 TCP/TURN(443) 우회를 켠다.
- 호스트는 Cloudflare 프록시를 끈 DNS only 호스트(예: `lk.loft.jeeklee.com`)이고, TURN/TLS 인증서는 그 호스트로 발급한다.

## Consequences

- 음성만 쓰므로 수십 명 규모면 CPU 1코어 이하로 충분하다. 무료 한도 안에서 운영할 수 있다.
- 웹/WebSocket(터널)과 LiveKit(공인 IP) 두 가지 노출 경로를 함께 관리해야 한다. 방화벽, 고정 IP, 인증서 갱신이 운영 항목이 된다.
- LiveKit 서버를 직접 업그레이드·모니터링해야 한다. 부담이 커지면 설정만 바꿔 LiveKit Cloud 로 옮긴다.
- 카메라를 나중에 추가하려면 대역폭·CPU 추정과 화면 설계를 다시 해야 한다(§12).
