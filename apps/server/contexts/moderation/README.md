# moderation — 신고

사람·문 사진·쪽지 신고를 접수하고 관리자에게 신고 목록을 제공합니다. 신고 시점의 대상과, 조회할 수 있으면 위치 정보도 함께 저장합니다. 나중에 화면이나 계정이 바뀌어도 신고 내용을 해석할 수 있습니다.

![가상 사용자에 대한 신고 입력창](../../../../docs/assets/readme/report.webp)

## 도메인 모델

주요 클래스: [Report](moderation-domain/src/main/java/com/jeeklee/loft/moderation/domain/model/report/Report.java) · [ReportSubject](moderation-domain/src/main/java/com/jeeklee/loft/moderation/domain/model/report/ReportSubject.java) · [ReportContext](moderation-domain/src/main/java/com/jeeklee/loft/moderation/domain/model/report/ReportContext.java) · [ReportedMessage](moderation-domain/src/main/java/com/jeeklee/loft/moderation/domain/model/report/ReportedMessage.java).

다이어그램의 연결선은 포함 관계와 ID 참조이며 DB FK가 아닙니다.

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

불변식:

- 자기 자신은 신고 불가
- 사유가 OTHER면 상세 내용 필수. 상세는 최대 500 code point
- 접수된 신고는 immutable. 처리 완료 status를 저장하는 workflow는 없음

접수 후 관리자 검토는 수동으로 합니다. 저장 모델에 OPEN/RESOLVED 같은 상태 전이는 없습니다.

## HTTP API

공개 operation 목록입니다. 파라미터·응답·오류 형식은 [OpenAPI](../../runnable/server/openapi/loft-api.json)와 `moderation-api`의 API interface에 있습니다. `/api/admin/**`는 관리자 전용입니다.

| Method | Path | 설명 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/admin/reports` | 신고 목록 조회 | admin | `listReports` |
| `POST` | `/api/reports` | 사람·문 사진 신고 | user | `reportUser` |

호출자의 `user`는 ACCESS token으로 인증된 사용자, `TEMP`는 온보딩 중인 사용자입니다. 소유권이나 입장 여부 같은 권한은 operation마다 따로 검사합니다.

## WebSocket 메시지

자체 WebSocket 메시지는 없습니다. 신고 위치는 world internal API를 한 번 호출해 조회합니다.

메시지 정의는 [protocol](../../../../packages/protocol/README.md), transport는 [support/realtime](../../shared/support/realtime/README.md)에 있습니다.

## 이벤트

다른 context와 주고받는 integration event입니다. 전달 방식은 세 가지입니다.

- sync in-process: 같은 프로세스에서 consumer를 직접 호출. 재시작 후 재전달 없음
- best effort: 메모리 queue
- outbox: DB에 저장하고 실패 시 재시도

발행하는 이벤트는 없습니다.

구독하는 이벤트는 없습니다.

전달 보장과 계약 검증은 [support/event](../../shared/support/event/README.md)와 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)에 정리했습니다.

## 설계

### ReportSubject와 snapshot

사람·문 사진·쪽지를 `ReportSubject` 하나로 구분하고, 신고 시점에 필요한 snapshot을 저장합니다. 쪽지 송수신 정책은 social에, 신고 보관은 moderation에 있습니다. ([ADR-0033](../../../../docs/adr/0033-social-absorbs-message-and-blocks.md))

### 위치 조회 timeout

두 사용자의 위치를 world API에 한 번에 요청하고, 500ms 안에 받지 못하면 위치 없이 접수합니다. 위치가 없다고 신고를 실패시키지는 않지만, 동기 제출 오류까지 무시하지는 않습니다. 한도 설정은 [ReportContextBeans](moderation-infra/src/main/java/com/jeeklee/loft/moderation/infrastructure/config/ReportContextBeans.java), timeout·실패 처리는 [WorldReportContextSource](moderation-infra/src/main/java/com/jeeklee/loft/moderation/infrastructure/external/world/WorldReportContextSource.java)에 있습니다.

## 모듈 구조

| 모듈 | 역할 |
|---|---|
| [moderation-api](moderation-api) | Controller·WebSocket handler·event listener, primitive 타입의 internal API. 자기 app을 호출 |
| [moderation-app](moderation-app) | Use case, transaction, inbound/outbound port |
| [moderation-domain](moderation-domain) | Domain model과 불변식 |
| [moderation-infra](moderation-infra) | Persistence, 외부 서비스, 다른 BC 호출을 맡는 outbound adapter |

모듈 간 의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 주요 클래스

1. [ReportController](moderation-api/src/main/java/com/jeeklee/loft/moderation/api/controller/ReportController.java)
2. [ReportService](moderation-app/src/main/java/com/jeeklee/loft/moderation/application/service/ReportService.java)
3. [ReportContexts](moderation-app/src/main/java/com/jeeklee/loft/moderation/application/service/ReportContexts.java)
4. [Report](moderation-domain/src/main/java/com/jeeklee/loft/moderation/domain/model/report/Report.java)
5. [WorldReportContextSource](moderation-infra/src/main/java/com/jeeklee/loft/moderation/infrastructure/external/world/WorldReportContextSource.java)

빌드와 테스트 명령은 [Server README](../../README.md)에 있습니다.
