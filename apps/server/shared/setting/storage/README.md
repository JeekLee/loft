# Object storage

업로드 음원·커버·문 사진이 공유하는 object storage adapter입니다. `ObjectStore`, signed read URL, image 처리, local/OCI 구현과 object write journal·removal queue를 제공합니다.

## 책임과 사용 경계

BC infra와 runnable만 사용합니다. `loft.storage.kind`로 local/OCI를 고르고, DB transaction과 object 저장이 원자적이지 않은 문제는 write journal·정리 queue로 처리합니다. BC의 곡·사진 권한 판단은 이 모듈로 옮기지 않습니다.

코드: [src/main/java/com/jeeklee/loft/shared/setting/storage](src/main/java/com/jeeklee/loft/shared/setting/storage) · [Gradle 설정](build.gradle.kts)

## 설계와 검증

[ADR-0035](../../../../../docs/adr/0035-upload-dissolved-tracks-and-storage.md) · [ADR-0043](../../../../../docs/adr/0043-shared-layout-setting-vs-support.md). 전체 허용 의존은 [Context Map](../../../../../docs/CONTEXT_MAP.md)과 [Shared README](../../README.md)를 따릅니다.

서버 디렉터리에서 `./gradlew :shared:setting:storage:test`로 단위 테스트를 실행합니다. DB·실제 adapter 통합 검증은 Docker를 준비하고 서버의 `integrationTest`를 사용합니다. protocol 생성 모듈은 `./gradlew :shared:protocol:build`로 검증합니다.
