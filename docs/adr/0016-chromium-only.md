# ADR-0016: 크롬 계열 전용

- 상태: 대체됨 → [ADR-0021](0021-capability-based-browser-support.md)
- 날짜: 2026-11-05
- 근거: M6 사용자 결정 2, S1 perform 싱크 시제품

## 배경

S1에서 선택한 decode 방식은 WebRTC encoded stream의 Opus 패킷을 읽고 WebCodecs로 디코드한 뒤 AudioWorklet에서 반주와 정렬한다. `createEncodedStreams`에 의존하며 Firefox·Safari는 이 API가 없거나 해당 경로가 검증되지 않았다. 자세한 측정과 제약은 [S1 보고서](../spikes/S1-perform-sync.md)에 있다.

## 결정

Loft 사이트 전체를 Chrome, Edge, Whale, Opera 등 Chromium 계열 전용으로 한다. UA 문자열 대신 아래 네 API가 함수인지 검사한다.

- `RTCRtpSender.prototype.createEncodedStreams`
- `RTCRtpReceiver.prototype.createEncodedStreams`
- `globalThis.AudioDecoder`
- `globalThis.AudioWorkletNode`

하나라도 없으면 라우터와 앱 providers를 만들기 전에 전체 화면 안내만 표시한다. 로그인 버튼, API 요청, 월드 소켓, 음성 세션은 시작하지 않는다. 문구는 i18n으로 관리한다. 완성된 사이트 전체 정책이므로 perform 기능 플래그와 무관하게 적용한다. 테스트와 스토리는 globals를 주입할 수 있으며 운영 UI에는 우회 수단이 없다. 새 필수 브라우저 API는 게이트 목록에도 추가한다.

## 검토한 대안

- 공연자 쪽 믹스 fallback: 다른 브라우저를 위한 별도 오디오 경로가 필요하고 공연 시작·끝·끊김에서 반주 출처 전환을 처리해야 한다. S1 decode 경로 하나에 집중하기 위해 채택하지 않는다.
- UA sniffing: 이름이 같아도 버전·실행 환경에 따라 API가 다를 수 있으며 문자열 위장과 브라우저 목록 유지 비용이 있다. 실제 기능 검사로 대체한다.

## 비용과 한계

Safari·Firefox 사용자는 로그인도 할 수 없으며 지원 범위와 접근성이 줄어든다. Chromium이라도 필수 API가 빠진 환경은 거절된다. 네 함수의 존재가 특정 코덱 지원이나 오디오 정렬 품질까지 보장하지는 않으며 해당 런타임 실패 처리는 perform 구현이 담당한다. Playwright Chromium의 네 API를 검증하고 jsdom은 명시적 주입으로 검사한다. Node 부하 봇은 웹 앱을 로드하지 않으므로 이 게이트의 영향을 받지 않는다.
