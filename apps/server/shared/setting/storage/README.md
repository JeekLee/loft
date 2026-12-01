# Object storage

업로드 음원, 커버, 문 사진이 함께 쓰는 object storage adapter입니다.

- `ObjectStore`와 signed read URL
- image 처리
- local/OCI 구현
- object write journal과 removal queue

## 사용 범위

BC infra와 runnable에서만 사용합니다. `loft.storage.kind`로 local과 OCI 중 하나를 고릅니다. DB transaction과 object 저장은 원자적으로 묶을 수 없어서 write journal과 정리 queue로 처리합니다. 곡·사진의 권한 판단은 각 BC에 두고 이 module로 옮기지 않습니다.

코드: [src/main/java/com/jeeklee/loft/shared/setting/storage](src/main/java/com/jeeklee/loft/shared/setting/storage) · [Gradle 설정](build.gradle.kts)

## ADR과 테스트

[ADR-0035](../../../../../docs/adr/0035-upload-dissolved-tracks-and-storage.md) · [ADR-0043](../../../../../docs/adr/0043-shared-layout-setting-vs-support.md). 허용 의존 전체는 [Context Map](../../../../../docs/CONTEXT_MAP.md)과 [Shared README](../../README.md)를 따릅니다.

`apps/server`에서 `./gradlew :shared:setting:storage:test`로 단위 테스트를 실행합니다. DB와 실제 adapter를 쓰는 integration test는 Docker를 띄우고 서버의 `integrationTest`로 실행합니다.
