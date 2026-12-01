# identity — 계정과 인증

처음 방문한 사용자가 Google로 로그인하고 닉네임과 아바타를 고르는 과정을 담당합니다. 다시 방문했을 때 같은 계정으로 이어지고, 로그아웃이나 토큰 갱신이 일관되게 동작하도록 인증 수명도 관리합니다.

![닉네임과 아바타를 고르는 온보딩](../../../../docs/assets/readme/onboarding.webp)

## 도메인 모델

주요 모델: [User](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/User.java) · [GoogleAccount](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/GoogleAccount.java) · [Nickname](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/Nickname.java) · [AvatarAppearance](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/AvatarAppearance.java) · [OnboardingStep](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/OnboardingStep.java). 아래 연결은 모델의 포함·ID 참조 관계이며 DB 외래 키를 뜻하지 않습니다.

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

주요 불변식: 닉네임과 아바타가 모두 있어야 온보딩 완료입니다. 닉네임 변경 시 태그를 가능한 한 유지하며 stale version 저장은 충돌로 처리합니다. `GoogleAccount`는 로그인 입력이며 `User`는 subject·email 값을 보관합니다.

계정이 다음에 완료해야 할 단계를 보여 줍니다.

```mermaid
stateDiagram-v2
[*] --> NICKNAME : 첫 가입
NICKNAME --> AVATAR : 닉네임 설정
AVATAR --> COMPLETE : 아바타 설정
COMPLETE --> [*] : 공간 입장 가능
```

## HTTP 계약

[OpenAPI](../../runnable/server/openapi/loft-api.json)의 공개 operation 요약입니다. 파라미터·응답·오류는 해당 계약과 `identity-api`의 API interface에서 확인합니다. `/api/admin/**`는 관리자용입니다.

| 메서드 | 경로 | 목적 | 호출자 | operationId |
|---|---|---|---|---|
| `GET` | `/api/auth/csrf` | CSRF 쿠키 준비 | anonymous | `getCsrf` |
| `POST` | `/api/auth/refresh` | 로그인 토큰 갱신 | anonymous (refresh cookie·CSRF) | `refreshAuth` |
| `POST` | `/api/logout` | 로그아웃 | anonymous (refresh cookie·CSRF) | `logout` |
| `DELETE` | `/api/me` | 계정 탈퇴 | user | `deleteMe` |
| `GET` | `/api/me` | 내 계정 조회 | TEMP / user | `getMe` |
| `PUT` | `/api/me/avatar` | 아바타 설정 | TEMP / user | `setAvatar` |
| `PUT` | `/api/me/nickname` | 닉네임 설정 | TEMP / user | `setNickname` |
| `GET` | `/oauth2/authorization/google` | Google 로그인 시작 | anonymous | `loginWithGoogle` |

소유권·입장 여부 등 추가 업무 권한은 각 operation에서 검사합니다. `user`는 ACCESS 인증 사용자, `TEMP`는 온보딩 중인 사용자입니다.

## 실시간 메시지

자체 protobuf 메시지는 없습니다. 계정 삭제 사실을 받은 API 소비자가 해당 사용자의 소켓을 닫습니다.

이 context가 등록한 protobuf inbound route와 자체 outbound 메시지는 없습니다.

wire 정의는 [protocol](../../../../packages/protocol/README.md), 공통 transport는 [support/realtime](../../shared/support/realtime/README.md)를 참조합니다.

## 이벤트

producer가 발행하는 cross-context 사실을 정리합니다. sync in-process는 같은 프로세스에서 직접 호출하며 재시작 후 재전달하지 않습니다. best effort는 메모리 queue를, outbox는 DB 저장과 재시도를 사용합니다.

| 이름 | 발행 시점 | 전달 | 소비자 ID |
|---|---|---|---|
| `identity.nickname-changed` | 닉네임 저장 커밋 후 | sync in-process | `world.nickname-changed` |
| `identity.avatar-changed` | 아바타 저장 커밋 후 | sync in-process | `world.avatar-changed` |
| `identity.user-deleting` | 계정 삭제 트랜잭션의 커밋 전 | sync in-process | `studio.owner-deleting` |
| `identity.user-deleted` | 계정 삭제 커밋 후 공간·음성 제거 | sync in-process | `world.user-deleted`, `voice.user-deleted` |
| `identity.user-deleted-before-sessions` | 계정 삭제 후 session/family 정리 전 | sync in-process | `bulletin.user-deleted` |
| `identity.user-deleted-cleanup` | 계정 삭제 후 BC별 잔여 데이터 정리 | sync in-process | `studio.events-owner-deleted`, `studio.application-deleted`, `studio.member-deleted`, `track.user-deleted`, `social.blocks-deleted`, `social.account-deleted`, `social.messages-deleted`, `notification.user-deleted` |
| `identity.account-deleted` | 계정 삭제와 같은 DB 트랜잭션 | outbox | `identity.socket-account-deleted` |

| 소비하는 사실 | 전달 | 소비자 · 코드 |
|---|---|---|
| `identity.account-deleted` | outbox | [identity.socket-account-deleted](identity-api/src/main/java/com/jeeklee/loft/identity/api/event/AccountDeletedListener.java) |

상세 보장과 계약 검증은 [support/event](../../shared/support/event/README.md) 및 [ADR-0051](../../../../docs/adr/0051-name-based-integration-events.md)을 참조하세요.

## 설계 포인트

### 발급과 검증의 경계

identity는 계정을 읽고 JWT와 refresh family를 발급합니다. support/security는 검증만 수행해 BC를 호출하지 않습니다. 매 요청 DB 조회를 없애는 대신 역할 변경·탈퇴의 HTTP 반영은 access 만료와 refresh 재검사 시점의 영향을 받습니다. ([ADR-0053](../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md))

### 회전과 경합의 구분

refresh는 성공할 때마다 새 bearer로 바꾸고 Redis에 digest만 남깁니다. 직전 토큰이 짧은 유예 안에 재도착하면 409로 경합을 알리고, 유예 밖의 확인된 재사용은 family를 폐기합니다. 성공 응답을 잃어 새 토큰을 받지 못하면 다시 로그인해야 합니다. ([ADR-0053](../../../../docs/adr/0053-jwt-verification-and-identity-issuance.md))

### 온보딩도 인증의 일부

TEMP는 미완료 계정을 표현하는 별도 token kind입니다. 닉네임·아바타에 필요한 경로만 허용하며 refresh로 일반 access를 발급하지 않습니다. ([ADR-0009](../../../../docs/adr/0009-identity-sessions-and-login.md))

## 하위 모듈

| 모듈 | 책임 |
|---|---|
| [identity-api](identity-api) | HTTP·실시간·이벤트 입력, primitive 내부 API, 자기 app 호출 |
| [identity-app](identity-app) | 유스케이스·트랜잭션·입출력 포트 |
| [identity-domain](identity-domain) | 모델·불변식·도메인 규칙 |
| [identity-infra](identity-infra) | 저장·외부 서비스·다른 BC 호출·출력 adapter |

의존 규칙은 [Context Map](../../../../docs/CONTEXT_MAP.md)을 따릅니다.

## 코드 읽기 시작점

1. [MeController](identity-api/src/main/java/com/jeeklee/loft/identity/api/controller/MeController.java)
2. [User](identity-domain/src/main/java/com/jeeklee/loft/identity/domain/model/user/User.java)
3. [TokenIssuance](identity-app/src/main/java/com/jeeklee/loft/identity/application/service/TokenIssuance.java)
4. [RedisRefreshFamilies](identity-infra/src/main/java/com/jeeklee/loft/identity/infrastructure/repository/RedisRefreshFamilies.java)
5. [AuthController](identity-api/src/main/java/com/jeeklee/loft/identity/api/auth/AuthController.java)

빌드·검증은 [Server README](../../README.md)을 참조하세요.
