# 런북: 집 서버 → OCI 컷오버와 롤백 (M7)

운영(`https://loft.jeeklee.com`)을 집 서버의 compose 프로젝트 `loft` 에서 OCI VM `example-host` 의 `/opt/loft`(같은 프로젝트 이름 `loft`)로 옮긴다. 결정은 ADR-0012, 터널 장착 규칙은 Ruling R2(`/opt/loft/state/tunnel-armed`), 이미지 배송은 R6.

**한 가지 원칙**: 한 터널(`loft`)에 커넥터가 둘이면 Cloudflare 가 요청을 둘에 나눈다. 두 호스트에 **서버가 동시에 떠 있으면** 쓰기가 두 DB 로 갈라지고 합칠 수 없다(KI-023). 그래서 순서는 "집 서버를 멈춘다 → DB 를 옮긴다 → OCI 커넥터를 켠다 → 집 커넥터를 끈다"이고, 커넥터 둘이 겹치는 동안 집 쪽에는 서버가 없다.

모든 명령은 **집 서버의 메인 체크아웃**에서 실행한다(worktree 아님). 단계마다 `확인` 이 통과해야 다음으로 간다. `실패하면` 줄이 그 단계에서 할 일이다.

```sh
cd <repo-root>
hdc="docker compose -f infra/compose.prod.yml --env-file infra/.env.prod --profile tunnel"   # 집 스택
vdc="env -u COMPOSE_PROFILES docker compose -p loft -f /opt/loft/compose.prod.yml --env-file /opt/loft/.env.prod"   # VM 스택(ssh 로)
log=~/loft-cutover/timeline.txt; install -d -m 0700 ~/loft-cutover
# VM 에서 loft 의 server·web·cloudflared 가 하나도 돌지 않으면 0, 하나라도 돌면 1, ssh 가 실패하면 255
oci_quiet='for s in server web cloudflared; do [ -z "$(docker ps -q --filter label=com.docker.compose.project=loft --filter label=com.docker.compose.service=$s)" ] || { echo "OCI $s still running"; exit 1; }; done; echo "OCI server/web/cloudflared stopped"'
```

`vdc`·`oci_quiet` 는 `ssh example-host "$vdc …"` 처럼 집에서 펼쳐 보낸다. `env -u COMPOSE_PROFILES` 는 프로필이 마커로만 정해지게 한다(R10).

도구:

- `bash infra/scripts/cutover-db.sh plan|drill|compare|wipe-vm --yes|run --yes`: DB 를 옮기고 테이블마다 행 수를 비교한다. 기본은 읽기 전용(`plan`)이다. `/opt/loft/state/tunnel-armed` 가 있으면 `wipe-vm`·`run` 을 거절한다.
- `bash infra/scripts/tunnel-connectors.sh [--expect home|oci|both|none] [--wait 초]`: 터널 `loft` 의 커넥터와 출발 IP(집 = 실행할 때 알아낸 이 호스트의 공인 IP 또는 `LOFT_HOME_EGRESS_IP`, 집 IP 는 레포에 두지 않는다. OCI = `203.0.113.10`)를 보여 준다(읽기 전용). `--expect no-oci` 는 "OCI 커넥터도 모르는 커넥터도 없다"이고, 롤백에서 집을 켜기 전의 관문이다. `cloudflared tunnel info loft` 를 그냥 치지 않는다: 이 호스트의 `~/.cloudflared/config.yml` 이 다른 터널(`spark`)을 가리켜 그 터널이 나온다(KI-022). 스크립트는 `--config /dev/null` 과 `infra/cloudflared/loft.yml` 의 터널 id 를 쓴다.

예상 중단 시간: 1단계부터 5단계 통과까지 **10분 안팎**. DB 는 수 MB 라 덤프·배송·복원이 1분 안쪽이고, 나머지는 서버 기동(약 1분)과 확인이다.

## 0. 사전 점검 (중단 없음)

0.1 메인 체크아웃이 깨끗한 `main` 이고 `origin/main` 과 같다.

```sh
git fetch origin && git status --porcelain && git rev-parse --abbrev-ref HEAD && git rev-parse HEAD origin/main
```

- 확인: `status` 출력이 비어 있고, 브랜치가 `main` 이며, 두 SHA 가 같다.
- 실패하면: 코디네이터 흐름대로 `git pull --ff-only` 한다(`reset --hard` 금지). 더러우면 원인을 먼저 찾는다.

0.2 `infra/.env.prod` 의 DB 계정이 집 DB 의 실제 계정과 같다. `deploy.sh` 가 VM 의 `/opt/loft/.env.prod` 를 이 파일로 쓴다. 그래서 컷오버 뒤 OCI DB 는 **집과 같은 사용자·비밀번호**로 초기화되고, 복원한 데이터도 그 사용자 소유가 된다(`--no-owner`). 값도 해시도 출력하지 않고 한 줄에서 비교만 한다(솔트 없는 해시는 약한 비밀번호를 드러낼 수 있다).

```sh
[ "$(docker exec "$($hdc ps -q postgres)" sh -c 'printf "%s\n%s\n" "$POSTGRES_USER" "$POSTGRES_PASSWORD"' | sha256sum)" \
  = "$({ sed -n 's/^LOFT_DB_USER=//p' infra/.env.prod | tail -n 1; sed -n 's/^LOFT_DB_PASSWORD=//p' infra/.env.prod | tail -n 1; } | sha256sum)" ] \
  && echo "same DB credentials" || echo "DB credentials DIFFER"
```

- 확인: `same DB credentials`.
- 실패하면(`DB credentials DIFFER`): 멈춘다. `.env.prod` 를 바꾼 적이 있거나 값에 따옴표가 있으면 해시가 다르다. 집 DB 의 비밀번호가 맞는 값이니 `.env.prod` 를 그 값으로 고친다(PostgreSQL 은 비밀번호를 초기화 때 한 번만 쓴다).

0.3 VM 의 시험용 DB 를 지운다. O2 시험 배포가 다른 비밀번호로 만든 볼륨이다. 그대로 두면 다음 배포에서 서버가 DB 인증에 실패한다. 시험 데이터라 잃을 것이 없다.

```sh
ssh example-host 'test ! -e /opt/loft/state/tunnel-armed && echo not-armed'
bash infra/scripts/cutover-db.sh wipe-vm --yes
```

- 확인: `not-armed` 가 나오고, 이어서 `removed volume loft_postgres-data`(또는 `does not exist`)가 나온다.
- 실패하면: `tunnel-armed` 가 있으면 **멈춘다**. 누군가 이미 장착했다는 뜻이고, VM DB 가 운영 DB 일 수 있다. ssh 가 안 되면 `~/.ssh/config` 의 `example-host` 과 NSG(집 IP 만 22)를 본다.

0.4 LiveKit 마커가 있는지 확인하고 VM 에 `main` 을 배포한다(터널 미장착).

LiveKit(`livekit` 프로필: `livekit`·`caddy`, `infra/livekit/README.md`)은 터널·DB 와 무관하다. 그래서 컷오버 전에 켜 두고, 컷오버 내내 그대로 둔다. 배포는 마커가 없는 프로필의 서비스를 멈추므로(R10), 마커를 배포 **전에** 만든다. 조건은 세 가지다:

- O3 가 `main` 에 있다.
- 메인 체크아웃의 `infra/.env.prod` 에 `LIVEKIT_API_KEY`·`LIVEKIT_API_SECRET` 가 있다.
- `lk.`·`turn.loft.jeeklee.com` A 레코드가 `203.0.113.10` 이다.

마커는 O3 를 머지할 때 이미 만들었다(2026-11-05). `touch` 는 있으면 아무것도 바꾸지 않으므로 그대로 다시 쳐도 된다. 배포는 마커가 있으면 `livekit`·`caddy` 가 healthy 가 될 때까지 기다린다. `livekit.yaml`·`caddy.yaml` 이 바뀌었으면 그 컨테이너를 다시 만든다(설정 해시 라벨). 마커 없이 배포하면 R10 에 따라 두 컨테이너가 지워진다.

```sh
grep -cE '^LIVEKIT_API_(KEY|SECRET)=.+' infra/.env.prod      # 2 여야 한다(값은 출력하지 않는다)
ssh example-host 'touch /opt/loft/state/livekit-enabled'
corepack pnpm run deploy
ssh example-host "$vdc --profile livekit ps livekit caddy"
```

- 확인: 마지막 `ps` 에서 `livekit`·`caddy` 가 `healthy` 다. 배포 출력에는 `TUNNEL NOT ARMED` 경고, `server healthy`·`livekit healthy`·`caddy healthy`, `smoke: all checks passed`, `check-forwarded-headers: all checks passed` 가 나오고 마지막이 `done on example-host (tunnel not armed: not public)`. 이미지 태그는 `git rev-parse --short HEAD` 와 같다(`ssh example-host "$vdc images"`).
- 실패하면: 출력의 단계에서 고친다. 이 시점에는 공개 서비스가 집이라 사용자 영향이 없다.

0.5 디스크와 상태를 본다. `plan` 은 읽기만 한다.

```sh
df -h ~ ; ssh example-host 'df -h /opt/loft /var/lib/docker'
bash infra/scripts/deploy.sh --status
bash infra/scripts/cutover-db.sh plan
```

- 확인: `--status` 가 `configured tag` 와 `running:` 의 `server=`·`web=` 태그 = 0.4 의 SHA, `marker tunnel-armed: absent`, `marker livekit-enabled: SET` 을 보인다. 양쪽 모두 여유가 DB 크기(`home DB size`)의 10배 이상이다. `VM postgres runs with the same user/password/db as home (hash)`. 행 수 비교는 이 시점에 MISMATCH 가 정상이다(VM 은 빈 DB).
- 실패하면: 해시가 다르면 0.2 로 돌아간다. 공간이 모자라면 오래된 이미지(`docker image ls 'loft-*'`)를 정리한다. 선행 프로젝트 이미지는 건드리지 않는다.

0.6 덤프 훈련: 집 DB 를 덤프해 임시 컨테이너(네트워크 없음)에 복원하고 비교한다. 집 DB 는 읽기만 하고 VM 은 건드리지 않는다.

```sh
bash infra/scripts/cutover-db.sh drill
```

- 확인: 덤프·복원 시간이 나오고 `compare: all N entries match` 가 나온다. 서버가 도는 중이라 `loft.spring_session` 같은 행 수가 한두 개 다를 수 있다. 그때는 한 번 더 돌린다.
- 실패하면: `pg_restore` 오류는 컷오버에서도 그대로 난다. 원인을 고치기 전에는 진행하지 않는다.

0.7 커넥터가 집 하나뿐인지 보고 시작 시각을 적는다.

```sh
bash infra/scripts/tunnel-connectors.sh --expect home
echo "start $(date -Is)" | tee -a "$log"
```

- 확인: `OK (expected home)`.
- 실패하면: OCI 커넥터가 보이면 R2 위반이다. 즉시 `ssh example-host "rm -f /opt/loft/state/tunnel-armed; $vdc --profile tunnel rm -sf cloudflared"` 를 하고 원인을 찾는다.

LiveKit 은 0.4 부터 켜져 있다. 아래 3단계의 compose 호출은 마커가 있으면 `--profile livekit` 도 붙인다. 그래야 R10 과 같은 결과가 되어 LiveKit 을 건드리지 않는다.

## 1. 공지하고 집 서버를 멈춘다 (중단 시작)

앱 안에 공지 배너는 없다. 사용자에게 쓰는 채널로 미리 알린다. 예: "Loft 이사 중: 오늘 HH:MM 부터 10분쯤 접속이 안 됩니다. 로그인은 유지되고, 열어 둔 창은 저절로 다시 붙습니다." 열린 WebSocket 은 끊기고, 클라이언트가 30초 상한의 백오프로 다시 시도한다(`apps/web/src/app/realtime-connection.ts`). 세션 행은 그대로 옮기므로 다시 로그인할 필요가 없다.

```sh
echo "step1 $(date -Is)" | tee -a "$log"
$hdc stop server web
$hdc ps
```

- 확인: `server`·`web` 가 `exited`, `postgres`·`cloudflared` 는 `running` 이다. `curl -s -o /dev/null -w '%{http_code}\n' https://loft.jeeklee.com/` 가 `502` 다(Cloudflare 오류 화면).
- 실패하면: `stop` 이 멈추면 다시 친다. `server` 가 살아 있으면 2단계로 가지 않는다(`cutover-db.sh run` 도 거절한다).

왜 이렇게 멈추는가:

- `postgres` 는 덤프를 위해 켜 둔다.
- `cloudflared` 도 켜 둔다. 이 커넥터 뒤에는 이제 `web` 이 없어서 502 만 돌려줄 뿐 집 DB 에 쓸 수 없다. 터널은 끝까지 커넥터가 붙어 있으므로 사용자는 "터널 없음"(1033)이 아니라 짧은 502 를 본다. 3·4단계에서 커넥터가 바뀌는 것을 `tunnel-connectors.sh` 로 확인할 수 있다.
- `web` 도 멈춘다. `web` 만 살아 있으면 SPA 는 뜨는데 API 가 모두 502 가 된다. 사용자는 깨진 화면보다 오류 화면을 보는 편이 낫다.

## 2. DB 를 옮긴다 (집 덤프 → VM 복원 → 행 수 비교)

```sh
echo "step2 $(date -Is)" | tee -a "$log"
bash infra/scripts/cutover-db.sh run --yes
```

스크립트가 하는 일(순서대로, 어디서 실패해도 멈춘다):

1. 집 server/web 이 멈췄는지, VM 에 `tunnel-armed` 가 없는지, VM postgres 의 계정이 집과 같은지(해시) 확인한다.
2. 집 postgres 안에서 `pg_dump -Fc` → `~/loft-cutover/loft-home-<UTC>.dump`(0600)를 만들고 `pg_restore --list` 로 읽히는지 본다. 테이블별 행 수를 `….counts` 로 남긴다.
3. zstd 로 VM `/opt/loft/backups/cutover-<UTC>.dump.zst` 에 보내고 sha256 이 같은지 본다.
4. VM 의 `postgres`/`server`/`web`(그리고 혹시 있는 `cloudflared`) 컨테이너와 볼륨 `loft_postgres-data` 를 지운다. 0.4 의 빈 DB 에는 Flyway 테이블과 스모크가 만든 세션만 있다.
5. VM 에 postgres 만 새로 띄운다(`/opt/loft/.env.prod` = 집 계정). healthy 가 되면 계정 해시를 다시 확인한다.
6. `pg_restore --no-owner --no-acl --single-transaction --exit-on-error` 로 복원한다(빈 DB 라 `--clean` 이 필요 없다).
7. 집과 VM 에서 다음을 세어 비교하고, 하나라도 다르면 0 이 아닌 값으로 끝난다:
   - 모든 기본 테이블의 `count(*)`
   - 모든 시퀀스의 `last_value`
   - Flyway 이력의 `version:checksum` 목록

   이 중 `loft.flyway_schema_history`, `loft.users`, Spring Session 의 **`loft.spring_session`·`loft.spring_session_attributes`**(로그인 유지)가 들어 있어야 한다.

`infra/scripts/restore-db.sh --target loft` 를 쓰지 않는 이유:

- 의미는 맞다. 서버가 떠 있으면 거절하고, 한 트랜잭션으로 복원한다.
- 하지만 프로젝트 이름 `loft` 가 박혀 있다. 그 스크립트를 감싼 도구를 이 호스트에서 시험하면 집 운영 DB 에 복원하게 된다.
- `cutover-db.sh` 는 같은 플래그로 직접 복원하고, 덤프·배송·비교를 한 곳에서 확인한다.

- 확인: `compare: all N entries match: row counts, sequences, Flyway checksums (sessions included: users stay logged in)`, `done. The VM DB now equals the home DB.`
- 실패하면: VM 에는 아직 커넥터가 없고 집 DB 는 그대로다. 어느 단계에서 멈췄든 원인을 고치고 `run --yes` 를 다시 돌리면 된다. VM DB 를 매번 새로 만들고, 앞선 실행이 지운 뒤라 VM postgres 가 없으면 postgres 만 다시 띄운다. 10분 안에 못 고치면 롤백 A(아래)로 집을 다시 켠다.

## 3. OCI 스택을 올리고 터널을 장착한다

```sh
echo "step3 $(date -Is)" | tee -a "$log"
ssh example-host "$vdc up -d --no-build --wait server web && $vdc ps"
```

- 확인: `server`·`web` 가 `healthy` 다.
- 실패하면: `ssh example-host "$vdc logs --tail 100 server"` 를 본다. Flyway 오류면 복원한 스키마와 이미지가 맞지 않는 것이다. 집이 VM 보다 오래된 이미지였다면 Flyway 가 새 마이그레이션을 적용하는 것은 정상이다.

장착 전에 ssh 포워드로 VM 을 스모크한다(공개 경로와 같은 검사).

```sh
ssh -N -o ExitOnForwardFailure=yes -L 127.0.0.1:18089:127.0.0.1:8088 example-host & fwd=$!; sleep 3
bash infra/scripts/smoke.sh http://127.0.0.1:18089; rc=$?; kill "$fwd"; [ "$rc" = 0 ] && echo "forward smoke ok"
```

포워드는 `$!` 로 지운다. `pkill -f` 는 이 줄을 돌리는 셸 자신과도 맞을 수 있다.

- 확인: `smoke: all checks passed`, `forward smoke ok`.
- 실패하면: 장착하지 않는다. 고치거나 롤백 A.

장착한다. 마커를 만든 뒤 `deploy.sh` 와 같은 env 로 cloudflared 를 띄운다. 이 단계에서 `corepack pnpm run deploy` 를 쓰지 않는 이유가 있다. 배포 끝의 공개 스모크가 아직 살아 있는 집 커넥터(502)에 걸려 무작위로 실패하기 때문이다.

```sh
[ -z "$($hdc ps -q server web)" ] && echo "home server/web stopped" \
  && ssh example-host 'touch /opt/loft/state/tunnel-armed' \
  && ssh example-host "p='--profile tunnel'; [ -e /opt/loft/state/livekit-enabled ] && p=\"\$p --profile livekit\"; $vdc \$p up -d --no-build --wait && $vdc \$p ps" \
  && bash infra/scripts/tunnel-connectors.sh --expect both --wait 60
```

첫 줄은 2단계가 확인한 불변식(집에는 쓰기를 받는 서버가 없다)을 장착 직전에 한 번 더 본다.

- 확인: `home server/web stopped`, VM 에 `cloudflared` 가 `healthy` 로 있고, `OK (expected both)` 가 나온다.
- 실패하면: cloudflared 로그를 본다(`ssh example-host "$vdc --profile tunnel logs --tail 50 cloudflared"`). 자격 증명은 `deploy.sh` 가 `/opt/loft/secrets/cloudflared-loft.json`(0400, uid 1001)에 둔다. 5분 안에 안 붙으면 마커를 지우고(`rm /opt/loft/state/tunnel-armed`) `rm -sf cloudflared` 한 뒤 롤백 A.

지금은 커넥터가 둘이다. 요청 일부는 집 커넥터로 가서 502 를 받는다. **바로 4단계로 간다.**

## 4. 집 cloudflared 를 멈춘다

```sh
echo "step4 $(date -Is)" | tee -a "$log"
$hdc stop cloudflared
bash infra/scripts/tunnel-connectors.sh --expect oci --wait 60
```

- 확인: `OK (expected oci)`. 커넥터가 하나 남고 origin 이 `203.0.113.10` 이다.
- 실패하면: 집 커넥터가 60초 뒤에도 보이면 `$hdc ps cloudflared` 로 정말 멈췄는지 본다. `other` 가 보이면 그 IP 가 어디인지 확인한다(다른 호스트에서 같은 자격 증명으로 뜬 커넥터).

## 5. 공개 스모크 (중단 끝)

```sh
bash infra/scripts/smoke.sh https://loft.jeeklee.com && echo "step5-pass $(date -Is)" | tee -a "$log"
```

`smoke.sh` 가 M2/M2b 검사를 모두 덮는다:

- 로그인 화면·딥 링크 SPA 200, `/actuator/health` UP, `/actuator/env`·`metrics` 404
- 익명 `/api/me` 401 JSON(`COM-401`)
- 세션 없는 `/ws` 업그레이드 401, 낯선 Origin 의 `/ws` 403
- `/assets/art/…` `no-cache` + ETag, 해시된 `/assets/*.js` `immutable`
- `/oauth2/authorization/google` 302/303 → `redirect_uri=https://loft.jeeklee.com/login/oauth2/code/google`, `LOFT_SESSION` HttpOnly·Secure·Lax
- 보안 헤더 한 벌

- 확인: `smoke: all checks passed`. 브라우저로 이미 로그인된 계정이 홈에 바로 들어가고(세션 유지), 월드에 입장되는지 손으로 한 번 본다.
- 실패하면: 실패한 검사를 본다. VM 쪽 문제면 `ssh example-host "$vdc logs --tail 100 server web"`. 15분 안에 못 고치면 롤백 A.

LiveKit 외부 스모크(O3, 이 호스트에서, 키는 `infra/.env.prod` 에서 읽고 출력하지 않는다):

```sh
bash infra/scripts/livekit-smoke.sh
```

- 확인: `livekit-smoke: all checks passed`. 검사 항목은 다음과 같다:
  - 두 이름의 DNS·인증서, `/rtc/validate`
  - UDP 미디어(`udp4 host 203.0.113.10:500xx`)
  - UDP 를 막은 클라이언트의 TURN/TLS relay
- 실패하면: M3 전에는 LiveKit 을 쓰는 기능이 없으므로 **롤백 사유가 아니다**. 결과를 실행 기록에 남기고, `infra/livekit/README.md` 의 운영 절로 따로 고친다(`ssh example-host "$vdc --profile livekit logs --tail 100 livekit caddy"`).

중단 시간 = `step1` 부터 `step5-pass` 까지(`cat "$log"`).

## 6. 마무리

6.1 집 스택은 **멈춘 채 두고 지우지 않는다**(볼륨 `loft_postgres-data` 포함, 롤백용). 1단계 뒤에도 덤프를 위해 켜 둔 집 `postgres` 를 여기서 멈춘다. 2단계가 덤프를 끝냈으므로 더 쓸 일이 없고, 켜 두면 아무도 보지 않는 두 번째 운영 DB 처럼 보인다.

```sh
$hdc stop postgres
docker inspect -f '{{.Name}} {{.HostConfig.RestartPolicy.Name}} {{.State.Status}}' $($hdc ps -aq)
```

- 확인: 네 컨테이너 모두 `unless-stopped exited` 다. 재부팅이나 Docker 재시작 때 `unless-stopped` 는 **멈춘 상태로 남는다**(Docker 문서의 동작). 직접 멈춘 컨테이너는 다시 켜지 않는다. 이 호스트에는 loft 스택을 띄우는 systemd 유닛이나 cron 이 없다(2026-11-04 확인: `systemctl list-unit-files | grep loft`, `crontab -l` 모두 비어 있음). 재부팅으로 직접 시험하지는 않았다.
- 주의: 메인 체크아웃에서 `$hdc up` 이나 `start` 를 치지 않는다. `corepack pnpm run deploy` 는 이제 VM 으로만 배포하므로 집 스택을 켜지 않는다.

6.2 집 스택 제거 예정일: 컷오버 + 7일. `docs/TECH_DEBT.md` TD-012 에 날짜를 적는다. **롤백 B 를 했다면 하지 않는다**(그때 집이 운영이다). B.5 가 TD-012 를 취소한다.

그날은 먼저 관문을 본다. 셋 다 통과해야 지운다:

1. VM 이 운영이다(`marker tunnel-armed: SET`).
2. 터널 커넥터가 OCI 뿐이다.
3. 집 server·web·cloudflared 가 하나도 돌지 않는다.

```sh
bash infra/scripts/deploy.sh --status | grep -qx 'marker tunnel-armed: SET' \
  && bash infra/scripts/tunnel-connectors.sh --expect oci \
  && [ -z "$($hdc ps -q server web cloudflared)" ] \
  && echo "6.2 guards passed" \
  && $hdc start postgres \
  && docker exec "$($hdc ps -q postgres)" sh -c 'exec pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"' > ~/loft-cutover/loft-home-final.dump \
  && $hdc down && docker volume rm loft_postgres-data \
  && ssh example-host 'rm -fv /opt/loft/backups/cutover-*.dump.zst' \
  && rm -fv ~/loft-cutover/loft-home-2*.dump ~/loft-cutover/loft-home-2*.counts \
  && echo "6.2 done: home volume and cutover dumps removed; kept ~/loft-cutover/loft-home-final.dump"
```

- 확인: `6.2 guards passed` 다음 오류 없이 `6.2 done` 으로 끝나고, `docker volume ls -q | grep -x loft_postgres-data` 가 비어 있다. 그다음 TD-012 를 Paid 로 바꾼다.
- 실패하면: 관문이 실패했으면 **아무것도 지우지 않은 것**이다. 어느 관문인지 보고 집 스택이 운영인지부터 확인한다.

컷오버 덤프(`~/loft-cutover/loft-home-<UTC>.dump`·`.counts`, VM `/opt/loft/backups/cutover-*.dump.zst`)는 사용자 데이터 전체와 **세션 id** 를 담고 있고 어떤 보관 규칙에도 걸리지 않는다. 매일 백업(`backup-db.sh`)은 `loft-*.dump.zst` 만 정리한다. 그래서 위 블록이 함께 지운다. 마지막 덤프 `~/loft-cutover/loft-home-final.dump`(레포 밖, 0700)만 남는다. 버킷에 매일 백업이 14개(= 14일) 쌓이면 그것도 지운다(`rm ~/loft-cutover/loft-home-final.dump`, TD-012).

6.3 VM 의 매일 백업 타이머가 켜져 있고, 첫 백업을 손으로 돌린다.

```sh
ssh example-host 'systemctl list-timers loft-db-backup.timer --no-pager; sudo systemctl start loft-db-backup.service; journalctl -u loft-db-backup -n 5 --no-pager -o cat'
```

- 확인(또는 `bash infra/scripts/deploy.sh --status` 의 `== backup`): `NEXT` 가 다음 18:30 UTC 근처이고, 로그 끝에 `uploaded oci://example-backups@example-namespace/postgres/loft-<UTC>.dump.zst` 가 나온다.
- 실패하면: `docs/runbooks/db-backup-restore.md` 를 보고, 권한 문제(404)면 KI-015 를 본다.

6.4 평소 배포 경로가 장착된 상태에서 동작하는지 본다(멱등: 이미지가 이미 있어 배송하지 않는다). 2026-11-05 컷오버에서는 이 단계를 `bash infra/scripts/deploy.sh --status` 로 바꿨다(Ruling R16, 실행 기록 참고): `main` 의 HEAD 를 내보내지 않으려고. 평소 배포 경로는 M7 뒤 첫 일반 배포가 확인한다(로드맵 M3 진입 항목, `docs/TECH_DEBT.md` TD-013).

```sh
corepack pnpm run deploy
```

- 확인: 경고 없이 `--profile tunnel` 로 올라가고, 공개 스모크가 통과하며, `done -> https://loft.jeeklee.com` 으로 끝난다.

6.5 `bash infra/scripts/cutover-db.sh plan` 이 `armed: wipe-vm/run will refuse` 를 보이는지 확인한다. 이제부터 VM DB 가 운영 DB 다.

## 롤백

이 절은 **호스트**를 되돌린다(OCI → 집). 같은 VM 에서 **코드**만 이전 버전으로 되돌릴 때는 `bash infra/scripts/deploy.sh --rollback <sha>` 를 쓴다(R9, 최근 3 SHA, `--status` 가 목록을 보여 준다). 마커와 DB 는 그대로다. **V25 적용 후 pre-M20b 코드로 돌아갈 때는 서버를 멈추고 배포 전 백업을 복원한 다음 이전 이미지를 시작한다(ADR-0029, [복원 절차](db-backup-restore.md)). 복원한 V24 DB에 새 서버를 먼저 띄우지 않는다.** **M22(V26–V29) 적용 후 pre-M22 코드로 돌아갈 때는 서버를 멈추고 친구 공연·쪽지 알림 행과 쪽지 신고를 정리 SQL 로 치운 다음 이전 이미지를 시작한다(ADR-0030, ADR-0031, [M22 코드 롤백](db-backup-restore.md#m22-코드-롤백-v26v29-적용-후-pre-m22-이미지-adr-0030adr-0031)). 백업 복원은 DB 가 깨졌을 때만 쓴다.** 최신 compose에서 출시 플래그 env를 빼도 229fdb70의 해당 기본값은 모두 true다. 스모크는 voice/perform만 검사하고 pre-M6 perform 항목이 없을 때만 해당 검사를 생략한다.


### A. 컷오버 중 (5단계 전에 실패)

집 DB 는 1단계 이후 바뀌지 않았다. VM 에 쓰인 것은 버린다.

**OCI 커넥터가 0 이 아니거나 VM 의 server·web·cloudflared 가 멈췄는지 확인하지 못하면 집 서버를 켜지 않는다.** 둘 다 살면 커넥터 둘이 서로 다른 DB 앞에 선다(KI-023). 아래 블록은 한 줄이라도 실패하면(ssh 실패 포함) 그 뒤를 실행하지 않는다. 그러니 한 덩어리로 붙여 넣는다.

```sh
ssh example-host "rm -f /opt/loft/state/tunnel-armed && $vdc --profile tunnel rm -sf cloudflared && $vdc stop server web" \
  && ssh example-host "$oci_quiet" \
  && bash infra/scripts/tunnel-connectors.sh --expect no-oci --wait 60 \
  && $hdc start server web && $hdc ps && bash infra/scripts/smoke.sh \
  && $hdc start cloudflared && bash infra/scripts/tunnel-connectors.sh --expect home --wait 60 \
  && bash infra/scripts/smoke.sh https://loft.jeeklee.com \
  && echo "rollback-A-done $(date -Is)" | tee -a "$log"
```

- 확인: `OCI server/web/cloudflared stopped`, `OK (expected no-oci)`, 로컬·공개 스모크 통과, `rollback-A-done`.
- 실패하면: 집 쪽은 처음 실패한 줄 앞까지만 바뀌었다. VM 에 ssh 가 닿지 않아 첫 두 줄이 실패하면 집을 켜지 않고 사이트를 내려 둔 채(502/1033) 사용자에게 알린다. VM 을 OCI 콘솔에서 멈추는 것은 같은 VM 의 선행 프로젝트 도 멈추므로 사용자가 정한다.

3단계 뒤에 실패했다면 그 사이 OCI 로 간 요청의 쓰기(새 세션 등)는 버려진다. 집 cloudflared 가 4단계에서 멈췄으면 `start cloudflared` 가 다시 켠다. 멈추지 않았으면 이미 떠 있다.

`start` 를 쓰고 `up -d` 를 쓰지 않는다. `up` 은 지금의 compose 파일·env(`LOFT_IMAGE_TAG` 없음 → `loft-server:local`)로 컨테이너를 다시 만들려 한다. `start` 는 멈춘 컨테이너를 그 이미지 그대로 켠다.

### B. 컷오버 뒤 7일 안

OCI 에서 쓰인 데이터(새 가입, 세션, 이후 마일스톤의 큐 등)를 집으로 가져갈지 정한다. 아래는 가져가는 경우이고, 가져가지 않으면 B.3 을 건너뛴다.

B.1 OCI 커넥터와 서버를 멈춘다(중단 시작, 사이트는 1033).

```sh
echo "rollback-start $(date -Is)" | tee -a "$log"
ssh example-host "rm -f /opt/loft/state/tunnel-armed && $vdc --profile tunnel stop cloudflared && $vdc stop server web" \
  && ssh example-host "$oci_quiet" \
  && bash infra/scripts/tunnel-connectors.sh --expect none --wait 60
```

- 확인: `OCI server/web/cloudflared stopped`, `OK (expected none)`.
- 실패하면: 롤백 A 와 같다. 확인하지 못하면 집을 켜지 않는다.

마커를 먼저 지운다. 그래야 그 뒤의 배포가 cloudflared 를 다시 켜지 않는다(R2). 마커가 없으면 배포가 떠 있는 cloudflared 를 지운다.

B.2 집 postgres 를 켠다(server 는 아직).

```sh
$hdc start postgres && $hdc ps postgres
```

B.3 OCI DB 를 집으로 옮긴다.

```sh
ts=$(date -u +%Y%m%dT%H%M%SZ)
ssh example-host 'docker exec "$(docker ps -q --filter label=com.docker.compose.project=loft --filter label=com.docker.compose.service=postgres)" sh -c "exec pg_dump -Fc -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\""' > ~/loft-cutover/loft-oci-$ts.dump
docker exec -i "$($hdc ps -q postgres)" pg_restore --list < ~/loft-cutover/loft-oci-$ts.dump | grep -c . 
docker exec -i "$($hdc ps -q postgres)" sh -c 'exec pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner --no-acl --single-transaction --exit-on-error' < ~/loft-cutover/loft-oci-$ts.dump
bash infra/scripts/cutover-db.sh compare
```

- 확인: `compare: all N entries match`. 집과 VM 의 행 수·시퀀스·Flyway 가 같다.
- 실패하면: `--single-transaction` 이라 집 DB 는 복원 전 그대로다. 원인을 고치거나, OCI 데이터를 포기하고 B.4 로 간다(집 DB = 컷오버 시점).
- 주의(Flyway): OCI 에서 집 이미지보다 새 마이그레이션이 돌았다면, 집 서버(옛 이미지)는 모르는 마이그레이션 때문에 Flyway 검증에서 멈춘다. 그때는 집에서 같은 커밋으로 이미지를 다시 만들어야 한다(`export LOFT_IMAGE_TAG=<VM 의 sha>; $hdc build server web && $hdc up -d --no-deps server web`, `up` 에도 같은 `LOFT_IMAGE_TAG` 가 있어야 한다). 그렇지 않으면 OCI 데이터를 포기한다.

B.4 집 스택을 켠다. cloudflared 는 마지막이다.

```sh
ssh example-host "$oci_quiet" \
  && bash infra/scripts/tunnel-connectors.sh --expect no-oci \
  && $hdc start server web && $hdc ps && bash infra/scripts/smoke.sh \
  && $hdc start cloudflared && bash infra/scripts/tunnel-connectors.sh --expect home --wait 60 \
  && bash infra/scripts/smoke.sh https://loft.jeeklee.com && echo "rollback-done $(date -Is)" | tee -a "$log"
```

B.5 VM 스택은 터널 없이 남는다. 다음 `corepack pnpm run deploy` 도 VM 으로 가지만(마커가 없어 공개되지 않음) 집 스택은 고치지 않는다. 롤백 상태에서 새 코드를 내보내려면 다시 컷오버하거나, 이 런북 이전의 집 배포 방법(`$hdc up -d --build`, `LOFT_IMAGE_TAG` 에 SHA)을 손으로 쓴다. 롤백했으면 다음을 한다:

- 원인을 `docs/KNOWN_ISSUES.md` 에 적는다.
- `docs/TECH_DEBT.md` 의 **TD-012 를 취소한다**(날짜를 지우고 "롤백 B, 집이 운영"이라고 적는다). 6.2 의 관문도 지우기를 막는다.
- 백업이 바뀐다:
  - VM 의 `loft-db-backup.timer` 는 이제 멈춘(낡은) VM DB 를 계속 올린다.
  - 집 DB 에는 자동 백업이 **없다**.
  - 다시 컷오버할 때까지 하루 한 번 이상 손으로 덤프한다: `docker exec "$($hdc ps -q postgres)" sh -c 'exec pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"' > ~/loft-cutover/loft-home-$(date -u +%Y%m%dT%H%M%SZ).dump`.
  - 원하면 VM 타이머를 끈다: `ssh example-host 'sudo systemctl disable --now loft-db-backup.timer'`. 다음 배포가 다시 켠다.

### C. 7일 뒤 (집 볼륨을 지운 뒤)

집에는 DB 가 없다. 되돌릴 곳은 버킷의 최신 덤프(`postgres/loft-<UTC>.dump.zst`, 14일 보관)이다.

- VM 에서 같은 VM 으로 되살리기(사고 복구): `docs/runbooks/db-backup-restore.md` 의 "운영 DB 로 되살리기".
- 다른 곳으로 옮기기:
  1. 이 호스트의 사용자 OCI CLI 로 객체를 받는다: `oci os object get -ns example-namespace -bn example-backups --name postgres/loft-<UTC>.dump.zst --file ~/loft-cutover/restore.dump.zst`.
  2. 새 스택의 postgres(같은 계정)만 띄운다.
  3. `zstd -dc ~/loft-cutover/restore.dump.zst | docker exec -i <postgres> sh -c 'exec pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --no-owner --no-acl --single-transaction --exit-on-error'`.
  4. 서버를 띄운다.
  5. 터널 커넥터를 옮긴다. 이 런북의 3–5단계 순서를 그대로 따른다: 옛 커넥터가 있는 동안 새 서버만 쓰기를 받게 한다.
- 마지막 백업 이후의 쓰기(최대 하루)는 잃는다.

## 실행 기록

### 2026-11-05 KST (2026-11-04 UTC): 집 → OCI, 성공

오케스트레이터가 `main` `fb15a61` 의 이 런북대로 실행했다. 중단 시간 **83초**(`step1` → `step5-pass`).

| 단계 | KST | UTC | 결과 |
|---|---|---|---|
| 0.1 | — | — | 메인 체크아웃 깨끗, `main` = `origin/main` = `fb15a61` |
| 0.2 | — | — | DB 계정 해시가 집 = `infra/.env.prod` |
| 0.3 | — | — | VM 시험 볼륨 삭제(미장착 확인 뒤) |
| 0.4 | — | — | 일회용 빌드 `0f283ca` 배포(아래), 미장착. `server`·`livekit`·`caddy` healthy, 스모크·`check-forwarded-headers` 통과, `TUNNEL NOT ARMED` |
| 0.5 | — | — | `--status`: 태그 `0f283ca`, `livekit-enabled: SET`, `tunnel-armed: absent`. Flyway 체크섬 같음 |
| 0.6 | — | — | 훈련: 5개 항목 모두 일치(덤프 15 KB, 1초) |
| 0.7 / 1 | 01:24:13 | 16:24:13 | 커넥터 집 1. 집 `server`·`web` 멈춤 → 공개 502 |
| 2 | 01:24:17 | 16:24:17 | `cutover-db.sh run`: 덤프 15,005 B(TOC 20) → VM 복원, sha256 일치, 5개 항목 일치 |
| 3 | 01:24:33 | 16:24:33 | OCI `server`·`web` healthy, 포워드 스모크 통과, 장착, OCI cloudflared healthy, 커넥터 집 1 + OCI 1 |
| 4 | 01:25:23 | 16:25:23 | 집 cloudflared 멈춤, 커넥터 OCI 1(origin `203.0.113.10`) |
| 5 | 01:25:36 | 16:25:36 | 공개 스모크 82/82 통과(`step5-pass`) |
| 6.1 | — | — | 집 `postgres` 도 멈춤(덤프가 끝났으므로) → 집 스택 네 컨테이너 모두 `unless-stopped exited`, 볼륨 `loft_postgres-data` 유지(2026-11-12 전에는 지우지 않는다, TD-012) |
| 6.3 | 01:26:35 | 16:26:35 | 타이머 active, 첫 수동 백업 `postgres/loft-20261104T162635Z.dump.zst` 업로드 |
| 6.4 | — | — | **`deploy.sh --status` 로 대체**(R16): `0f283ca` 실행 중, `tunnel-armed: SET`, `livekit-enabled: SET` |
| 6.5 | — | — | `cutover-db.sh` 가 거절한다(장착됨) |

옮긴 데이터(집 = VM, 행 수만): `loft.users` 2, `loft.spring_session` 3, `loft.spring_session_attributes` 3, `loft.flyway_schema_history` 6(V1–V5 + 스키마 행), 시퀀스·Flyway 체크섬 일치. 세션을 옮겼으므로 로그인은 유지됐다.

공개 스모크(`https://loft.jeeklee.com`, 82/82): 로그인 화면 200, 익명 `/api/me` 401 JSON `COM-401`, 세션 없는 `/ws` 401, 낯선 Origin `/ws` 403, 헬스 UP, `/assets/art/…` `no-cache` + ETag, 해시된 JS `immutable`, `/oauth2/authorization/google` 303 → `accounts.google.com`(`redirect_uri` 정확), 보안 헤더 한 벌.

LiveKit 외부 스모크(이 호스트에서, `livekit-smoke.sh`): 통과. 두 이름 모두 Let's Encrypt 인증서(notAfter 2027-02-02). UDP: 고른 쌍이 로컬 `udp4 host 203.0.113.10:500xx` ↔ 원격 `udp prflx`(`connectionType=udp`). UDP 를 막은 클라이언트: `connectionType=turn`, 원격 `udp relay`(`turn.loft.jeeklee.com:443` 의 TURN/TLS 경유).

선행 프로젝트 의 네 컨테이너는 그대로 `Up 2 days`.

**빌드 태그 `0f283ca` 와 그 이유(Ruling R16).** 컷오버 때 `main` 의 HEAD(`fb15a61`)에는 M3/M4 의 아직 숨기지 않은 UI 가 들어 있었다. 플래너는 "이사 중에는 제품을 바꾸지 않는다"를 골랐다. 그래서 집에서 돌던 제품 `c7f5340` 에 머지된 인프라(`fb15a61` 의 `infra/`)만 얹은 일회용 이미지를 0.4 에서 배포했다. 만든 방법:

1. 메인 체크아웃 밖 로컬 브랜치 `m7-cutover-build` = `c7f5340`, 그 위에 `git checkout fb15a61 -- infra` 를 한 커밋으로(push 하지 않음). 그 커밋의 짧은 SHA 가 `0f283ca` 다.
2. 그 worktree 에서 `LOFT_DEPLOY_ALLOW_WORKTREE=1 LOFT_DEPLOY_ENV_FILE=<메인 체크아웃>/infra/.env.prod bash infra/scripts/deploy.sh`(미장착 상태에서만 허용되는 시험 모드). 이미지 태그 = `0f283ca`.
3. 장착한 뒤에는 이 모드가 거절하므로 다시 쓸 수 없다. 그래서 6.4(일반 배포)는 `--status` 로 바꿨다. VM 의 `deployed-tags` 는 `main` 에 없는 SHA 로 시작하고, M7 뒤 첫 일반 배포(플래너의 배포 잠금 아래)가 `main` 의 HEAD 로 바꾼다.

남긴 것(6.2 에서 지운다): 집 `~/loft-cutover/loft-home-20261104T162418Z.dump`(`.counts`), VM `/opt/loft/backups/cutover-20261104T162418Z.dump.zst`.
