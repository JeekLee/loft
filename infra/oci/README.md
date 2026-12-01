# infra/oci

M7(운영을 집 서버에서 OCI 로 이전)의 OCI 기반 작업. 무엇이 있고, 왜 있고, 어떻게 다시 만들고 되돌리는지. 테넌시 `example-tenancy`, 리전 `ap-chuncheon-1`(홈 리전), 네임스페이스 `example-namespace`. 근거: 설계 §10.4·§10.5, ADR-0005·0008, M7 규정 R3·R4·R5·R7.

`example-host` 에는 **선행 프로젝트 운영**(compose 프로젝트 `predecessor-prod`, `/opt/predecessor`, 러너 `actions.runner.predecessor.example-host`)이 같이 돈다. 공유 자원(NSG, 호스트 방화벽, 공인 IP)은 **더하기만** 한다. 선행 프로젝트 것은 멈추거나 바꾸지 않는다.

## 있는 것

| 항목 | 이름 | 위치 | 스크립트 |
|---|---|---|---|
| 고정 공인 IP | `example-reserved-ip` = **203.0.113.10** | `prod`, `example-host` 주 VNIC 의 주 사설 IP(192.0.2.11) | `public-ip.sh` |
| NSG 인그레스 5개 | `loft: …` 설명 | `example-nsg`(`shared`) | `nsg.sh` |
| 호스트 방화벽 5줄 | `-m comment "loft: …"` | `example-host` iptables `INPUT` + `/etc/iptables/rules.v4` | `host-firewall.sh` |
| 업로드 버킷 | `example-uploads` | `prod`, 비공개(`NoPublicAccess`), Standard, 버전 관리 끔. VM 만 정책 `example-instance-group-uploads` 로 접근(M5 P3) | `buckets.sh` |
| 백업 버킷 | `example-backups` | `prod`, 비공개, Standard, 버전 관리 끔, 수명 주기: 14일 지난 객체 삭제 + 1일 지난 멀티파트 중단 | `buckets.sh` |
| 수명 주기 서비스 정책 | `example-lifecycle-policy` | `prod` | `buckets.sh` |
| 동적 그룹 | `example-instance-group` (`instance.id = '<example-host>'`) | Default 아이덴티티 도메인 | `identity.sh` |
| VM 백업 정책 | `example-instance-group-backups` | `prod` | `identity.sh` |
| VM 업로드 정책 | `example-instance-group-uploads`(M5 P3, 2026-11-04 22:26Z 생성) | `prod` | `identity.sh` |
| IMDSv2 만 | `example-host` 인스턴스 옵션 `areLegacyImdsEndpointsDisabled=true`(레거시 `/opc/v1/` 끔). 헤더 없는 v1 은 GET 하나짜리 SSRF 로 인스턴스 주체를 내준다(M7 최종 리뷰 I1, TD-008). 재부팅 없음. 선행 프로젝트 와 같은 VM 이라 사용자 승인 뒤 `apply.sh --with-imds --yes`(또는 `imds.sh --yes`)로만 적용. **적용함(2026-11-05 08:55 KST, `imds.sh --yes`; v1 404·v2 200 확인)** | `prod` | `imds.sh` |

정책 문장:

```
Allow service objectstorage-ap-chuncheon-1 to manage object-family in compartment prod where target.bucket.name='example-backups'
Allow dynamic-group 'Default'/'example-instance-group' to manage objects in compartment prod where all {target.bucket.name='example-backups', any {request.permission='OBJECT_CREATE', request.permission='OBJECT_INSPECT', request.permission='OBJECT_READ'}}
# example-instance-group-uploads (M5 P3)
Allow dynamic-group 'Default'/'example-instance-group' to manage objects in compartment prod where all {target.bucket.name='example-uploads', any {request.permission='OBJECT_CREATE', request.permission='OBJECT_OVERWRITE', request.permission='OBJECT_READ', request.permission='OBJECT_INSPECT', request.permission='OBJECT_DELETE'}}
Allow dynamic-group 'Default'/'example-instance-group' to manage buckets in compartment prod where all {target.bucket.name='example-uploads', any {request.permission='PAR_MANAGE', request.permission='BUCKET_INSPECT'}}
```

VM(인스턴스 주체)은 `example-backups` 에 put·list·get·head 만 된다. 덮어쓰기(`OBJECT_OVERWRITE`)와 삭제는 안 된다: 백업 객체 이름은 매번 새로(타임스탬프) 짓고, 지우는 일은 수명 주기가 한다. 거절은 `404 BucketNotFound` 로 보인다(OCI 가 권한 없음을 숨긴다).

`example-uploads`(M5 P3): 서버(`upload-infra` 의 `OciObjectStore`, `loft.storage.kind=oci`)가 mp3·커버를 단일 PUT(멀티파트 권한 없음)으로 쓰고·덮어쓰고·지우며, 재생용으로 **객체 하나에 한정한 ObjectRead PAR**(이름 `loft-media-…`, 1시간, 목록 금지)을 만든다. 남은 시간이 15분 이상이면 메모리에서 재사용하고, 만료된 `loft-media-` PAR 은 시작 10분 뒤·이후 하루마다 지운다. 버킷 자체는 비공개 그대로다(PAR 을 가진 사람만 그 객체 하나를 읽는다). 최종 R42 의 `BUCKET_INSPECT` 는 같은 업로드 버킷에 대한 저렴한 HEAD 메타데이터 헬스 확인용이다. [OCI 권한 표](https://docs.oracle.com/en-us/iaas/Content/Identity/Reference/objectstoragepolicyreference.htm)의 `HeadBucket` → `BUCKET_INSPECT` 대응을 따른다. 새 버전을 배포하기 전에 `identity.sh` 로 정책을 반영하고 IAM 전파를 기다린다(이 코드 수정 자체는 운영 정책을 적용하지 않는다). `PAR_MANAGE` 는 접근 종류로 조건을 걸 수 없어서 VM 은 원리상 쓰기 PAR 도 만들 수 있다 — VM 은 이미 그 버킷에 쓸 수 있으므로 새 권한은 아니지만, 코드는 ObjectRead 만 만든다. PAR 응답(네임스페이스 호스트 `https://example-namespace.objectstorage.ap-chuncheon-1.oci.customer-oci.com`)은 GET·Range·preflight 모두 `Access-Control-Allow-Origin: *` 를 준다(P3 실측) — 웹은 `crossorigin="anonymous"` 로 직접 재생하고 CSP 는 그 출처만 연다. 서버 컨테이너(bridge 네트워크)에서도 인스턴스 주체가 된다(확인함).

## 열린 포트 (NSG = 호스트 방화벽, 출처 0.0.0.0/0)

LiveKit 공식 자체 호스팅 구성(R5): `livekit-server` + `caddyl4`, 둘 다 **host 네트워크**. 그래서 Docker 의 `FORWARD`/`DOCKER` 체인이 아니라 `INPUT` 이 중요하다.

| 포트 | 왜 |
|---|---|
| TCP 80 | Caddy: ACME HTTP-01 인증서 발급·갱신**만**. 평소에는 아무것도 듣지 않고(바깥에서 보면 `refused`) 리다이렉트도 없다. Caddy 가 발급·갱신하는 동안만 연다. **닫지 않는다**: 닫으면 약 60일 뒤 갱신이 실패하고, 인증서가 만료될 때까지(TLS 가 깨져 음성이 끊길 때까지) 아무도 모른다. 만료일은 `deploy.sh --status` 의 `notAfter`. NSG·iptables 설명의 "+ redirect" 는 옛 표현이다(공유 VM 이라 고치지 않았다) |
| TCP 443 | Caddy: SNI 로 나눠 두 이름 모두 TLS 를 끝낸다. `lk.loft.jeeklee.com` → 시그널링, `turn.loft.jeeklee.com` → LiveKit TURN(평문 + PROXY v2, UDP 가 막힌 사용자용, Ruling R15) |
| TCP 7881 | LiveKit ICE/TCP |
| UDP 3478 | LiveKit TURN/UDP |
| UDP 50000–50100 | LiveKit WebRTC 미디어. 음성 수십 명이면 충분한 가장 작은 범위(R4). 부족하면 NSG·방화벽·LiveKit 설정을 같이 넓힌다 |

기존 규칙(SSH 22 ← 집 서버 IP 하나: NSG 규칙 `SSH from home server`, 모든 이그레스)은 그대로다. 웹과 WebSocket 은 이 포트가 아니라 Cloudflare 터널로 나간다.

**IPv6 는 지금 꺼져 있어서 열려 있지 않을 뿐이다.** VNIC·서브넷에 IPv6 가 없고 NSG 에도 IPv6 규칙이 없다. 하지만 호스트 `ip6tables INPUT` 은 정책 ACCEPT 에 규칙이 없고, sshd·rpcbind 는 `[::]`, LiveKit 은 `*`(5349, 7881, 3478)에서 듣는다. `turn.deny_peer_cidrs` 도 IPv4 만 막는다. 그래서 **IPv6 를 켜기 전에** `ip6tables INPUT` 을 v4 와 같게 만들고(`/etc/iptables/rules.v6`, 위 영구화 규칙과 같은 방식) `livekit.yaml` 의 `deny_peer_cidrs` 에 `::/0` 을 더한다.

## 다시 돌리기

이 호스트(집 서버)에서, OCI CLI(`oci` 가 PATH 에 없으면 `~/bin/oci`) DEFAULT 프로필 + `ssh example-host`(sudo) 로 돈다. 모두 이름으로 OCID 를 찾고, 시크릿을 쓰지 않는다. `set -euo pipefail`, 할 일이 없으면 "already exists" 를 찍고 0 으로 끝난다.

```sh
bash infra/oci/status.sh                       # 읽기 전용: 모든 스크립트를 --dry-run 으로
bash infra/oci/apply.sh [--yes] [--with-imds]  # 전부 순서대로 (public-ip → nsg → host-firewall → buckets → identity → imds)
bash infra/oci/<script>.sh --dry-run           # 하나만, 바꾸지 않고 상태와 할 일만
bash infra/oci/verify-instance-principal.sh    # VM 에서 인스턴스 주체 허용/거절 확인 (아래)
```

- `public-ip.sh` 의 임시 IP → 고정 IP 교체는 **`--yes` 가 있어야** 한다. OCI 는 임시 IP 를 먼저 지워야 고정 IP 를 붙일 수 있어 VM 이 몇 초 공인 주소를 잃는다(2026-11-04 14:15:38Z → 14:15:39Z, 선행 프로젝트 컨테이너·러너 영향 없음). 임시 IP 를 지운 뒤 붙이기가 실패하면 VM 은 공인 주소 없이 남는다(선행 프로젝트 러너·pytube 의 외부 통신도 끊긴다). 그때는 바로 `bash infra/oci/public-ip.sh --yes` 를 다시 돌린다: "no public IP" 경로로 고정 IP 를 붙인다. 바꾼 뒤 `~/.ssh/config` 의 `Host example-host` `HostName` 을 새 IP 로 고치고, 호스트 키 지문이 같은지 보고 `known_hosts` 에 넣는다.
- `imds.sh` 는 선행 프로젝트 와 같이 쓰는 VM 의 인스턴스 옵션을 바꾸므로 **`--yes` 가 있어야** 바꾼다. 없으면 `--dry-run` 처럼 상태와 할 일만 찍는다. `apply.sh` 는 운영자가 `apply.sh --with-imds --yes` 로 분명히 요청할 때만 `imds.sh` 에 `--yes` 를 넘긴다(`--yes` 만으로는 공인 IP 교체만 허용되고 IMDS 는 보고만 한다). 적용하기 전에 사용자 승인을 받는다(TD-008). 적용한 뒤 VM 에서 `curl -s -o /dev/null -w '%{http_code}' http://169.254.169.254/opc/v1/instance/` → 404, `/opc/v2/instance/` 에 `-H 'Authorization: Bearer Oracle'` → 200, 선행 프로젝트 컨테이너의 `StartedAt` 이 그대로인지, `sudo systemctl start loft-db-backup.service` 가 올리는지 본다.
- `buckets.sh` 는 서비스 정책을 만든 직후 수명 주기 put 이 `InsufficientServicePermissions` 로 한 번 실패할 수 있다(IAM 전파). 스크립트가 10초 간격으로 다시 시도한다.
- `verify-instance-principal.sh` 는 VM 에서 고정한 `ghcr.io/oracle/oci-cli`(태그 20261021, 다이제스트 고정, host 네트워크, `OCI_CLI_AUTH=instance_principal`) 컨테이너로 백업 버킷에 시험 객체를 put/list/get/head 하고 delete 가 거절되는지 보고, 업로드 버킷에 put·덮어쓰기·head·ObjectRead PAR 생성·PAR 목록·PAR 삭제·객체 삭제가 되는지 본 뒤(모두 12개), 백업 시험 객체를 **이 호스트의 사용자 자격 증명으로** 지운다. 정책을 막 만든 직후에는 IAM 전파 때문에 업로드 delete 가 한 번 거절될 수 있다(30초 뒤 통과, P3). VM 에 패키지를 설치하지 않는다. 이미지(약 1.36 GB)는 VM 의 Docker 이미지 캐시에 남고, O2 의 백업 스크립트가 같은 이미지를 쓴다.

## 호스트 방화벽 영구화 규칙

- 실행 중 규칙: `iptables -I INPUT <마지막 REJECT 위치> …`.
- 부팅 때 규칙: `/etc/iptables/rules.v4`(OCI 클라우드 이미지 파일, `iptables-persistent`)의 `-A INPUT -j REJECT --reject-with icmp-host-prohibited` **바로 앞에 줄을 끼워 넣는다**. 처음 고칠 때 `rules.v4.bak-loft-<UTC>` 로 백업한다(첫 백업: `rules.v4.bak-loft-20261104T141613Z`).
- **`netfilter-persistent save` 를 쓰지 않는다.** 그 시점의 Docker(선행 프로젝트 포함) 동적 규칙이 파일에 얼어붙어, 재부팅 뒤 Docker 가 만드는 규칙과 겹치거나 어긋난다.
- 스크립트는 매번 실행 중 `loft:` 줄 == 파일 `loft:` 줄(순서까지), 둘 다 REJECT 앞, `iptables-restore --test` 통과를 확인한다.

## 되돌리기

| 항목 | 방법 |
|---|---|
| 고정 IP | 되돌리면 IP 가 바뀐다(DNS·ssh 설정을 같이 고친다). `oci network public-ip update --public-ip-id <example-reserved-ip> --private-ip-id ""` 로 떼고, `oci network public-ip create --lifetime EPHEMERAL --private-ip-id <주 사설 IP>` 로 임시 IP 를 붙인 뒤, 필요 없으면 `oci network public-ip delete --public-ip-id <example-reserved-ip>` |
| NSG | `oci network nsg rules list --nsg-id <example-nsg>` 에서 설명이 `loft:` 인 규칙 ID 만 골라 `oci network nsg rules remove --nsg-id … --security-rule-ids '["<id>",…]'`. SSH·이그레스 규칙은 두고 |
| 호스트 방화벽 | VM 에서 `sudo iptables -S INPUT \| grep 'loft: '` 의 각 줄을 `-A` → `-D` 로 바꿔 `sudo iptables …` 실행, `sudo sed -i '/loft: /d' /etc/iptables/rules.v4`(또는 백업 파일로 복원). 그다음 `sudo iptables-restore --test < /etc/iptables/rules.v4` |
| 버킷 | 비운 뒤 `oci os bucket delete --bucket-name <name>`(수명 주기는 버킷과 함께 사라진다) |
| oci-cli 이미지 | O2 백업이 쓰지 않게 된 뒤에만: VM 에서 `docker rmi ghcr.io/oracle/oci-cli@sha256:36e59064541e0caefc5ede31f487868e103a2937a03f49aa6bc2b114ac29074c` |
| IMDSv2 만 | `oci compute instance update --instance-id <example-host> --instance-options '{"areLegacyImdsEndpointsDisabled": false}' --force`(재부팅 없음). 확인: VM 에서 `curl -s -o /dev/null -w '%{http_code}' http://169.254.169.254/opc/v1/instance/` 가 다시 200 |
| 정책·동적 그룹 | `oci iam policy delete --policy-id …`(`example-instance-group-backups`, `example-instance-group-uploads`, `example-lifecycle-policy`), `oci iam dynamic-group delete --dynamic-group-id …`(`example-instance-group`) |

## Always Free 확인 (2026-11-04)

테넌시는 유료(Pay As You Go) 계정이다(A1 코어 한도 250 등 유료 한도). Always Free 는 유료 계정에서도 홈 리전에서 무료이고 넘는 만큼만 과금된다.

- **고정 공인 IP**: `oci limits value list --service-name vcn` → `reserved-public-ip-count` 50(리전), `resource-availability` 사용 0 / 가능 50. OCI 공개 가격표 API(`apexapps.oracle.com/pls/apex/cetools/api/v1/products/`, 668개 SKU)의 "Networking - Virtual Cloud Networks" 범주에는 아웃바운드 전송(월 10 TB 무료)만 있고 공인 IP SKU 는 없다. 즉 고정 공인 IP 자체에는 요금이 없다.
- **Object Storage**: Always Free 문서 — 유료 계정은 Standard 10 GB + Infrequent 10 GB + Archive 10 GB, API 요청 월 50 000건 무료. 가격표 `B91628` Object Storage - Storage 0–10 GB $0, `B91627` Requests 처음 50 000건 무료. 버킷 수 한도 10 000, 버킷 자체는 무료. 같은 테넌시의 `example-assets` 는 0 바이트(확인 시점). 버킷은 Standard 하나만 쓰고, 백업은 14일 수명 주기로 10 GB 안에 둔다(DB 덤프 크기를 O2 에서 본다).
- **NSG 규칙, IAM 정책, 동적 그룹, 수명 주기**: 요금 항목이 아니다.

## 배포별 설정

이 문서의 호스트·주소·클라우드 이름은 예시입니다. 실제 식별자는 커밋하지 않는 `infra/.env.prod` 또는 환경 변수로 제공합니다. `infra/.env.prod.example`의 OCI 인스턴스·SSH 별칭·예약 IP·NSG·버킷·동적 그룹·정책 이름을 채운 뒤 스크립트를 실행합니다. 필수 값이 없으면 대상 조회 전에 종료합니다.

Cloudflare 터널 UUID는 `LOFT_CLOUDFLARED_TUNNEL_ID`, SFU 공인 주소는 `LOFT_OCI_IP`, NIC는 `LOFT_LIVEKIT_INTERFACE`로 설정합니다. 배포는 이 설정으로 터널 설정과 TURN 허용 대상을 렌더링하며 웹 CSP의 미디어 출처도 저장소 namespace·region과 일치시킵니다. 저장소에 있는 LiveKit CIDR 목록은 문서용 주소에 대한 예시이며 운영에 그대로 복사하지 않습니다.
