# identity — 계정과 인증

계정, 온보딩, 인증 token 발급을 담당합니다.

- Google OAuth 로그인. 다시 로그인하면 같은 계정으로 연결
- 닉네임·아바타 설정(온보딩)
- JWT ACCESS·TEMP token과 refresh token 발급, 갱신, 로그아웃, 탈퇴

![닉네임과 아바타를 고르는 온보딩](../../../../docs/assets/readme/onboarding.webp)

## 도메인 모델

주요 클래스: [User](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/User.java) · [GoogleAccount](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/GoogleAccount.java) · [Nickname](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/Nickname.java) · [AvatarAppearance](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/AvatarAppearance.java) · [OnboardingStep](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/OnboardingStep.java).

다이어그램의 연결선은 포함 관계와 ID 참조이며 DB FK가 아닙니다.

```mermaid
classDiagram
    User --> GoogleAccount : 로그인 입력
    User *-- Nickname
    User *-- AvatarAppearance
    User --> OnboardingStep
    class User {
        String googleSubject
        Role role
        Nickname nickname
        AvatarAppearance avatar
    }
    class Nickname {
        NicknameName name
        NicknameTag tag
    }
    class OnboardingStep {
        NICKNAME
        AVATAR
        COMPLETE
    }
```

불변식:

- 닉네임과 아바타가 모두 있어야 온보딩 완료
- 닉네임을 바꿔도 태그는 가능하면 유지
- stale version으로 저장하면 충돌로 처리
- `GoogleAccount`는 로그인 입력이고, subject·email 값은 `User`가 보관

`OnboardingStep` 전이입니다.

```mermaid
stateDiagram-v2
[*] --> NICKNAME : 첫 가입
NICKNAME --> AVATAR : 닉네임 설정
AVATAR --> COMPLETE : 아바타 설정
COMPLETE --> [*] : 공간 입장 가능
```

## HTTP API

공개 operation 목록입니다. 파라미터·응답·오류 형식은 [OpenAPI](../../runnable/server/openapi/loft-api.json)와 `identity-api`의 API interface에 있습니다. `/api/admin/**`는 관리자 전용입니다.

| Method | Path | 설명 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/auth/csrf` | CSRF 쿠키 준비 | anonymous | `getCsrf` |
| `POST` | `/api/auth/refresh` | 로그인 토큰 갱신 | anonymous (refresh cookie·CSRF) | `refreshAuth` |
| `POST` | `/api/logout` | 로그아웃 | anonymous (refresh cookie·CSRF) | `logout` |
| `DELETE` | `/api/me` | 계정 탈퇴 | user | `deleteMe` |
| `GET` | `/api/me` | 내 계정 조회 | TEMP / user | `getMe` |
| `PUT` | `/api/me/avatar` | 아바타 설정 | TEMP / user | `setAvatar` |
| `PUT` | `/api/me/nickname` | 닉네임 설정 | TEMP / user | `setNickname` |
| `GET` | `/oauth2/authorization/google` | Google 로그인 시작 | anonymous | `loginWithGoogle` |

호출자의 `user`는 ACCESS token으로 인증된 사용자, `TEMP`는 온보딩 중인 사용자입니다. 소유권이나 입장 여부 같은 권한은 operation마다 따로 검사합니다.

## WebSocket 메시지

자체 protobuf 메시지는 없습니다. 계정이 삭제되면 `identity.account-deleted` listener가 해당 사용자의 소켓을 닫습니다.

메시지 정의는 [protocol](../../../../packages/protocol/README.md), transport는 [support/realtime](../../shared/support/realtime/README.md)에 있습니다.

## 이벤트

다른 context와 주고받는 integration event입니다. 전달 방식은 세 가지입니다.

- sync in-process: 같은 프로세스에서 consumer를 직접 호출. 재시작 후 재전달 없음
- best effort: 메모리 queue
- outbox: DB에 저장하고 실패 시 재시도

| 발행 이벤트 | 시점 | 전달 | consumer ID |
|---|---|---|---|
| `identity.nickname-changed` | 닉네임 저장 커밋 후 | sync in-process | `world.nickname-changed` |
| `identity.avatar-changed` | 아바타 저장 커밋 후 | sync in-process | `world.avatar-changed` |
| `identity.user-deleting` | 계정 삭제 트랜잭션의 커밋 전 | sync in-process | `studio.owner-deleting` |
| `identity.user-deleted` | 계정 삭제 커밋 후 공간·음성 제거 | sync in-process | `world.user-deleted`, `voice.user-deleted` |
| `identity.user-deleted-before-sessions` | 계정 삭제 후 session/family 정리 전 | sync in-process | `bulletin.user-deleted` |
| `identity.user-deleted-cleanup` | 계정 삭제 후 BC별 잔여 데이터 정리 | sync in-process | `studio.events-owner-deleted`, `studio.application-deleted`, `studio.member-deleted`, `track.user-deleted`, `social.blocks-deleted`, `social.account-deleted`, `social.messages-deleted`, `notification.user-deleted` |
| `identity.account-deleted` | 계정 삭제와 같은 DB 트랜잭션 | outbox | `identity.socket-account-deleted` |

| 구독 이벤트 | 전달 | consumer |
|---|---|---|
| `identity.account-deleted` | outbox | [identity.socket-account-deleted](identity-api/src/main/java/com/jeeklee/loft/identity/api/event/AccountDeletedListener.java) |

전달 보장과 계약 검증은 [support/event](../../shared/support/event/README.md)와 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)에 정리했습니다.

## 설계

### JWT 발급과 검증 분리

identity가 계정을 읽고 JWT와 refresh family를 발급합니다. support/security는 검증만 하고 BC를 호출하지 않습니다. 요청마다 DB를 조회하지 않는 대신, 역할 변경이나 탈퇴는 access token이 만료되거나 refresh에서 다시 검사할 때 HTTP 요청에 반영됩니다. ([ADR-0053](../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md))

### Refresh token rotation과 재사용 탐지

refresh에 성공할 때마다 새 token을 발급하고 Redis에는 digest만 저장합니다. 직전 token이 짧은 유예 시간 안에 다시 오면 경합으로 보고 409를 반환합니다. 유예 시간 밖에서 재사용이 확인되면 family 전체를 폐기합니다. 성공 응답이 유실되어 새 token을 받지 못했다면 다시 로그인해야 합니다. ([ADR-0053](../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md))

### TEMP token

TEMP는 온보딩을 마치지 않은 계정에 발급하는 별도 token kind입니다. 닉네임·아바타 설정에 필요한 경로만 허용하고, refresh로 ACCESS token을 받을 수 없습니다. ([ADR-0009](../../../../docs/adr/0009-identity-sessions-and-login.md))

## 모듈 구조

| 모듈 | 역할 |
|---|---|
| [identity-api](identity-api) | Controller·WebSocket handler·event listener, primitive 타입의 internal API. 자기 app을 호출 |
| [identity-app](identity-app) | Use case, transaction, inbound/outbound port |
| [identity-domain](identity-domain) | Domain model과 불변식 |
| [identity-infra](identity-infra) | Persistence, 외부 서비스, 다른 BC 호출을 맡는 outbound adapter |

모듈 간 의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 주요 클래스

1. [MeController](identity-api/src/main/java/com/jeeklee/loft/identity/api/controller/MeController.java)
2. [User](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/User.java)
3. [TokenIssuance](identity-app/src/main/java/com/jeeklee/loft/identity/application/service/TokenIssuance.java)
4. [RedisRefreshFamilies](identity-infra/src/main/java/com/jeeklee/loft/identity/infrastructure/repository/RedisRefreshFamilies.java)
5. [AuthController](identity-api/src/main/java/com/jeeklee/loft/identity/api/auth/AuthController.java)

빌드와 테스트 명령은 [Server README](../../README.md)에 있습니다.
