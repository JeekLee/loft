# moderation — 신고와 검토

사용자는 사람·문 사진·쪽지를 신고하고 관리자는 신고 목록을 확인합니다. 신고 당시의 대상과 가능한 공간 맥락을 기록해 이후 화면이나 계정이 바뀌어도 내용을 해석할 수 있게 합니다.

![가상 사용자에 대한 신고 입력창](../../../../docs/assets/readme/report.webp)

## 도메인 모델

주요 모델: [Report](moderation-domain/src/main/java/com/jeeklee/loft/moderation/domain/model/report/Report.java) · [ReportSubject](moderation-domain/src/main/java/com/jeeklee/loft/moderation/domain/model/report/ReportSubject.java) · [ReportContext](moderation-domain/src/main/java/com/jeeklee/loft/moderation/domain/model/report/ReportContext.java) · [ReportedMessage](moderation-domain/src/main/java/com/jeeklee/loft/moderation/domain/model/report/ReportedMessage.java). 아래 연결은 모델의 포함·ID 참조 관계이며 DB 외래 키를 뜻하지 않습니다.

```mermaid
classDiagram
    Report *-- ReportSubject
    Report *-- ReportContext
    ReportSubject --> ReportedMessage : 쪽지 신고
    class Report {
        MemberId reporter
        MemberId target
        ReportReason reason
        Instant createdAt
    }
    class ReportSubject {
        Kind kind
        ReportedMessage message
    }
    class ReportContext {
        ReportPosition reporterPosition
        ReportPosition targetPosition
    }
```

주요 불변식: 자기 자신은 신고할 수 없고 OTHER 사유는 상세 내용이 필요합니다. 상세는 최대 500 code point입니다. 접수한 신고는 불변이며 처리 완료 status를 저장하는 workflow는 없습니다.

신고 접수 뒤의 관리자 검토는 수동 절차입니다. 저장 모델에는 OPEN/RESOLVED 같은 처리 상태 전이가 없습니다.

## HTTP 계약

[OpenAPI](../../runnable/server/openapi/loft-api.json)의 공개 operation 요약입니다. 파라미터·응답·오류는 해당 계약과 `moderation-api`의 API interface에서 확인합니다. `/api/admin/**`는 관리자용입니다.

| 메서드 | 경로 | 목적 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/admin/reports` | 신고 목록 조회 | admin | `listReports` |
| `POST` | `/api/reports` | 사람·문 사진 신고 | user | `reportUser` |

소유권·입장 여부 등 추가 업무 권한은 각 operation에서 검사합니다. `user`는 ACCESS 인증 사용자, `TEMP`는 온보딩 중인 사용자입니다.

## 실시간 메시지

자체 WS 메시지는 없습니다. 위치 맥락은 world의 내부 API를 한 번에 조회합니다.

wire 정의는 [protocol](../../../../packages/protocol/README.md), 공통 transport는 [support/realtime](../../shared/support/realtime/README.md)를 참조합니다.

## 이벤트

producer가 발행하는 cross-context 사실을 정리합니다. sync in-process는 같은 프로세스에서 직접 호출하며 재시작 후 재전달하지 않습니다. best effort는 메모리 queue를, outbox는 DB 저장과 재시도를 사용합니다.

이 context가 발행하는 name 기반 integration event는 없습니다.

등록된 name 기반 integration-event 소비자는 없습니다.

상세 보장과 계약 검증은 [support/event](../../shared/support/event/README.md) 및 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)을 참조합니다.

## 설계 포인트

### 신고 맥락의 소유권

사람·문 사진·쪽지를 하나의 ReportSubject로 구분하고 신고 시점에 필요한 snapshot을 남깁니다. 쪽지 송수신 정책은 social에 남고 신고 보관은 moderation이 맡습니다. ([ADR-0033](../../../../docs/adr/0033-social-absorbs-message-and-blocks.md))

### 위치 조회의 한계

두 사용자의 위치를 world API에 한 번에 요청하고 500ms 안에 얻을 수 없으면 위치 없이 접수합니다. 위치가 필수 증거인 것처럼 실패시키지 않지만, 동기 제출 오류까지 모두 삼키지는 않습니다. 한도 설정은 [ReportContextBeans](moderation-infra/src/main/java/com/jeeklee/loft/moderation/infrastructure/config/ReportContextBeans.java), timeout·실패 처리는 [WorldReportContextSource](moderation-infra/src/main/java/com/jeeklee/loft/moderation/infrastructure/external/world/WorldReportContextSource.java)에 있습니다.

## 하위 모듈

| 모듈 | 책임 |
|---|---|
| [moderation-api](moderation-api) | HTTP·실시간·이벤트 입력, primitive 내부 API, 자기 app 호출 |
| [moderation-app](moderation-app) | 유스케이스·트랜잭션·입출력 포트 |
| [moderation-domain](moderation-domain) | 모델·불변식·도메인 규칙 |
| [moderation-infra](moderation-infra) | 저장·외부 서비스·다른 BC 호출·출력 adapter |

의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 코드 읽기 시작점

1. [ReportController](moderation-api/src/main/java/com/jeeklee/loft/moderation/api/controller/ReportController.java)
2. [ReportService](moderation-app/src/main/java/com/jeeklee/loft/moderation/application/service/ReportService.java)
3. [ReportContexts](moderation-app/src/main/java/com/jeeklee/loft/moderation/application/service/ReportContexts.java)
4. [Report](moderation-domain/src/main/java/com/jeeklee/loft/moderation/domain/model/report/Report.java)
5. [WorldReportContextSource](moderation-infra/src/main/java/com/jeeklee/loft/moderation/infrastructure/external/world/WorldReportContextSource.java)

빌드·검증은 [Server README](../../README.md)을 참조합니다.
