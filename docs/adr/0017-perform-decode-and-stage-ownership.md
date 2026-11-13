# ADR-0017: perform 싱크는 decode 방식, 무대는 world, 수명주기는 playback

> 가사 관련 결정은 [ADR-0023](0023-lyrics-removed.md)으로 일부 대체됨 (superseded in part by ADR-0023).
- 상태: 승인
- 날짜: 2026-11-05
- 근거: M6 사용자 결정, S1 실측, R2/R3/R20–R23

## 결정

world 는 작업실별 메모리 무대(공연자·복귀 자리·부스 잠금·토크백·비대칭 듣기)를 소유한다. playback 은 곡 타임라인·시작/종료·청중 D boost 를 소유한다. PLAYING 커밋 직후 1.5초 준비 시간에 world-app PerformStage 의 begin 을 큐에 넣고, 곡이 멈추는 모든 경로에서 end 를 큐에 넣는다. 월드 액터는 playback/DB/I/O 를 기다리지 않는다. StageMove 는 공연자에게 직접 전달하고 클라이언트 이동 예측을 초기화한다.

perform 업로드의 반주는 WebCodecs mp3 정밀 플레이어를 쓴다. 공연자 D=0, 청중 D=그 곡의 고정 delay 이며 반주와 음성 링이 동일한 가변 SongAnchor 를 읽는다. getOutputTimestamp 기반 매핑, LAME 지연+실측 Chromium 디코더 지연 529 샘플 정규화, 기준점의 양방향 이동을 함께 적용한다.

공연자는 보정 지연을 뺀 곡 위치를 Opus padding 에 싣는다. 청중은 WebCodecs 로 디코드해 자기 반주의 AudioWorklet 링 위치에 놓는다. 이미 지난 목소리는 버리고 곡 중간 위치를 움직이지 않는다. 다음 곡 경계에서만 D 를 조정한다. 보고는 매 5초 또는 늦음/p01<120 때 일찍, 보고자당 최소 4초, 누적 창이며 곡 끝 보고는 없다.

WebCodecs 출력은 제출 순서 FIFO 로 입력 메타데이터와 대응하고 타임스탬프를 검산한다(R30). 네이티브 디코더가 입력보다 1μs 작게 반올림할 수 있으므로 정확한 정수 타임스탬프를 Map 키로 삼아 유효 PCM 을 조용히 버리지 않는다. 비정상 대응은 카운트한 resync 로 드러낸다. 이 규칙은 mp3 정밀 플레이어에도 적용한다.

일반 NetEq 경로는 유지하고 정렬이 활성인 공연자만 게인 0 으로 둔다. 디코더 실패 시 정렬 링을 끄고 일반 음성으로 되돌린다. 개인 음소거·차단·월드 단절은 링에도 적용한다. voice 세션의 공통 mic lease 가 perform/talkback 중첩과 이전 마이크 상태 복원을 소유한다.

## 대가와 검증 범위

사이트 진입은 core API만 검사하고, 공연·음성·공연 청취는 기능별로 판정한다(ADR-0021). 청중은 legacy encoded stream 또는 RTCRtpScriptTransform을 사용하며, 정렬이 불가능하면 일반 mp3/NetEq로 듣는다. encoded stream 변환은 perform 플래그 뒤에 있으며 E2EE 와 함께 쓰지 않는다. padding 에 비영 값을 쓰는 것은 RFC 6716 인코더 MUST 위반이다. SFU 가 도장을 지우면 해당 프레임은 링에서 제외한다. RTP ↔ 곡 위치 데이터 채널 방식은 향후 대안이다.

S1 의 공연자 반주+목소리 혼합 방식은 상향 손실이 반주까지 깨뜨리고 시작 시 목소리가 빠져 채택하지 않았다. 합성 가수의 실제 서버+LiveKit 최종 믹스 p95 ≤30ms 검증과 수치는 [S1 M6 측정](../spikes/S1-perform-sync.md), [부하 스모크](../load-smoke.md)에 둔다. 음향 루프백 보정과 USB/내장 마이크, 유선/Bluetooth 실기기 정확도는 별도 확인 대상이다. 재시작하면 메모리 무대는 닫히고 곡은 playback 재시작 정책을 따른다.

## 보정 (2026-11-14, M21 P2): 출력 시계 한 번의 튐은 기준점을 옮기지 않는다

SongAnchor 의 기준점은 두 부분의 합이다. 출력 부분 `contextTime − performanceTime`(`getOutputTimestamp`)과 서버 부분(주입한 시계 + 시계 오프셋 추정)이다. Firefox 는 `{ currentTime − outputLatency, performance.now() }` 를 돌려주므로 오디오 그래프 한 반복이 늦으면 그 도장 하나가 멈춘 만큼(수십 ms, 라이브 기록에서 약 20–65ms) 이르게 읽히고 다음 반복에서 원래대로 돌아온다. 라이브 perform(Firefox 청중, 4코어 제한)에서 이 도장이 기준점을 옮겼다가 약 0.13–0.22초 뒤 되돌렸고, 앞으로 옮길 때마다 정밀 mp3 플레이어가 그 구간을 건너뛰어 박자 하나가 빠졌다.

그래서 출력 부분은 **서로 다른 출력 도장 최근 셋의 중앙값**으로 쓴다. 같은 `contextTime` 을 다시 읽은 것은 새 도장이 아니다. 한 도장짜리 튐은 기준점을 옮기지 않고, 지속되는 출력 시계 이동은 다음 새 도장(약 100ms 뒤 pump 한 번)에서 옮긴다. 서버 부분(시계 오프셋 재추정)은 잡음 섞인 읽기가 아니므로 지금처럼 바로 반영한다. 한계: 걸러지는 것은 한 도장짜리 튐뿐이다. 연속 두 도장이 늦은(약 pump 한 번보다 긴) 멈춤은 걸러지지 않는다. 창은 첫 도장 하나로 시작하므로 첫 도장이 늦은 것이었다면 바로잡는 데 pump 한 번이 더 든다(이동 한 번, 왕복 아님). 탭이 다시 보이면(`PlaybackSession.visibilityChanged(true)` → `refreshAnchor("visible")`) 창을 비우고 새로 시작한다. 숨기 전 도장은 지금의 출력 시계를 말해 주지 않으므로 보인 뒤 첫 도장 하나로 바로잡는다. 20ms 문턱, 양방향 이동, 반주와 링이 함께 따르는 규칙은 그대로다. 테스트: `apps/web/src/shared/lib/audio/song-anchor.test.ts`(기록한 Firefox 도장).
