# LiveKit 운영 (OCI `prod-app-01`, M7)

음성 SFU 를 VM 의 고정 공인 IP(`140.245.68.250`)로 직접 노출한다(ADR-0005, 설계 §10.4). 웹·WebSocket 은 Cloudflare 터널이지만 터널은 UDP 를 못 넘기므로 LiveKit 만 예외다.

## 구성

`infra/compose.prod.yml` 의 프로필 `livekit` 서비스 두 개. 기본 스택과 `tunnel` 프로필에는 들어가지 않는다(집 호스트에서는 절대 뜨지 않는다).

| 서비스 | 이미지 | 역할 |
|---|---|---|
| `livekit` | `livekit/livekit-server:v1.13.11` | SFU + 내장 TURN. 설정 `infra/livekit/livekit.yaml` |
| `caddy` | `livekit/caddyl4:v2.11.3` | Caddy + layer4. `:443` 을 SNI 로 나누고 TLS 를 끝내며 ACME 인증서를 받고 갱신한다. 설정 `infra/livekit/caddy.yaml` |

- 둘 다 `network_mode: host`. UDP 101 개 포트와 ICE/TCP, TURN 을 Docker 포트 프록시 없이 실제 NIC 로 받는다.
- 자원 상한(pfplay 보호): `livekit` `mem_limit: 1g`, `cpus: 1.0`; `caddy` `256m`, `0.5`. 음성 수십 명이면 1코어 이하다.
- 볼륨 `caddy-data`(`/data`): ACME 계정과 인증서. 지우면 재발급되므로 Let's Encrypt 한도에 걸릴 수 있다. `down -v` 를 하지 않는다.
- 키: `LIVEKIT_API_KEY` / `LIVEKIT_API_SECRET` 는 `.env.prod`(메인 체크아웃 `infra/.env.prod` → 배포가 VM `/opt/loft/.env.prod` 로 쓴다). compose 가 `LIVEKIT_KEYS` 로 합친다. 둘 중 하나라도 비면 컨테이너가 메시지를 남기고 멈춘다(compose 는 프로필이 꺼진 서비스도 보간하므로 `${…:?}` 를 쓸 수 없다).
- VM 배치: `/opt/loft/compose.prod.yml`, `/opt/loft/livekit/{livekit,caddy}.yaml`(배포가 `infra/` 와 같은 상대 경로로 보낸다). 배포는 VM 에 `/opt/loft/state/livekit-enabled` 가 있을 때만 `--profile livekit` 을 붙인다.

## 포트와 이름

| 바깥 | 프로토콜 | 받는 곳 | 용도 |
|---|---|---|---|
| 80 | TCP | Caddy | ACME HTTP-01 |
| 443 | TCP | Caddy | SNI `lk.loft.jeeklee.com` → TLS 종료 → `127.0.0.1:7880`(시그널링, WebSocket) / SNI `turn.loft.jeeklee.com` → TLS 종료 → `127.0.0.1:5349`(TURN over TCP, `turn.external_tls`) |
| 7881 | TCP | LiveKit | ICE/TCP |
| 3478 | UDP | LiveKit | TURN/UDP |
| 50000–50100 | UDP | LiveKit | 미디어(ICE) |

- NSG(`nsg-prod-app`)와 호스트 iptables INPUT 이 정확히 이것만 연다(O1). 7880·5349·2019(Caddy admin)는 열지 않는다. 7880 은 `bind_addresses: 127.0.0.1` 이라 루프백에만 있다.
- TURN 릴레이 포트(LiveKit 기본 30000–40000)는 **일부러 열지 않는다**. 릴레이의 상대는 같은 호스트의 SFU 뿐이라 바깥에서 들어오는 릴레이 트래픽이 없다(스모크로 확인).
- DNS: `lk.loft.jeeklee.com`, `turn.loft.jeeklee.com` → A `140.245.68.250`, Cloudflare **DNS only**(회색 구름). 프록시를 켜면 UDP·TURN·인증서 발급이 모두 깨진다.
- 공인 IP 는 설정에 적지 않는다: `rtc.use_external_ip: true` 가 STUN 으로 찾는다(로그 `found external IP via STUN`). 후보는 VM NIC `enp0s6` 에서만 모은다(host 네트워크라 Docker 브리지가 보이기 때문).
- 앱 연동(토큰 발급, 클라이언트 SDK, CSP `connect-src wss://lk.loft.jeeklee.com`)은 M3 에서 한다. 클라이언트 URL 은 `wss://lk.loft.jeeklee.com`.

## 판단 기록

- **Caddy 가 TURN TLS 도 끝낸다**(SNI 패스스루 + LiveKit 이 Caddy 인증서 파일을 읽는 방식 대신). LiveKit 은 인증서 파일이 바뀌어도 다시 읽지 않으므로 패스스루 방식은 90일 갱신마다 재시작이 필요하고, Caddy 저장소 경로(발급자 디렉터리)에 묶인다. `turn.external_tls: true` 면 LiveKit 이 `turns:turn.loft.jeeklee.com:443` 을 광고하고 5349 에서 평문 TCP 를 받는다. LiveKit 공식 자체 호스팅 구성(생성기)과 같은 모양이다.
- **이미지 `livekit/caddyl4`**: LiveKit 이 자체 호스팅 구성용으로 내는 Caddy + layer4 빌드. 직접 xcaddy 로 빌드하면 이미지 관리가 하나 더 생긴다.
- **ACME 이메일 없음**: 레포에 개인 주소를 두지 않는다. Caddy 가 자동 갱신하므로 만료 메일이 필요 없다. TLS-ALPN-01 은 끈다(`:443` 은 layer4 가 쥐고 있다). HTTP-01 만 쓴다.

## 운영

```bash
# VM 에서
cd /opt/loft
C="docker compose -p loft -f compose.prod.yml --env-file .env.prod --profile livekit"
$C ps livekit caddy
$C logs -f --since 10m livekit caddy
docker stats --no-stream loft-livekit-1 loft-caddy-1
```

- **켜기/끄기**: 켜기 = `touch /opt/loft/state/livekit-enabled` 후 배포(또는 `$C up -d livekit caddy`). 끄기 = 마커 삭제 + `$C rm -sf livekit caddy`(볼륨 유지).
- **인증서 갱신**: Caddy 가 만료 30일 전쯤 HTTP-01 로 알아서 갱신한다(80 이 열려 있어야 한다). 확인: `openssl s_client -connect 140.245.68.250:443 -servername turn.loft.jeeklee.com </dev/null 2>/dev/null | openssl x509 -noout -enddate` (lk 도 같은 방법). LiveKit 재시작은 필요 없다.
- **키 교체**: 메인 체크아웃 `infra/.env.prod` 에서 새 값 생성(`LIVEKIT_API_KEY=API$(openssl rand -hex 8)`, `LIVEKIT_API_SECRET=$(openssl rand -base64 48 | tr -d '\n=+/')`, 값을 화면에 찍지 않는다) → 배포(`livekit` 이 새 환경으로 다시 만들어진다). 옛 키로 발급된 토큰과 접속은 끊긴다. M3 이후에는 서버(토큰 발급)도 같은 배포로 새 키를 받는다.
- **업그레이드**: 이미지 태그를 정확한 버전으로 바꾸고(예: `v1.13.12`) 배포 → 아래 스모크.

## 외부 스모크

OCI 밖 호스트(집 서버)에서:

```bash
bash infra/scripts/livekit-smoke.sh            # 키는 이 체크아웃의 infra/.env.prod 에서 읽는다(출력 안 함)
```

확인 항목: DNS 두 이름이 같은 IP, `https://lk.loft.jeeklee.com/` = `OK`, `/rtc/validate` 가 유효 토큰 200·잘못된 토큰 401, `:443` 이 두 SNI 모두 검증되는 인증서, 그리고 `lk load-test`(오디오 발행 1 + 구독 1, 고정 버전 `lk` 를 `~/.cache/loft-tools` 에 체크섬 확인 후 받음)로

1. **UDP**: 서버 로그 `participant active` 의 `connectionType: udp`, 선택된 쌍의 서버 쪽 후보가 `udp4 host 140.245.68.250:500xx`(50000–50100), relay 없음.
2. **TURN/TLS**: 클라이언트 컨테이너 자기 netns 에서 VM 으로 가는 UDP 전부와 TCP 7881 을 막고(호스트 방화벽은 건드리지 않음) 다시 접속 → `connectionType: turn`, 클라이언트 쪽 선택 후보가 `relay`. 남은 길은 `turn.loft.jeeklee.com:443`(TLS)뿐이다.

근거는 서버의 info 로그 `participant active` 한 줄(선택된 쌍에 `[selected:1]` 표시, 클라이언트 주소는 LiveKit 이 가린다)이다. 로그 수준을 올릴 필요가 없다.
