# Loft

픽셀아트 2D 공간에서 음성으로 떠들고, 음악 작업실에서 함께 곡을 틀고, 녹음 부스에서 노래하는 웹 서비스.

- 설계: `docs/superpowers/specs/2026-11-04-loft-design.md` (규칙은 §14)
- 로드맵: `docs/superpowers/plans/2026-11-04-loft-roadmap.md`, 마일스톤 계획: `docs/superpowers/plans/`
- 결정 기록: `docs/adr/`, 런북: `docs/runbooks/`, 함정: `docs/KNOWN_ISSUES.md`, 부채: `docs/TECH_DEBT.md`, BC 관계: `docs/CONTEXT_MAP.md`, 용어: `docs/NAMING.md`

## 레포 지도

```
apps/web           React + Vite + Phaser 3 SPA (@loft/web)
apps/server        Java 21 + Spring Boot 3, Gradle 멀티모듈, BC 별 모듈 (ADR-0011):
                   contexts/<bc>/<bc>-{domain,app,api,infra} (BC 10개 + 비모듈 admin 패키지), shared/kernel, shared/setting/database (JPA·Flyway·마이그레이션),
                   shared/setting/storage (객체 저장소·복구 저널·삭제 대기열), shared/support/concurrency (advisory lock 구현), shared/protocol (생성 코드), runnable/server (Boot 앱, 실시간 어댑터, IT·ArchUnit).
                   Gradle 경로: BC 는 :studio:studio-app 처럼 contexts/ 를 빼고 짧게(settings.gradle.kts 가 매핑), 공용은 :shared:kernel 처럼 폴더 그대로
packages/protocol  WebSocket 메시지 Protobuf → Java, TS 코드 생성 (@loft/protocol)
packages/art       픽셀아트 생성 스크립트 → 스프라이트 시트, 타일셋 (M2 에서 생김)
maps/              Tiled 맵 (.tmj) (M2 에서 생김)
infra/             docker compose, 배포 스크립트 (백엔드 `<bc>-infra` Gradle 모듈과 다름)
docs/              ADR, 살아 있는 문서, 설계·계획
```

## 명령

업로드 곡은 track의 `UploadTrack` 애그리거트가 소유한다(ADR-0035·0036·0039). `Track`은 `UploadTrack`·`SoundCloudTrack`의 sealed 인터페이스이며 `LibraryTrack`은 곡 id와 폴더 소속을 담는다. 객체 저장소는 `shared:setting:storage` 인프라다. 별도 upload BC/모듈은 없으며 기존 `/api/uploads`·UPL 오류 계약은 유지한다.

- pnpm 10 은 `corepack pnpm` 으로 쓴다(`packageManager` 고정).
- 루트: `pnpm lint`, `pnpm typecheck`, `pnpm test`, `pnpm build` (`pnpm -r` 로 각 패키지 실행)
- 서버: `cd apps/server && ./gradlew build` (단위 테스트·정적 검사만, 몇 분). 통합 테스트(`integrationTest`, Docker, 약 5분)는 작업 중에는 돌리지 않고 merge 직전에만 `./gradlew build integrationTest` 로 돌린다
- 로컬 실행: `pnpm dev:infra` 다음 `pnpm dev`
- 라이브 e2e(진짜 서버 + 임시 PostgreSQL + Playwright): `corepack pnpm e2e:live`
- 배포(환경은 하나, `main` = https://loft.jeeklee.com, ADR-0008): 메인 체크아웃의 깨끗한 `main` 에서 `corepack pnpm run deploy` — 이 호스트에서 이미지를 빌드해 OCI VM `prod-app-01` 의 `/opt/loft` 로 보내 띄운다(ADR-0012, `loft-infra` 스킬). 운영은 2026-11-05 컷오버부터 OCI 다(터널 장착됨). 집 서버의 옛 운영 스택은 멈춘 롤백용이니 켜지 않는다(2026-11-12 제거, TD-012). 배포는 플래너의 배포 잠금 아래에서만 한다. 상태 `bash infra/scripts/deploy.sh --status`, 코드 롤백 `deploy.sh --rollback <sha>` (V25 이후 pre-M20b 복구는 배포 전 DB 백업 복원 → 이전 이미지 순서, ADR-0029; 복원한 V24 DB에 새 서버를 먼저 띄우지 않는다; V26–V29 이후 pre-M22 롤백은 서버 중지 → 알림 kind 6/7 행·쪽지 신고 정리 SQL → 이전 이미지, `docs/runbooks/db-backup-restore.md` "M22 코드 롤백")
- 런북: 컷오버·호스트 롤백 `docs/runbooks/cutover-oci.md`, DB 백업·복원 `docs/runbooks/db-backup-restore.md`

## 작업 흐름

- 구현은 Orca 가 만든 worktree `~/orca/workspaces/loft/<name>` 에서 한다(`orca worktree create` 또는 `orca orchestration worker-start --worktree new-top-level`). 메인 체크아웃에서 구현하지 않는다.
- 워커는 자기 브랜치에 커밋만 한다. push, PR, merge 는 하지 않는다.
- 코디네이터가 브랜치를 `origin/main` 위로 rebase → PR → rebase merge(`gh pr merge --rebase`) → 메인 체크아웃을 `git pull --ff-only` 로 fast-forward 한다. `git reset --hard origin/main` 금지.
- 커밋 메시지는 Conventional Commits(commitlint 로 강제).
- 빌드, 테스트, 린트, ArchUnit 을 모두 통과해야 merge 한다. CI 는 모든 마일스톤(M6) 이후까지 꺼 두었으므로(`docs/TECH_DEBT.md` TD-002) 지금은 로컬 검증(`cd apps/server && ./gradlew build integrationTest`, 루트 `corepack pnpm lint`·`typecheck`·`test`·`build`)과 리뷰로 막는다.
- 설계 문서와 `docs/superpowers/specs/assets/` 에 없는 UI 변경은 **먼저 묻고**, 반영 후 문서를 갱신한다.
- 규칙은 가능한 한 도구(컴파일, 린트, ArchUnit, 커밋 훅, CI)로 강제한다. 문서로만 있는 규칙은 지켜지지 않는다.

## 작업 → 스킬

작업에 맞는 스킬을 먼저 로드한다(`.claude/skills/`). 여러 개 해당하면 모두 로드한다.

| 작업 | 스킬 |
|---|---|
| `apps/server` 의 Java/Spring 코드 작성·리뷰 (BC 의 `<bc>-infra` 모듈, `shared/setting/database` 포함) | `loft-backend` |
| WebSocket 메시지, `packages/protocol`, 월드 액터, seq/스냅샷, 시계·재생 동기화 (양쪽) | `loft-realtime` |
| `apps/web` 코드 작성·리뷰 | `loft-frontend` |
| 레포 루트 `infra/`, Docker, CI 워크플로, OCI, Cloudflare 터널, LiveKit 배포 | `loft-infra` |
| 픽셀아트, 타일셋, 맵 생성·변경 | `loft-art` |


## Bean style (ADR-0041)

Application service beans use `@Service`; constructor dependencies are `private final` fields with `@RequiredArgsConstructor`. Main code must not use `@Autowired`, setter/field injection or test-seam constructors. Factories supply derived dependencies; lifecycle hooks register callbacks after injection. `Qualifier` and `Value` are copied to Lombok constructor parameters. Keep profile restrictions and proxy boundaries. Named exceptions and rule boundaries are maintained in the [architecture exceptions register](docs/ARCHITECTURE_EXCEPTIONS.md).


공유 기술 모듈 배치는 [ADR-0043](docs/adr/0043-shared-layout-setting-vs-support.md)를 따른다: `shared/setting/storage`는 저장소 설정·수명주기, `shared/support/concurrency`는 advisory-lock 구현이다. `setting:*`는 kernel·다른 setting에, `support:*`는 kernel·setting에만 의존한다. BC infra와 조립 루트만 이 기술 모듈을 사용한다.
