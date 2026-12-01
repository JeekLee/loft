# voice — 음성 연결

음성 대화에 입장할 때 필요한 LiveKit 토큰을 만들고 탈퇴한 참가자를 음성 room에서 제거합니다. 누가 누구의 음성을 듣는지 결정하는 공간 규칙은 world가 소유합니다.

![가상 사용자들과 말풍선으로 인사하는 홀](../../../../docs/assets/readme/hall.webp)

## 도메인 모델

주요 모델: [VoiceRoom](voice-domain/src/main/java/com/jeeklee/loft/voice/domain/model/room/VoiceRoom.java) · [VoiceParticipant](voice-domain/src/main/java/com/jeeklee/loft/voice/domain/model/room/VoiceParticipant.java). 아래 연결은 모델의 포함·ID 참조 관계이며 DB 외래 키를 뜻하지 않습니다.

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

주요 불변식: 건물마다 `loft-<worldId>` room 하나를 사용하며 LiveKit participant identity는 사용자 ID와 같습니다. 빈 room 이름이나 participant identity/name은 허용하지 않습니다.

## HTTP 계약

[OpenAPI](../../runnable/server/openapi/loft-api.json)의 공개 operation 요약입니다. 파라미터·응답·오류는 해당 계약과 `voice-api`의 API interface에서 확인합니다. `/api/admin/**`는 관리자용입니다.

| 메서드 | 경로 | 목적 | 호출자 | operationId |
|---|---|---|---|---|
| `POST` | `/api/voice/token` | 음성 입장 토큰 발급 | user | `createVoiceToken` |

소유권·입장 여부 등 추가 업무 권한은 각 operation에서 검사합니다. `user`는 ACCESS 인증 사용자, `TEMP`는 온보딩 중인 사용자입니다.

## 실시간 메시지

`VoiceAudibleSet`은 voice 이름의 wire 계약이지만 계산·전송 주체는 world입니다. 이 BC에는 전용 WS route가 없습니다. LiveKit 미디어 연결은 일반 WebSocket 상태 동기화와 분리됩니다.

| 방향 | protobuf 메시지 | 의미 |
|---|---|---|
| 연계 | `VoiceAudibleSet` | world가 계산·전송하고 웹이 구독 권한에 적용; voice BC의 송신 메시지는 아님 |

wire 정의는 [protocol](../../../../packages/protocol/README.md), 공통 transport는 [support/realtime](../../shared/support/realtime/README.md)를 참조합니다.

## 이벤트

producer가 발행하는 cross-context 사실을 정리합니다. sync in-process는 같은 프로세스에서 직접 호출하며 재시작 후 재전달하지 않습니다. best effort는 메모리 queue를, outbox는 DB 저장과 재시도를 사용합니다.

이 context가 발행하는 name 기반 integration event는 없습니다.

| 소비하는 사실 | 전달 | 소비자 · 코드 |
|---|---|---|
| `identity.user-deleted` | sync in-process | [voice.user-deleted](voice-api/src/main/java/com/jeeklee/loft/voice/api/event/VoiceAccountRemoval.java) |

상세 보장과 계약 검증은 [support/event](../../shared/support/event/README.md) 및 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)을 참조하세요.

## 설계 포인트

### 미디어는 전용 서버로

일반 상태 WebSocket과 음성 WebRTC를 분리하고 LiveKit을 사용합니다. voice는 join token과 참가자 제거를 제공하며 media frame을 Spring 서버로 우회하지 않습니다. ([ADR-0005](../../../../docs/adr/0005-voice-only-self-hosted-livekit.md))

### 듣기 집합의 실제 적용

world가 들을 수 있는 참가자를 계산하고 발화자 브라우저가 LiveKit의 구독 권한을 갱신합니다. room 입장 토큰만으로 공간 정책이 완성되는 것은 아니며 클라이언트의 권한 적용 경로를 함께 유지해야 합니다. ([ADR-0014](../../../../docs/adr/0014-voice-hearing-set-and-publisher-permissions.md))

## 하위 모듈

| 모듈 | 책임 |
|---|---|
| [voice-api](voice-api) | HTTP·실시간·이벤트 입력, primitive 내부 API, 자기 app 호출 |
| [voice-app](voice-app) | 유스케이스·트랜잭션·입출력 포트 |
| [voice-domain](voice-domain) | 모델·불변식·도메인 규칙 |
| [voice-infra](voice-infra) | 저장·외부 서비스·다른 BC 호출·출력 adapter |

의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 코드 읽기 시작점

1. [VoiceController](voice-api/src/main/java/com/jeeklee/loft/voice/api/controller/VoiceController.java)
2. [VoiceService](voice-app/src/main/java/com/jeeklee/loft/voice/application/service/VoiceService.java)
3. [VoiceRoom](voice-domain/src/main/java/com/jeeklee/loft/voice/domain/model/room/VoiceRoom.java)
4. [VoiceAccountRemoval](voice-api/src/main/java/com/jeeklee/loft/voice/api/event/VoiceAccountRemoval.java)

빌드·검증은 [Server README](../../README.md)을 참조하세요.
