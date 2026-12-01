# 런북: DB 백업과 복원

운영 DB(OCI VM `example-host` 의 compose 프로젝트 `loft`, `postgres:17`, 볼륨 `loft_postgres-data`)를 매일 Object Storage 에 백업하고, 필요할 때 되살린다. 근거: M7 O2, Ruling R7(인스턴스 주체, 키 없음).

## 구성

| 무엇 | 어디 |
|---|---|
| 백업 스크립트 | `infra/scripts/backup-db.sh` → VM `/opt/loft/scripts/backup-db.sh` |
| 복원 스크립트 | `infra/scripts/restore-db.sh` → VM `/opt/loft/scripts/restore-db.sh` |
| systemd | `infra/systemd/loft-db-backup.{service,timer}` → VM `/etc/systemd/system/` |
| 버킷 | `example-backups`(compartment `prod`, 비공개, 14일 뒤 삭제 수명 규칙), 네임스페이스 `example-namespace`, 리전 `ap-chuncheon-1` |
| 객체 이름 | `postgres/loft-<UTC 시각 YYYYMMDDTHHMMSSZ>.dump.zst` (`pg_dump -Fc` 를 zstd 로 압축) |
| 빼는 것 | `loft.spring_session*` 의 **행**(테이블 구조는 남는다). 세션 id 가 곧 쿠키라서 |
| 로컬 사본 | VM `/opt/loft/backups/`(0700)에 최신 덤프 하나만(0600) |
| 인증 | 인스턴스 주체. 동적 그룹 `example-instance-group`(이 VM 의 OCID), 정책 `example-instance-group-backups`(그 버킷의 객체 CREATE·INSPECT·READ 만) |
| OCI CLI | `ghcr.io/oracle/oci-cli:20261021@sha256:36e5…074c`(태그 + digest 고정, arm64 포함) |

`deploy.sh` 가 배포할 때마다 스크립트와 유닛을 VM 에 보내고, 유닛이 바뀌었으면 설치하고 타이머를 켠다(`enable --now`). 따로 설치할 것은 없다.

## 매일 백업

- `loft-db-backup.timer`: 매일 `18:30 UTC`(한국 03:30) + 최대 30분 무작위 지연, `Persistent=true`(VM 이 꺼져 있었으면 켜진 뒤 따라잡는다).
- 상태 한눈에: `bash infra/scripts/deploy.sh --status`(이 호스트에서, 읽기 전용). 실패 알림은 없다(TD-009).
- `loft-db-backup.service`(oneshot, `ubuntu` + `docker` 그룹)가 `backup-db.sh` 를 돌린다:
  1. `loft` 프로젝트의 postgres 컨테이너에서 `docker exec … pg_dump -Fc --exclude-table-data='loft.spring_session*'`(컨테이너 안의 `POSTGRES_USER`/`POSTGRES_DB`, 비밀번호 불필요) → `zstd -10` → 숨은 `.partial` 파일.
  2. 정식 이름으로 바꾸기 전에 확인한다: `pg_dump` 가 0 으로 끝났는지(`pipefail`, 덤프가 끝까지 쓰였다는 근거는 이것이다), `zstd -t`(압축 무결성), `pg_restore --list` 가 목차를 읽는지(항목 수 > 0). 목차는 덤프 앞쪽에 있으므로 `--list` 는 데이터 부분까지 검사하지 않는다. 실제로 되살아나는지는 복원 훈련이 확인한다. 실패하면 `.partial` 은 지워지고, 중간에 죽어 남은 `.loft-*.partial` 은 다음 실행이 처음에 지운다.
  3. 더 오래된 로컬 덤프를 지운다.
  4. 한 번의 PUT 으로 올린다(`--no-multipart --no-overwrite`, 읽기 전용 마운트). 정책에 multipart 권한이 없어서 stdin 업로드(multipart)는 404 `BucketNotFound` 로 거절된다.
  5. `os object head` 로 올라간 크기가 로컬과 같은지 확인한다.
- 어느 단계든 실패하면 0 이 아닌 값으로 끝나고 유닛이 `failed` 가 된다.
- **세션은 백업하지 않는다**(M7 최종 리뷰 m1). Spring Session JDBC 에서 세션 id 는 곧 `LOFT_SESSION` 쿠키 값이라, 세션 행이 든 덤프는 14일 동안 로그인한 모든 사용자(관리자 포함)로 들어갈 수 있는 열쇠가 된다. 테이블 구조는 남으므로 Flyway 와 서버는 그대로 뜬다. **덤프로 되살리면 모두 다시 로그인한다.** 컷오버 덤프(`cutover-db.sh`)는 따로 만들고 세션을 옮긴다.
  - VM 반영: 이 변경은 M7 뒤 **첫 일반 배포**가 `/opt/loft/scripts/backup-db.sh` 를 바꿀 때 들어간다(`docs/TECH_DEBT.md` TD-013). 그 전 덤프(2026-11-05 컷오버 무렵 것 포함)에는 세션 행이 있고, 버킷 수명 규칙(14일)으로 사라진다.

확인:

```sh
ssh example-host 'systemctl list-timers loft-db-backup.timer --no-pager'
ssh example-host 'systemctl status loft-db-backup.service --no-pager; journalctl -u loft-db-backup -n 20 --no-pager -o cat'
oci os object list -ns example-namespace -bn example-backups --prefix postgres/ --query 'data[].{n:name,s:size}' --output table
```

지금 바로 백업: `ssh example-host 'sudo systemctl start loft-db-backup.service'`. 올리지 않고 로컬 덤프만: `ssh example-host 'LOFT_BACKUP_SKIP_UPLOAD=1 bash /opt/loft/scripts/backup-db.sh'`.

## 복원

```sh
/opt/loft/scripts/restore-db.sh [--object postgres/loft-….dump.zst | --file PATH] [--target throwaway|loft] [--keep] [--compare]
```

- 원본: 기본은 버킷에서 이름순(=시각순) 가장 최신 `postgres/loft-*`. `--object` 로 특정 객체, `--file` 로 VM 의 로컬 덤프.
- 대상:
  - `throwaway`(기본): 네트워크 없고 포트 없는 새 `postgres:17` 컨테이너 `loft-restore-<시각>`. 끝나면 지운다(`--keep` 이면 남기고 지우는 명령을 출력).
  - `loft`: 운영 `loft` postgres. **서버 컨테이너가 떠 있으면 거절한다.** `pg_restore --clean --if-exists --no-owner --no-acl --single-transaction --exit-on-error` 로 한 트랜잭션에 덮어쓴다.
- 끝에 모든 테이블의 행 수(`count(*)`)를 출력한다. `--compare` 는 같은 수를 운영 DB 에서도 세어 다르면 실패한다(throwaway 대상에서만). `loft.spring_session*` 은 비교하지 않는다(매일 백업에 세션 행이 없다).
- 내려받은 파일은 `/opt/loft/backups/restore/`(0700)에 두었다가 끝나면 지운다.

### 운영 DB 로 되살리기 (동일 버전 사고 복구, 컷오버)

이 블록은 백업과 서버가 동일 버전일 때만 사용한다. V25 경계를 되돌릴 때는 아래 전용 롤백 절차를 사용한다.

```sh
ssh example-host
dc="docker compose -p loft -f /opt/loft/compose.prod.yml --env-file /opt/loft/.env.prod"
$dc stop server                                  # 쓰기를 멈춘다(복원 스크립트가 확인한다)
bash /opt/loft/scripts/restore-db.sh --target loft [--object postgres/loft-….dump.zst]
$dc start server                                 # 동일 버전만! V25 롤백은 이 줄 금지: 아래 절차로 이전 이미지를 먼저 배포한다.
$dc ps                                           # 서버 healthy 확인
```

매일 백업에는 세션이 없으므로 되살린 뒤에는 모든 사용자가 다시 로그인한다(데이터는 그대로).

빈 볼륨에서 시작하려면(컷오버처럼 다른 DB 를 옮겨 올 때) `stop server` 다음 `$dc rm -sf postgres && docker volume rm loft_postgres-data && $dc up -d --no-build postgres` 로 새 DB 를 띄운 뒤 복원한다. 서버를 먼저 띄우면 Flyway 가 테이블을 만들어 둔다(그래도 `--clean` 이 덮어쓴다).

## 복원 훈련 (2026-11-04, M7 O2)

터널 없이 VM 에 테스트 스택을 띄운 상태에서(운영 데이터 아님) 한 번 끝까지 돌렸다.

1. `deploy.sh` 로 VM 에 배포(커밋 `b36b736`, 터널 미장착). Flyway 테이블에 더해 훈련용 테이블 `loft.o2_drill_seed` 에 3행을 넣었다.
2. 백업: `sudo systemctl start loft-db-backup.service` →
   ```
   backup-db: /opt/loft/backups/loft-20261104T142704Z.dump.zst (5563 bytes, 27 TOC entries)
   backup-db: uploaded oci://example-backups@example-namespace/postgres/loft-20261104T142704Z.dump.zst
   ```
3. 복원 + 비교: `bash /opt/loft/scripts/restore-db.sh --compare` →
   ```
   restore-db: newest object: postgres/loft-20261104T142704Z.dump.zst
   restore-db: downloaded postgres/loft-20261104T142704Z.dump.zst (5563 bytes)
   restore-db: restoring into throwaway container loft-restore-20261104T142730Z
   restore-db: restore finished
   restore-db: row counts in the restored database:
     loft.flyway_schema_history 6
     loft.o2_drill_seed 3
     loft.spring_session 4
     loft.spring_session_attributes 4
     loft.users 0
   restore-db: compare: all 5 tables match the live database
   ```
   임시 컨테이너와 내려받은 파일은 남지 않았다.
   (이 훈련은 세션을 빼기 전이다. 지금의 백업으로 돌리면 `loft.spring_session`·`loft.spring_session_attributes` 가 0 이고, `compare` 는 이 둘을 건너뛰어 `all 3 tables match` 처럼 나온다.)
4. 운영 대상 경로: 서버가 떠 있을 때 `--target loft` 는 거절(`the loft server is running; stop it first`). `stop server` → `--target loft --file …` → 같은 행 수 → `start server` → healthy, `/actuator/health` UP.
5. 훈련용 테이블은 지웠다.

훈련에서 배운 것: stdin(multipart) 업로드는 정책상 거절된다(위 4단계). 처음 정책을 만든 뒤 몇 분은 인스턴스 주체 요청이 404 일 수 있다(IAM 전파).

2026-11-05(M7 최종 수정): 세션을 뺀 `pg_dump` 플래그를 이 호스트의 임시 `postgres:17`(V1–V5 마이그레이션 + 사용자 2, 세션 3·속성 3)에 돌려 되살리면 `users 2`, `spring_session 0`, `spring_session_attributes 0` 이고 두 테이블과 인덱스는 남았다. `restore-db.sh --file … --compare` 는 세션 테이블을 건너뛰고 통과했다.

다음 훈련: 분기마다, 또는 스키마가 크게 바뀐 뒤 `restore-db.sh --compare` 를 한 번 돌리고 결과를 여기에 덧붙인다.

## 되돌리기 (VM 쪽 제거)

백업만 끄기:

```sh
ssh example-host 'sudo systemctl disable --now loft-db-backup.timer \
  && sudo rm -f /etc/systemd/system/loft-db-backup.service /etc/systemd/system/loft-db-backup.timer \
  && sudo systemctl daemon-reload && sudo systemctl reset-failed loft-db-backup.service 2>/dev/null; true'
```

다음 `deploy.sh` 는 유닛을 다시 설치하고 켠다. 영구히 끄려면 `deploy.sh` 의 타이머 단계도 지운다.

Loft 를 VM 에서 통째로 지우기(선행 프로젝트 는 건드리지 않는다, **DB 볼륨이 사라진다** — 먼저 백업이 버킷에 있는지 확인):

```sh
ssh example-host 'set -e
  env -u COMPOSE_PROFILES docker compose -p loft -f /opt/loft/compose.prod.yml --env-file /opt/loft/.env.prod \
    --profile tunnel --profile livekit down -v --remove-orphans
  docker image ls --format "{{.Repository}}:{{.Tag}}" | grep -E "^loft-(server|web):" | xargs -r docker image rm
  sudo rm -rf /opt/loft'
```

버킷의 덤프는 수명 규칙이 14일 뒤 지운다(VM 은 지울 권한이 없다).

## 참고

- 버킷에서 객체를 지울 권한은 VM 에 없다(수명 규칙이 14일 뒤 지운다). 2026-11-04 훈련 중 넣은 시험 객체 `postgres/o2-probe-loft-20261104T142639Z.dump.zst` 도 그렇게 사라진다. `restore-db.sh` 는 `postgres/loft-` 접두사만 보므로 영향이 없다.
- 같은 VM 의 다른 프로세스(선행 프로젝트)도 같은 인스턴스 주체를 쓴다(R7 의 알려진 대가).

## M20b V25 파괴적 마이그레이션 복구 (ADR-0029)

배포 전 백업을 반드시 생성하고 검증한 뒤 객체 이름을 배포 기록에 남긴다. V25는 옛 작업실 결과 테이블을 인덱스·제약과 함께 삭제한다. V24가 복사한 30일 이내 미확인 결과는 알림함에 남지만 오래되거나 확인된 옛 행은 사라진다.

배포 전 VM에서 `sudo systemctl start loft-db-backup.service`를 실행하고 `journalctl -u loft-db-backup -n 10 --no-pager -o cat`의 성공한 `uploaded …` 객체 이름을 기록한다. 그 이름을 명시한 `bash /opt/loft/scripts/restore-db.sh --object <기록한 객체 이름> --compare`가 성공해야 한다. 검증된 배포 전 객체 이름과 이전 배포 SHA를 배포 기록에 함께 보관한다. 최신 객체를 자동 선택하지 않는다.

V25 이전으로 롤백할 때는 **배포 호스트의 메인 체크아웃**에서 다음 블록을 실행한다. 프롬프트에는 배포 기록의 검증된 배포 전 객체 이름과 이전 SHA를 입력한다. 복원 뒤 `deploy.sh --rollback`이 이전 이미지로 컨테이너를 생성·시작하므로 별도 `start server`는 실행하지 않는다.

```bash
(
  set -euo pipefail
  read -r -p 'Verified pre-deploy object (postgres/loft-…dump.zst): ' pre_deploy_object
  read -r -p 'Previous deployed SHA: ' previous_sha
  [[ "$pre_deploy_object" =~ ^postgres/loft-[A-Za-z0-9._-]+[.]dump[.]zst$ ]]
  [[ "$previous_sha" =~ ^[0-9a-f]{7,40}$ ]]
  ssh example-host 'env -u COMPOSE_PROFILES docker compose -p loft -f /opt/loft/compose.prod.yml --env-file /opt/loft/.env.prod stop server'
  ssh example-host "bash /opt/loft/scripts/restore-db.sh --target loft --object '$pre_deploy_object'"
  bash infra/scripts/deploy.sh --rollback "$previous_sha"
)
```

순서는 서버 중지 → 기록한 배포 전 백업 복원 → 배포 호스트에서 이전 이미지 롤백 → 그 이전 이미지만 시작이다. 복원한 V24 DB에 현재 M20b 컨테이너를 먼저 시작하면 V25가 다시 적용되어 복원한 테이블이 삭제된다. 이미지 태그만 되돌리는 롤백으로는 복구할 수 없다.

## M22 코드 롤백 (V26–V29 적용 후 pre-M22 이미지, ADR-0030·ADR-0031)

pre-M22 이미지(M21 이하)는 V26–V29 가 만든 새 표·열·인덱스(`notification_preference`, 쪽지 표, `reports` 의 쪽지 스냅샷 열, 새 부분 인덱스)를 문제 삼지 않는다. `ddl-auto: validate` 는 남는 표·열을 검사하지 않고, Flyway 는 기본값(`ignoreMigrationPatterns=*:future`)으로 이미 적용된 미래 버전을 무시한다. 문제는 **행**이다. 옛 코드는 아래 값을 enum 으로 읽지 못해 500 을 낸다.

| 행 | 언제부터 생기나 | 옛 이미지에서 |
|---|---|---|
| `loft.notification` 의 `kind='FRIEND_PERFORM_STARTED'` | M22 배포 즉시(운영은 perform 이 켜져 있다) | 그 받는 사람의 `GET /api/me/notifications` 500, 알림 push 조용히 실패 |
| `loft.notification` 의 `kind='MESSAGE_RECEIVED'` | 쪽지 LAUNCH(`LOFT_FEATURES_MESSAGES=true`) 뒤 | 같음 |
| `loft.reports` 의 `subject_kind='MESSAGE'` | 쪽지 LAUNCH 뒤 | 관리자 신고 목록 500 |

**쓸 경로: 정리 SQL(기본).** 서버를 멈추고 아래 SQL 을 한 트랜잭션으로 실행한 뒤 이전 이미지로 롤백한다. 친구 공연 알림은 공연이 끝나면 의미가 없고, 쪽지 알림 행은 다시 앞으로 배포했을 때 대화 목록의 안 읽음 수(`conversation_participant`)가 그대로 남아 있으므로 지워도 쪽지는 잃지 않는다. 쪽지 신고는 증거라서 지우지 않고 옆 표로 옮겨 둔다. **배포 전 백업 복원(ADR-0029 경로, 위 절)은 배포 뒤 쓰인 모든 것(가입, 큐, 쪽지…)을 버리므로 DB 자체가 깨졌을 때만 쓴다.** 이미지 태그만 되돌리고 행을 그대로 두지 않는다: 옛 이미지가 그 사용자들의 알림함을 500 으로 만든다.

순서는 서버 중지 → 정리 SQL → `deploy.sh --rollback`(이전 이미지로 컨테이너를 만들고 시작한다) 이다. 서버를 먼저 멈춰야 정리와 롤백 사이에 새 공연 알림이 생기지 않는다. **배포 호스트의 메인 체크아웃**에서 실행한다.

```bash
(
  set -euo pipefail
  read -r -p 'Pre-M22 SHA to roll back to: ' previous_sha
  [[ "$previous_sha" =~ ^[0-9a-f]{7,40}$ ]]
  pdc='env -u COMPOSE_PROFILES docker compose -p loft -f /opt/loft/compose.prod.yml --env-file /opt/loft/.env.prod'
  ssh example-host "$pdc stop server"
  ssh example-host "$pdc exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\"'" <<'SQL'
begin;
create table if not exists loft.m22_rollback_message_reports as select * from loft.reports where false;
insert into loft.m22_rollback_message_reports select * from loft.reports where subject_kind = 'MESSAGE';
delete from loft.reports where subject_kind = 'MESSAGE';
delete from loft.notification where kind in ('FRIEND_PERFORM_STARTED', 'MESSAGE_RECEIVED');
select kind, count(*) from loft.notification group by kind order by kind;
select count(*) as message_reports_left from loft.reports where subject_kind = 'MESSAGE';
commit;
SQL
  bash infra/scripts/deploy.sh --rollback "$previous_sha"
)
```

- 확인: 출력의 `kind` 가 `STUDIO_APPROVED`·`STUDIO_REJECTED`·`STUDIO_REVOKED`·`FRIEND_REQUEST_RECEIVED`·`FRIEND_REQUEST_ACCEPTED` 뿐이고 `message_reports_left` 가 0, `deploy.sh` 가 스모크를 통과한다.
- 실패하면: SQL 이 실패하면 트랜잭션이 통째로 되돌려지고 `set -e` 가 롤백 전에 멈춘다. 서버는 멈춘 채다. 원인을 고친 뒤 블록을 다시 실행한다(`create table if not exists` 라 멱등, 이미 옮긴 신고는 원래 표에 없으므로 두 번 옮기지 않는다). 지금 이미지로 다시 켜려면 `ssh example-host "$pdc start server"`.

다시 M22 이상으로 배포할 때(Flyway 는 할 일이 없다) 서버가 뜬 뒤 옮겨 둔 쪽지 신고를 되돌린다.

```sql
begin;
insert into loft.reports select * from loft.m22_rollback_message_reports on conflict (id) do nothing;
drop table loft.m22_rollback_message_reports;
commit;
```

V25 이전(pre-M20b)까지 내려가는 롤백은 이 절이 아니라 위의 "M20b V25 파괴적 마이그레이션 복구" 를 따른다(백업 복원이 이 행들도 함께 없앤다).
