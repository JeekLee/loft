# ADR-0012: 운영을 OCI example-host 로 옮긴다

- Status: Accepted (2026-11-05). 시행: 컷오버 2026-11-05 01:24–01:25 KST(2026-11-04 UTC), 중단 83초, 터널 장착(`/opt/loft/state/tunnel-armed`), 런북 `docs/runbooks/cutover-oci.md` 실행 기록. ADR-0008 의 "집 서버에서 돌린다"와 ADR-0005 의 노출 위치를 갱신한다.
- 근거: 설계 문서 §10.4, §10.5, 로드맵 M7, 런북 `docs/runbooks/cutover-oci.md`·`docs/runbooks/db-backup-restore.md`, `infra/oci/README.md`, `infra/livekit/README.md`

## Context

M0 부터 M2b 까지 운영은 집 서버(aarch64, Docker)에서 Cloudflare 터널 `loft` 로 돌았다(ADR-0008). 다음 마일스톤 M3(음성)은 LiveKit 을 쓰는데, LiveKit 미디어는 UDP 이고 Cloudflare 터널은 UDP 를 넘기지 못한다(ADR-0005, §10.4). 집 회선에는 고정 공인 IP 도 포트 개방도 없다. 그래서 M7(OCI 이전)을 M3 앞으로 당겼다(로드맵 순서 M2b → M7 → M3).

- 쓸 수 있는 OCI 자원: 기존 Always Free `example-host`(A1 2 OCPU / 16GB, Ubuntu 24.04 ARM64, Docker Compose). 선행 프로젝트 운영 컨테이너가 같이 돈다. 여유는 RAM 13 GiB·디스크 87 GB(2026-11-04 확인).
- GitHub 자격 증명이나 소스를 VM 에 두고 싶지 않다. CI 는 꺼져 있다(TD-002).

## Decision

- **서비스 전체**(postgres, server, web(nginx), cloudflared, LiveKit)를 OCI `example-host` 의 `/opt/loft`(compose 프로젝트 `loft`)에서 돌린다. 선행 프로젝트 와 VM 을 같이 쓰고, `/opt/predecessor`·`predecessor-prod` 는 건드리지 않는다.
- **웹·WebSocket 은 계속 터널 `loft`** 다(같은 터널, 같은 자격 증명). 호스트 포트는 `127.0.0.1` 에만 바인드한다. VM 의 cloudflared 는 `/opt/loft/state/tunnel-armed` 마커가 있을 때만 뜬다. 마커는 컷오버 런북만 만든다. 한 터널에 커넥터 둘이 서로 다른 DB 앞에 서면 쓰기가 갈리기 때문이다(KI-023).
- **LiveKit 만 공인 IP 로 직접 노출**한다:
  - 주소: 고정 공인 IP `example-reserved-ip` = `203.0.113.10`.
  - 구성: `livekit/livekit-server` + `livekit/caddyl4` 를 host 네트워크로 띄운다. Caddy L4 가 443 을 SNI 로 나눈다. `lk.loft.jeeklee.com` 은 시그널링이고 TLS 를 Caddy 가 끝낸다. `turn.loft.jeeklee.com` 은 TURN/TLS 다. 이것도 TLS 를 Caddy 가 끝내고 LiveKit 의 TURN/TCP(`127.0.0.1:5349`)로 넘긴다. LiveKit 은 인증서 파일을 다시 읽지 않기 때문이다. 두 이름 모두 DNS only 다.
  - 포트(NSG + 호스트 `INPUT`, KI-014): TCP 80·443·7881, UDP 3478·50000–50100.
  - 켜는 법: compose 프로필 `livekit`, 마커 `/opt/loft/state/livekit-enabled`.
- **이미지는 집 서버에서 빌드해 ssh 로 보낸다**:
  - 메인 체크아웃의 `corepack pnpm run deploy` 가 `loft-server:<sha>`·`loft-web:<sha>` 를 arm64 로 빌드한다.
  - `docker save | zstd | ssh example-host docker load` 로 보내고, compose 파일·설정·env(0600)를 `/opt/loft` 로 복사한 뒤 `up -d --no-build` 한다.
  - 레지스트리도 CI 도 쓰지 않는다. 롤백은 VM 에 남긴 최근 3 SHA 로 한다(`deploy.sh --rollback <sha>`).
- **DB 백업은 인스턴스 주체**로 한다:
  - VM 의 `loft-db-backup.timer` 가 매일 `pg_dump -Fc` 를 비공개 버킷 `example-backups` 에 올린다.
  - 버킷은 14일 수명 주기이고, 정책은 put·list·get·head 만 준다(덮어쓰기·삭제 없음, KI-015).
  - 디스크에 오래 사는 키가 없다.
- 업로드 버킷 `example-uploads` 는 만들어 두었다(비공개). 접근 권한은 M5 에서 정한다.
- **환경은 여전히 하나**다(ADR-0008). `main` = 운영 = `https://loft.jeeklee.com`. `dev-app-01` 은 쓰지 않는다.

## Consequences

- M3 음성을 외부 사용자에게 열 수 있다(UDP 직접, UDP 가 막힌 곳은 TURN/TLS 443).
- **VM 하나가 선행 프로젝트 와 한 신뢰 경계**다(TD-008). 선행 프로젝트 러너가 `docker` 그룹이라 loft 의 DB·env 를 읽을 수 있다. 인스턴스 주체도 공유한다.
- **집 서버가 빌드 머신**이다. 배포하려면 이 호스트가 켜져 있고 ssh 가 닿아야 한다. 단일 지점이고 CI 빌드가 없다(TD-010). 집 IP 가 바뀌면 NSG 의 SSH 규칙(집 IP 만 22)도 바꿔야 한다.
- DNS(`lk.`, `turn.` A 레코드)는 Cloudflare API 토큰이 없어 사람이 콘솔에서 넣는다(TD-011).
- 비용은 Always Free 안이다: A1 VM(기존), 고정 공인 IP(한도 50 중 1, 가격표에 SKU 없음), Object Storage(무료 한도), 버킷 수명 주기 14일.
- 운영 항목이 늘었다:
  - 호스트 방화벽은 `rules.v4` 를 손으로 고친다(KI-014).
  - Caddy 인증서를 갱신해야 한다(볼륨 `caddy-data`).
  - 백업 실패를 알리는 장치가 없다. 실패는 journal 에만 남는다(TD-009).
- 집 스택은 컷오버 뒤 7일 동안 멈춘 채 롤백용으로 남기고 그다음 지운다(TD-012, 런북 6.2). 제거일 2026-11-12, 6.2 의 관문을 통과할 때만.
- 포트 80 은 Caddy 의 ACME HTTP-01 전용이다. 평소 듣는 것이 없어 보여도 닫으면 인증서 갱신이 조용히 실패한다(`deploy.sh --status` 의 `notAfter`).

## Alternatives considered

- **집 서버에 남고 LiveKit 만 별도 VM**: 웹은 그대로 두고 음성만 OCI 에 둔다. 서버가 LiveKit 서버 API 를 부르는 경로(토큰·구독 권한)가 집 ↔ OCI 공용망을 건넌다. 운영 호스트도 둘이 된다. 집 회선·전원의 가용성 문제(ADR-0008)도 남는다. 기각.
- **레지스트리 + CI 빌드**(GitHub Actions arm64 → GHCR → VM 이 pull): 원래 M7 계획이었다. VM 에 레지스트리 자격 증명이 필요하다. CI 가 꺼져 있고(TD-002) arm64 러너 비용과 대기 시간도 든다. 지금 규모에서는 ssh 배송이 더 단순하다. CI 를 다시 켤 때(TD-002, TD-010) 다시 본다.
- **rsync 로 소스를 보내 VM 에서 빌드**: VM 에 소스·빌드 도구가 생기고, 선행 프로젝트 와 같이 쓰는 VM 에 Gradle/Vite 빌드 부하(메모리 수 GB)가 걸린다. 기각.
