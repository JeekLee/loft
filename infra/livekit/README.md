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
- VM 배치: `/opt/loft/compose.prod.yml`, `/opt/loft/livekit/{livekit,caddy}.yaml`(배포가 `infra/` 와 같은 상대 경로로 보낸다). 배포는 VM 에 `/opt/loft/state/livekit-enabled` 가 있을 때만 `--profile livekit` 을 붙이고, 그때 `livekit`·`caddy` 가 healthy 가 될 때까지(각 2분) 기다리며 아니면 로그를 찍고 실패한다.
- **설정 변경 반영**: compose 의 설정 해시는 바인드 마운트한 파일 내용을 보지 않는다. 그래서 배포가 두 파일의 sha256 을 VM `.env.prod` 의 `LOFT_LIVEKIT_CONFIG_SHA`·`LOFT_CADDY_CONFIG_SHA` 로 쓰고, compose 가 이를 각 서비스의 라벨 `loft.config-sha` 로 붙인다. 파일이 바뀌면 그 컨테이너만 다시 만들어진다. `livekit.yaml` 을 바꾼 배포는 **진행 중인 통화를 모두 끊는다**(클라이언트가 다시 붙는다). `caddy.yaml` 만 바꾸면 LiveKit 은 그대로다(TLS 접속은 다시 맺는다).

## 포트와 이름

| 바깥 | 프로토콜 | 받는 곳 | 용도 |
|---|---|---|---|
| 80 | TCP | Caddy | ACME HTTP-01 **만**(발급·갱신 때만 듣는다, 리다이렉트 없음). 닫지 않는다 |
| 443 | TCP | Caddy | SNI `lk.loft.jeeklee.com` → TLS 종료 → `127.0.0.1:7880`(시그널링, WebSocket) / SNI `turn.loft.jeeklee.com` → TLS 종료 → `127.0.0.1:5349`(TURN over TCP, `turn.external_tls`) |
| 7881 | TCP | LiveKit | ICE/TCP |
| 3478 | UDP | LiveKit | TURN/UDP |
| 50000–50100 | UDP | LiveKit | 미디어(ICE) |

- NSG(`nsg-prod-app`)와 호스트 iptables INPUT 이 정확히 이것만 연다(O1). 7880·2019(Caddy admin)는 루프백에만 있다(`bind_addresses: 127.0.0.1`, Caddy 기본값). **5349(평문 TURN/TCP)는 모든 주소에서 듣는다**: `turn.bind_addresses` 를 쓰면 UDP 3478 도 같이 옮겨 가므로 루프백으로 좁히지 못한다. NSG·iptables 가 닫고 있을 뿐이니 5349 를 열지 않는다. 열더라도 `turn.proxy_protocol` 이 127.0.0.1 이 아닌 접속은 끊는다.
- TURN 릴레이 포트(LiveKit 기본 30000–40000)는 **일부러 열지 않는다**. 릴레이의 상대는 같은 호스트의 SFU 뿐이라 바깥에서 들어오는 릴레이 트래픽이 없다(스모크로 확인).
- 릴레이 상대 제한: `turn.deny_peer_cidrs` 가 `140.245.68.250/32` 를 뺀 IPv4 전체(32개 CIDR, 만든 방법은 `livekit.yaml` 주석)를 막는다. LiveKit 이 원래 막는 루프백·링크 로컬·사설·CGNAT·NAT64 는 그 전에 걸린다. 로그인한 참가자가 TURN 으로 임의의 공인 주소에 UDP 를 보내지 못하게 하려는 것이다. 고정 IP 가 바뀌면 목록을 다시 만든다(KI-021).
- TURN/TLS 는 Caddy 가 PROXY protocol v2 헤더로 클라이언트 주소를 넘긴다(`turn.proxy_protocol: true`, 신뢰 `127.0.0.1/32`). 없으면 TURN 이 모든 클라이언트를 127.0.0.1 로 보고 그 주소를 XOR-MAPPED-ADDRESS 로 돌려주는데, Firefox 같은 브라우저는 루프백 주소를 받으면 할당을 버린다.
- DNS: `lk.loft.jeeklee.com`, `turn.loft.jeeklee.com` → A `140.245.68.250`, Cloudflare **DNS only**(회색 구름). 프록시를 켜면 UDP·TURN·인증서 발급이 모두 깨진다.
- 공인 IP 는 설정에 적지 않는다: `rtc.use_external_ip: true` 가 STUN 으로 찾는다(로그 `found external IP via STUN`). 후보는 VM NIC `enp0s6` 에서만 모은다(host 네트워크라 Docker 브리지가 보이기 때문).
- 앱 연동(M3): 서버가 `POST /api/voice/token` 으로 참가 토큰과 클라이언트 URL `wss://lk.loft.jeeklee.com` 을 준다(웹 빌드에 URL 을 넣지 않는다). `compose.prod.yml` 의 `server` 가 `LOFT_FEATURES_VOICE`(기본 `true`, M3 출시, 판정 R24), `LOFT_VOICE_LIVEKIT_URL`(기본 `wss://lk.loft.jeeklee.com`), `LOFT_VOICE_LIVEKIT_API_URL`(기본 빈 값 = URL 의 https), 그리고 이 서비스와 같은 `LIVEKIT_API_KEY`/`LIVEKIT_API_SECRET` 을 `LOFT_VOICE_LIVEKIT_API_KEY`/`SECRET` 으로 받는다. 플래그가 켜져 있는데 값이 없으면 서버가 뜨지 않고(속성 이름만 알린다), `deploy.sh` 가 이미지를 보내기 전에 멈춘다. 서버 → LiveKit API 경로(헤어핀)는 KI-026. 웹 CSP `connect-src` 는 `wss://lk.loft.jeeklee.com https://lk.loft.jeeklee.com`(livekit-client 가 실패한 접속 뒤 `GET /rtc/validate`, 온라인·오프라인 때 `HEAD /` 를 https 로 부른다). TURN·미디어는 `RTCPeerConnection` 이라 CSP 대상이 아니다.

## 음성 플래그를 처음 켤 때 (M3 마지막 PR·그 배포)

M3 의 F1(#160, 판정 R24)이 플래그를 켰다. M4 가 작업실을 켠 방식과 같다:

- 웹: `apps/web/Dockerfile` 빌드 단계의 `ARG VITE_FEATURE_VOICE=true` + `ENV VITE_FEATURE_VOICE=${VITE_FEATURE_VOICE}`(빌드 시점 플래그). `apps/web/.env.production` 에 두지 않는다: `.dockerignore`(`**/.env.*`)가 빌드 컨텍스트에서 빼서 로컬 빌드만 바뀐다(M4 최종 리뷰 I2).
- 서버: `compose.prod.yml` 의 `LOFT_FEATURES_VOICE: ${LOFT_FEATURES_VOICE:-true}`. `application.yml` 기본값은 `false` 로 남는다(LiveKit 설정이 없는 맨 jar 도 떠야 한다). 운영에서는 compose 가 정한다.
- `deploy.sh` 는 `.env.prod` 의 `LOFT_FEATURES_VOICE=false`(그리고 `true`/`false` 가 아닌 값)를 이미지를 만들기 전에 거절한다: 웹 이미지가 켜져 있어 마이크 버튼이 404 서버 앞에 서게 된다. 배포 뒤에는 서버 컨테이너의 `LOFT_FEATURES_VOICE` 가 `true` 가 아니면 실패한다(`infra/scripts/lib/server-flags.sh`). 다시 끄려면 Dockerfile ARG 와 compose 기본값을 함께 바꾸는 코드 변경이다.
- 지키는 테스트: `apps/web/test/feature-flags.test.ts`(Dockerfile ARG/ENV, compose 기본값 두 개, deploy.sh 거절), `FeatureFlagDefaultsTest`(application.yml 기본 `false`), `bash infra/scripts/test/server-flags.test.sh`.

배포를 맡은 사람이 따른다:

1. 메인 체크아웃 `infra/.env.prod` 에 `LOFT_FEATURES_VOICE` 줄이 없는지(값은 보지 말고 `grep -c '^LOFT_FEATURES_VOICE=' infra/.env.prod` 가 0). `false` 면 `deploy.sh` 가 멈추니 줄을 지운다. `LIVEKIT_API_KEY`/`SECRET` 은 `deploy.sh` 가 늘 확인한다.
2. VM 에 `/opt/loft/state/livekit-enabled` 가 있는지(`deploy.sh --status` 의 마커), LiveKit·Caddy 가 healthy 인지. 없으면 서버는 토큰을 주지만 브라우저가 `wss://lk.loft.jeeklee.com` 에 닿지 못한다.
3. 배포 출력에서 `deploy: server LOFT_FEATURES_VOICE=true` 와 스모크의 두 줄 `PASS /assets/index-….js is built with VITE_FEATURE_VOICE=true`, `PASS … has the voice client (/api/voice/token)` 를 확인한다. 손으로 확인(공개 주소):
   ```bash
   asset="$(curl -s https://loft.jeeklee.com/ | grep -o '/assets/index-[^"]*\.js' | head -n 1)"
   curl -s "https://loft.jeeklee.com$asset" | grep -cE 'VITE_FEATURE_VOICE:[`"'"'"']true'   # 1 이상
   curl -s "https://loft.jeeklee.com$asset" | grep -c '/api/voice/token'                     # 1 이상
   ```
   `/api/voice/token` 만으로는 부족하다: `features.voice` 는 실행 시점 분기라 꺼진 빌드에도 이 문자열이 있다. 판정은 첫 줄(Vite 가 진입 청크에 넣는 `import.meta.env` 의 `VITE_FEATURE_VOICE`)이다.
4. 서버 → LiveKit API 경로(KI-026, 헤어핀): `ssh prod-app-01 'docker exec loft-server-1 curl -sS -o /dev/null -w "%{http_code}\n" https://lk.loft.jeeklee.com/'` 이 200. 아니면 KI-026 의 대안(`LOFT_VOICE_LIVEKIT_API_URL` + `extra_hosts: lk.loft.jeeklee.com:host-gateway`)을 적용한다. 이 경로는 계정 삭제 때 `RemoveParticipant` 에만 쓰인다.
5. 두 브라우저(서로 다른 Google 계정, 가능하면 한쪽은 다른 네트워크)로 `https://loft.jeeklee.com` 에 들어가 같은 층에서 마이크를 켜고: 가까우면 서로 들리고, 6타일 밖으로 가면 끊기고, 다른 층에서는 안 들리는지. 브라우저 콘솔에 CSP 위반(`connect-src`)이 없는지.
6. 결과(1–5)를 M3 최종 리포트에 남긴다. 4 가 200 이면 KI-026 을 Resolved 로 바꾼다.  첫 배포(`dc095cd3`, 2026-11-05)에서 4 는 200, KI-026 Resolved.

## 판단 기록

- **Caddy 가 TURN TLS 도 끝낸다**(Ruling R15, 설계의 R5 "SNI 패스스루" 를 대신한다). SNI 패스스루 + LiveKit 이 Caddy 인증서 파일을 읽는 방식은 쓰지 않는다. LiveKit 은 인증서 파일이 바뀌어도 다시 읽지 않으므로 패스스루 방식은 90일 갱신마다 재시작이 필요하고, Caddy 저장소 경로(발급자 디렉터리)에 묶인다. `turn.external_tls: true` 면 LiveKit 이 `turns:turn.loft.jeeklee.com:443` 을 광고하고 5349 에서 평문 TCP 를 받는다. LiveKit 공식 자체 호스팅 구성(생성기)과 같은 모양이다.
- **이미지 `livekit/caddyl4`**: LiveKit 이 자체 호스팅 구성용으로 내는 Caddy + layer4 빌드. 직접 xcaddy 로 빌드하면 이미지 관리가 하나 더 생긴다.
- **Caddy 헬스체크의 한계**: `caddy` 헬스체크는 관리 API(`127.0.0.1:2019/config/`)만 본다. layer4 경로가 깨지거나 인증서가 만료돼도 healthy 로 남는다(받아들인 한계). 실제 경로와 인증서는 `livekit-smoke.sh` 로 확인한다.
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

- **켜기/끄기**: 켜기 = `touch /opt/loft/state/livekit-enabled` 후 배포(또는 `$C up -d livekit caddy`). 끄기 = 마커 삭제 + `$C rm -sf livekit caddy`(볼륨 유지, 다음 배포도 마커가 없으면 이 둘을 멈춘다).
- **완전히 걷어내기**: 위의 끄기 + `docker volume rm loft_caddy-data`(ACME 계정·인증서) + Cloudflare 의 `lk.loft`·`turn.loft` A 레코드 삭제 + 메인 체크아웃 `infra/.env.prod` 와 VM `/opt/loft/.env.prod` 의 `LIVEKIT_*` 줄 삭제(VM 쪽은 다음 배포가 메인 파일로 다시 쓴다).
- **인증서 갱신**: Caddy 가 만료 30일 전쯤 HTTP-01 로 알아서 갱신한다. **80 이 열려 있어야 한다**: 평소 80 에는 아무것도 듣지 않아(바깥에서 `refused`) 쓰지 않는 포트처럼 보이지만 ACME 풀이 전용이다. 정리한다고 닫으면 다음 갱신(약 60일 뒤)이 조용히 실패하고, 만료되는 날 음성이 끊겨서야 알게 된다. 만료일은 이 호스트에서 `bash infra/scripts/deploy.sh --status` 의 `== LiveKit TLS certificates`(두 이름의 `notAfter`)로 본다. 손으로 확인: `openssl s_client -connect 140.245.68.250:443 -servername turn.loft.jeeklee.com </dev/null 2>/dev/null | openssl x509 -noout -enddate` (lk 도 같은 방법). LiveKit 재시작은 필요 없다.
- **키 교체**: 메인 체크아웃 `infra/.env.prod` 에서 새 값 생성(`LIVEKIT_API_KEY=API$(openssl rand -hex 8)`, `LIVEKIT_API_SECRET=$(openssl rand -base64 48 | tr -d '\n=+/')`, 값을 화면에 찍지 않는다) → 배포(`livekit` 이 새 환경으로 다시 만들어진다). 옛 키로 발급된 토큰과 접속은 끊긴다. M3 이후에는 서버(토큰 발급)도 같은 배포로 새 키를 받는다.
- **업그레이드·설정 변경**: 이미지 태그를 정확한 버전으로 바꾸거나(예: `v1.13.12`) `livekit.yaml`/`caddy.yaml` 을 고치고 배포 → 바뀐 컨테이너가 다시 만들어진다(통화가 끊긴다) → 아래 스모크.

## 외부 스모크

OCI 밖 호스트(집 서버)에서:

```bash
bash infra/scripts/livekit-smoke.sh            # 키는 이 체크아웃의 infra/.env.prod 에서 읽는다(출력 안 함)
```

확인 항목: DNS 두 이름이 같은 IP, `https://lk.loft.jeeklee.com/` = `OK`, `/rtc/validate` 가 유효 토큰 200·잘못된 토큰 401, `:443` 이 두 SNI 모두 검증되는 인증서, 그리고 `lk load-test`(오디오 발행 1 + 구독 1, 고정 버전 `lk` 를 `~/.cache/loft-tools` 에 체크섬 확인 후 받음)로

1. **UDP**: 서버 로그 `participant active` 의 `connectionType: udp`, 선택된 쌍의 서버 쪽 후보가 `udp4 host 140.245.68.250:500xx`(50000–50100), relay 없음.
2. **TURN/TLS**: 클라이언트 컨테이너 자기 netns 에서 VM 으로 가는 UDP 전부와 TCP 7881 을 막고(호스트 방화벽은 건드리지 않음) 다시 접속 → `connectionType: turn`, 클라이언트 쪽 선택 후보가 `relay`. 남은 길은 `turn.loft.jeeklee.com:443`(TLS)뿐이다.

근거는 서버의 info 로그 `participant active` 한 줄(선택된 쌍에 `[selected:1]` 표시, 클라이언트 주소는 LiveKit 이 가린다)이다. 로그 수준을 올릴 필요가 없다.

## perform 첫 켜기 확인 목록

M6 최종 수정은 웹 이미지 `VITE_FEATURE_PERFORM=true` / 운영 compose `LOFT_FEATURES_PERFORM=true` 를 함께 켠다. 배포는 양쪽 플래그와 공개 번들을 확인한다. `application.yml` 의 기본 false 는 유지한다.

- 로컬: `VITE_FEATURE_PERFORM=true corepack pnpm e2e:live` 로 실제 서버·임시 PostgreSQL·로컬 LiveKit·Chromium 회귀를 실행한다. hermetic `e2e` 는 Docker 를 쓰지 않는다.
- 2브라우저 및 3브라우저(중간 입장 포함)의 **청중 최종 master 믹스**에서 실제 mp3 클릭과 공연자 비프를 검출한다. 각 실행 N/p50/p95/max 및 누락·부분 비프·녹음 공백을 기록하고 |오차| p95≤30ms 를 확인한다. 결과는 `docs/spikes/S1-perform-sync.md` 의 M6 측정과 `docs/load-smoke.md` 에 둔다.
- WebCodecs 출력의 −1μs timestamp 반올림 회귀를 확인한다(F7b/R30). 제출 순서 대응과 검산/resync 를 사용하고 정상 PCM 을 exact-key 조회로 버리지 않는다.
- 일반 음성 거리·차단·층·마이크 회귀, 부스 이동/원래 자리 복귀, 토크백 hold/끄기, 공연자 없음/단절 시 곡 지속, 다음 곡 D 자동 상승, 로그인 전 기능 게이트를 확인한다.
- LiveKit 버전 변경 때 Opus padding 도장 보존을 확인한다. 비영 padding 은 RFC MUST 위반(KI-040)이고 E2EE 를 켜지 않는다. 도장 없는 프레임을 추측해 정렬하지 않는다.
- 3분 부하(작업실 4×8 + 홀 10 + 실제 perform 2브라우저)의 곡 넘어감 p99<50ms·범위 밖 상태 0·오류 0·월드 틱 p99·정렬 p95 를 기록한다.

사용자 실기기 확인(합성 비프 검사와 별도, KI-041):

- [ ] Chrome/Edge 에서 내장 마이크 + 유선 이어폰으로 소리 맞추기: 처프 8회, 검출≥5, IQR≤10ms, 저장값·재측정 확인.
- [ ] USB 마이크 + 유선 출력에서 반복 보정하고 5분 노래를 다른 기기의 청중이 들어본다. 시작·중간·끝의 목소리/반주 어긋남과 끊김을 기록한다.
- [ ] Bluetooth 출력은 장치/프로필을 바꾼 뒤 반드시 다시 맞추고 지연·안정성을 별도로 기록한다. 유선 결과로 Bluetooth 를 통과 처리하지 않는다.
- [ ] 입력/출력 장치를 바꾸면 이전 조합 보정값을 잘못 쓰지 않는지, 건너뛰기는 추정값 표시인지 확인한다.
- [ ] 공연 시작 전 이어폰 안내, 부스 이동·이동 잠금·오른쪽 지금 재생의 커버/LP + 막대 무대와 바로 아래 작은 토크백 블록(받기 스위치·발화자 상태), 900px 미만 시트 자동 펼침, 청중의 같은 무대, 맵 캔버스 크기·발 아래 안내 보존·끝난 뒤 자리와 마이크 복원을 확인한다.
- [ ] 청중 토크백을 누를 때만 공연자에게 들리는지, 끄기·방 떠남·끊김 뒤 hold 가 남지 않는지 확인한다.
- [ ] 공연자 연결을 끊어도 청중 반주가 튀지 않고 목소리만 빠지는지, 유예 안 복귀하면 부스에서 이어지는지 확인한다.

실기기 결과에는 날짜·브라우저 버전·입력/출력 장치·보정 방식/값·듣기 결과를 남긴다. 운영에서 불일치가 생기면 Dockerfile의 웹 플래그와 compose의 서버 플래그를 함께 내리는 코드 변경과 배포 검사를 조정해 일반 재생/음성으로 돌아간다. `.env.prod`에 `LOFT_FEATURES_PERFORM=false`만 두면 배포가 거절된다.
