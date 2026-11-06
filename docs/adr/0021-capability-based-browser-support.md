# ADR-0021: 기능별 브라우저 지원

- 상태: 승인
- 날짜: 2026-11-06
- 대체: [ADR-0016](0016-chromium-only.md)
- 근거: M13 iPhone 지원, 판정 R1·R2·R3·R5

## 배경

공연의 encoded stream 요구를 사이트 전체에 적용하면 iPhone Safari와 Firefox에서 로그인조차 할 수 없다. iOS 18.7 Safari에는 `RTCRtpScriptTransform`, WebCodecs, AudioWorklet이 있으며 일반 음성과 음악도 가능하다. 공연 송신은 검증한 Chromium 경로를 유지하면서 기능별로 지원 범위를 나눈다.

## 결정

`shared/lib/browser-support.ts`의 주입 가능한 `detectBrowserSupport(globals)`가 네 등급과 각 등급의 `supported`, `missing` API 목록을 반환한다. UA 문자열이나 브라우저 이름으로 판정하지 않는다.

| 등급 | 필요한 API | 없을 때 |
|---|---|---|
| core | WebSocket, AudioContext | 라우터·providers 전에 전체 안내, 로그인·API·소켓 시작 안 함 |
| voice | RTCPeerConnection, navigator.mediaDevices.getUserMedia | 음성 자리에 안내, LiveKit 세션 생성 안 함 |
| performListen | receiver createEncodedStreams 또는 RTCRtpScriptTransform, AudioDecoder, AudioWorkletNode | 일반 NetEq 음성 + 일반 mp3, 정렬 보장 없음 안내 |
| perform | sender와 receiver createEncodedStreams, AudioDecoder, AudioWorkletNode | 공연 표시를 비활성화하고 안내, M9의 휴대폰 제한과 함께 적용 |

`performListen.path`는 `"encoded-streams" | "script-transform" | null`이다. 두 API가 모두 있으면 기존 encoded-streams 경로를 우선한다. 코덱 지원 여부와 실행 중 실패는 오디오 어댑터가 검사하고 기존 fallback으로 내려간다.

Chromium 공연 송신·수신은 기존 경로를 유지한다. LiveKit의 PC 단위 `encodedInsertableStreams`는 perform 플래그가 켜지고 sender와 receiver 모두 legacy API가 있을 때만 설정한다. 표준 변환은 legacy 수신 API가 없는 청중에게만 사용하며 이 플래그는 끈다(KI-019). 일반 음성은 플래그 없이도 연결된다.

## 대가와 검증 범위

Firefox와 Safari에서 로그인·걷기·듣기·말하기가 가능하지만 공연하기는 PC Chromium API 경로에 한정된다. API 존재가 코덱이나 실기기 정렬 품질을 보장하지는 않는다. 두 수신 경로를 유지해야 하며 실패하면 정렬 없이 듣게 된다.

Playwright WebKit 프로젝트는 `LOFT_E2E_WEBKIT=1`로만 켠다. 이 Linux 호스트는 추출한 라이브러리와 `webkit-env.sh`가 필요하다. WPE에는 `RTCRtpScriptTransform`이 없어 진입·레이아웃·일반 재생 fallback을 검증한다. iPhone의 표준 변환과 백그라운드는 별도 실기기 확인 대상이다.
