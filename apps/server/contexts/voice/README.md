# voice — LiveKit 음성

LiveKit room 입장 token을 발급하고, 탈퇴한 참가자를 room에서 제거합니다. 누가 누구의 음성을 들을지는 world가 정합니다.

![가상 사용자들과 말풍선으로 인사하는 홀](../../../../docs/assets/readme/hall.webp)

## 도메인 모델

주요 클래스: [VoiceRoom](voice-domain/src/main/java/com/jeeklee/loft/voice/domain/model/room/VoiceRoom.java) · [VoiceParticipant](voice-domain/src/main/java/com/jeeklee/loft/voice/domain/model/room/VoiceParticipant.java).

다이어그램의 연결선은 포함 관계와 ID 참조이며 DB FK가 아닙니다.

```mermaid
classDiagram
    VoiceRoom o-- VoiceParticipant : LiveKit 참가
    class VoiceRoom {
        String name
    }
    class VoiceParticipant {
        String identity
        String name
    }
```

불변식:

- 건물마다 room 하나(`loft-<worldId>`). LiveKit participant identity는 사용자 ID와 동일
- 빈 room 이름, 빈 participant identity/name은 허용하지 않음

## HTTP API

공개 operation 목록입니다. 파라미터·응답·오류 형식은 [OpenAPI](../../runnable/server/openapi/loft-api.json)와 `voice-api`의 API interface에 있습니다. `/api/admin/**`는 관리자 전용입니다.

| Method | Path | 설명 | 호출자 | operationId |
|---|---|---|---|---|
| `POST` | `/api/voice/token` | 음성 입장 토큰 발급 | user | `createVoiceToken` |

호출자의 `user`는 ACCESS token으로 인증된 사용자, `TEMP`는 온보딩 중인 사용자입니다. 소유권이나 입장 여부 같은 권한은 operation마다 따로 검사합니다.

## WebSocket 메시지

`VoiceAudibleSet`은 이름에 voice가 붙어 있지만 계산과 전송은 world가 합니다. voice 전용 WebSocket route는 없습니다. LiveKit 미디어 연결은 상태 동기화용 WebSocket과 별개입니다.

| 방향 | 메시지 | 설명 |
|---|---|---|
| 연계 | `VoiceAudibleSet` | world가 계산·전송하고 웹이 구독 권한에 적용; voice BC의 송신 메시지는 아님 |

메시지 정의는 [protocol](../../../../packages/protocol/README.md), transport는 [support/realtime](../../shared/support/realtime/README.md)에 있습니다.

## 이벤트

다른 context와 주고받는 integration event입니다. 전달 방식은 세 가지입니다.

- sync in-process: 같은 프로세스에서 consumer를 직접 호출. 재시작 후 재전달 없음
- best effort: 메모리 queue
- outbox: DB에 저장하고 실패 시 재시도

발행하는 이벤트는 없습니다.

| 구독 이벤트 | 전달 | consumer |
|---|---|---|
| `identity.user-deleted` | sync in-process | [voice.user-deleted](voice-api/src/main/java/com/jeeklee/loft/voice/api/event/VoiceAccountRemoval.java) |

전달 보장과 계약 검증은 [support/event](../../shared/support/event/README.md)와 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)에 정리했습니다.

## 설계

### LiveKit 분리

상태 동기화 WebSocket과 음성 WebRTC를 분리하고 음성은 LiveKit이 처리합니다. voice는 join token 발급과 참가자 제거만 하며, media frame은 Spring 서버를 거치지 않습니다. ([ADR-0005](../../../../docs/adr/0005-voice-only-self-hosted-livekit.md))

### 듣기 집합 적용

들을 수 있는 참가자는 world가 계산하고, 발화자 브라우저가 LiveKit 구독 권한을 갱신합니다. room 입장 token만으로는 공간 규칙이 적용되지 않으므로 클라이언트의 권한 갱신 경로도 함께 유지해야 합니다. ([ADR-0014](../../../../docs/adr/0014-voice-hearing-set-and-publisher-permissions.md))

## 모듈 구조

| 모듈 | 역할 |
|---|---|
| [voice-api](voice-api) | Controller·WebSocket handler·event listener, primitive 타입의 internal API. 자기 app을 호출 |
| [voice-app](voice-app) | Use case, transaction, inbound/outbound port |
| [voice-domain](voice-domain) | Domain model과 불변식 |
| [voice-infra](voice-infra) | Persistence, 외부 서비스, 다른 BC 호출을 맡는 outbound adapter |

모듈 간 의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 주요 클래스

1. [VoiceController](voice-api/src/main/java/com/jeeklee/loft/voice/api/controller/VoiceController.java)
2. [VoiceService](voice-app/src/main/java/com/jeeklee/loft/voice/application/service/VoiceService.java)
3. [VoiceRoom](voice-domain/src/main/java/com/jeeklee/loft/voice/domain/model/room/VoiceRoom.java)
4. [VoiceAccountRemoval](voice-api/src/main/java/com/jeeklee/loft/voice/api/event/VoiceAccountRemoval.java)

빌드와 테스트 명령은 [Server README](../../README.md)에 있습니다.
