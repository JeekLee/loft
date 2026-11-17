# ADR-0017: perform 싱크는 decode 방식, 무대는 world, 수명주기는 playback

> 가사 관련 결정은 [ADR-0023](0023-lyrics-removed.md)으로 일부 대체됨 (superseded in part by ADR-0023).
- 상태: 승인
- 날짜: 2026-11-05
- 근거: M6 사용자 결정, S1 실측, R2/R3/R20–R23

## 결정

world 는 작업실별 메모리 무대(공연자·복귀 자리·부스 잠금·토크백·비대칭 듣기)를 소유한다. playback 은 곡 타임라인·시작/종료·청중 D boost 를 소유한다. PLAYING 커밋 직후 1.5초 준비 시간에 world-app PerformStage 의 begin 을 큐에 넣고, 곡이 멈추는 모든 경로에서 end 를 큐에 넣는다. 월드 액터는 playback/DB/I/O 를 기다리지 않는다. StageMove 는 공연자에게 직접 전달하고 클라이언트 이동 예측을 초기화한다.

perform 업로드의 반주는 WebCodecs mp3 정밀 플레이어를 쓴다. 공연자 D=0, 청중 D=그 곡의 고정 delay 이며 반주와 음성 링이 동일한 가변 SongAnchor 를 읽는다. getOutputTimestamp 기반 매핑(Firefox 는 출력 지연 없이, 아래 2026-11-17 보정), LAME 지연+실측 Chromium 디코더 지연 529 샘플 정규화, 기준점의 양방향 이동을 함께 적용한다.

공연자는 보정 지연을 뺀 곡 위치를 Opus padding 에 싣는다. 청중은 WebCodecs 로 디코드해 자기 반주의 AudioWorklet 링 위치에 놓는다. 이미 지난 목소리는 버리고 곡 중간 위치를 움직이지 않는다. 다음 곡 경계에서만 D 를 조정한다. 보고는 매 5초 또는 늦음/p01<120 때 일찍, 보고자당 최소 4초, 누적 창이며 곡 끝 보고는 없다.

WebCodecs 출력은 제출 순서 FIFO 로 입력 메타데이터와 대응하고 타임스탬프를 검산한다(R30). 네이티브 디코더가 입력보다 1μs 작게 반올림할 수 있으므로 정확한 정수 타임스탬프를 Map 키로 삼아 유효 PCM 을 조용히 버리지 않는다. 비정상 대응은 카운트한 resync 로 드러낸다. 이 규칙은 mp3 정밀 플레이어에도 적용한다.

일반 NetEq 경로는 유지하고 정렬이 활성인 공연자만 게인 0 으로 둔다. 디코더 실패 시 정렬 링을 끄고 일반 음성으로 되돌린다. 개인 음소거·차단·월드 단절은 링에도 적용한다. voice 세션의 공통 mic lease 가 perform/talkback 중첩과 이전 마이크 상태 복원을 소유한다.

## 대가와 검증 범위

사이트 진입은 core API만 검사하고, 공연·음성·공연 청취는 기능별로 판정한다(ADR-0021). 청중은 legacy encoded stream 또는 RTCRtpScriptTransform을 사용하며, 정렬이 불가능하면 일반 mp3/NetEq로 듣는다. encoded stream 변환은 perform 플래그 뒤에 있으며 E2EE 와 함께 쓰지 않는다. padding 에 비영 값을 쓰는 것은 RFC 6716 인코더 MUST 위반이다. SFU 가 도장을 지우면 해당 프레임은 링에서 제외한다. RTP ↔ 곡 위치 데이터 채널 방식은 향후 대안이다.

S1 의 공연자 반주+목소리 혼합 방식은 상향 손실이 반주까지 깨뜨리고 시작 시 목소리가 빠져 채택하지 않았다. 합성 가수의 실제 서버+LiveKit 최종 믹스 p95 ≤30ms 검증과 수치는 [S1 M6 측정](../spikes/S1-perform-sync.md), [부하 스모크](../load-smoke.md)에 둔다. 음향 루프백 보정과 USB/내장 마이크, 유선/Bluetooth 실기기 정확도는 별도 확인 대상이다. 재시작하면 메모리 무대는 닫히고 곡은 playback 재시작 정책을 따른다.

## 보정 (2026-11-14, M21 P2): 출력 시계 한 번의 튐은 기준점을 옮기지 않는다

SongAnchor 의 기준점은 두 부분의 합이다. 출력 부분 `contextTime − performanceTime`(`getOutputTimestamp`)과 서버 부분(주입한 시계 + 시계 오프셋 추정)이다. Firefox 는 `{ currentTime − outputLatency, performance.now() }` 를 돌려주므로 오디오 그래프 한 반복이 늦으면 그 도장 하나가 멈춘 만큼(수십 ms, 라이브 기록에서 약 20–65ms) 이르게 읽히고 다음 반복에서 원래대로 돌아온다. 라이브 perform(Firefox 청중, 4코어 제한)에서 이 도장이 기준점을 옮겼다가 약 0.13–0.22초 뒤 되돌렸고, 앞으로 옮길 때마다 정밀 mp3 플레이어가 그 구간을 건너뛰어 박자 하나가 빠졌다.

그래서 출력 부분은 **서로 다른 출력 도장 최근 셋의 중앙값**으로 쓴다. 같은 `contextTime` 을 다시 읽은 것은 새 도장이 아니다. 한 도장짜리 튐은 기준점을 옮기지 않고, 지속되는 출력 시계 이동은 다음 새 도장(약 100ms 뒤 pump 한 번)에서 옮긴다. 서버 부분(시계 오프셋 재추정)은 잡음 섞인 읽기가 아니므로 지금처럼 바로 반영한다. 한계: 걸러지는 것은 한 도장짜리 튐뿐이다. 연속 두 도장이 늦은(약 pump 한 번보다 긴) 멈춤은 걸러지지 않는다. 만들 때는 기준점이 아직 없어 창이 첫 도장 하나로 시작하므로, 첫 도장이 늦은 것이었다면 바로잡는 데 pump 한 번이 더 든다(이동 한 번, 왕복 아님). 탭이 다시 보이면(`PlaybackSession.visibilityChanged(true)` → `refreshAnchor("visible")`) 숨기 전 도장을 버린다. 그 도장은 지금의 출력 시계를 말해 주지 않는다. 대신 창을 **지금 기준점의 출력 부분 두 개**로 채운다. 그래서 보인 뒤 첫 도장 하나는 늦은 것이든 아니든 기준점을 옮기지 않는다. 탭 복귀 때마다 늦은 첫 도장이 앞으로 옮겼다 되돌리는 왕복이 생기지 않는다(M21 최종 리뷰 I2). 숨은 동안 출력 시계가 정말 옮겨졌다면 보인 뒤 두 번째 새 도장(pump 한 번 뒤, 약 100ms)에서 한 번 옮긴다. 20ms 문턱, 양방향 이동, 반주와 링이 함께 따르는 규칙은 그대로다. 테스트: `apps/web/src/shared/lib/audio/song-anchor.test.ts`(기록한 Firefox 도장).

## 보정: 연속 디코더는 워커에서 (2026-11-14, M21 P3)

청중 정렬 링의 Opus 디코더와 정밀 mp3 플레이어의 반주 디코더는 메인 스레드가 아니라 전용 워커에서 돈다. 둘 다 같은 `shared/lib/webcodecs` 의 `createAudioDecoder`(워커 `audio-decoder.worker.js`)를 쓴다. Chromium 의 오디오 디코더는 디코드 요청을 하나씩만 진행하고 패킷마다 소유 스레드의 이벤트 루프 한 바퀴가 필요하다. 그래서 메인 스레드 작업 큐 한 바퀴가 패킷 길이(Opus 20ms, mp3 26ms)를 넘으면 처리량이 실시간 아래로 떨어지고 밀린 양이 줄지 않는다. 느린 기기에서는 목소리가 늦어 링에서 버려지고 메타데이터 128개에서 `PRF-decode: backlog` 로 링이 꺼졌다. 반주도 예약 여유가 0 이 되어 늦은 PCM 이 버려졌다. 측정값은 다음과 같다.

- 라이브 4코어(taskset 10-13): 링 `decodeQueueSize` 0 → 106, 반주 100–200, 늦게 버린 반주 조각 238개.
- 결정적 재현(`e2e/perform-decoder-load.spec.ts`, 48ms 작업 큐): 메인 디코더는 Opus 301 중 125, mp3 308 중 167만 냈다. 워커는 Opus 최대 9, mp3 최대 7 밀렸다.

R30 규칙은 그대로다.

- 입력 메타데이터는 제출 순서 FIFO 이고 출력 타임스탬프를 검산한다.
- 워커는 디코드 순서대로 PCM 평면을 넘긴다. 링 위치와 반주 예약은 메인 스레드에서 같은 SongAnchor 로 정한다(기준점 이동과 같은 순서).
- 워커 실패(구성·디코드·워커 오류)는 디코더 실패와 같다. 링은 NetEq 로, 반주는 미디어 요소로 되돌린다. 오류를 삼키지 않는다.
- 닫힌(교체된) 디코더의 늦은 출력은 전달되지 않는다.
- 워커는 디코더와 수명이 같다. 정지·탐색·기준점 재정렬·곡 변경·퇴장·언마운트에서 닫혀 종료되고, 세션에 남지 않는다.

비용: 정밀 mp3 플레이어의 `realignDecoder` 는 기준점 이동(20ms 초과)·탐색·곡 변경마다 디코더를 닫고 새로 만든다. 워커가 디코더와 수명이 같으므로 그때마다 워커를 종료하고 새 `Worker` 를 띄운다. 새 워커가 모듈을 읽고 구성을 마칠 때까지 디코더는 `pending` 이고, 받은 명령은 쌓았다가 같은 순서로 다시 보낸다. 그동안 디코드가 늦어지므로 부하 아래에서 재정렬 뒤 다시 들리기까지의 시간에 워커 시작 시간이 더해진다. 라이브 측정 표본에도 `pending` 한 번이 측정 3곳에서 보였다(허용한 이동 뒤). P2 로 이동이 드물어져 지금은 받아들인다. 후속 후보: 워커를 다시 쓰는 `reset` 명령(워커 안의 `AudioDecoder` 만 닫고 다시 구성)으로 시작 지연과 `pending` 구간을 없앤다.

워커에 `AudioDecoder` 가 없거나 워커를 띄울 수 없으면, 먼저 받은 명령을 같은 순서로 메인 스레드 디코더에서 다시 실행한다(같은 계약). 이 대체는 이 보정이 피하려는 경로이므로 조용히 하지 않는다. `audio_decoder_main_thread`(이유 `unsupported`·`worker_failed`·`constructor_threw`)를 기록하고, 디코더 스레드를 링 통계(`decoderThread`)와 재생 진단(`__loftPlayback.decoderThread()`)에 보인다. 라이브 perform 측정은 둘 다 `worker` 인지 확인한다. Chromium 156·Firefox 157·WebKit 27.2(Playwright)는 모두 워커에서 Opus·mp3 를 지원한다. 공연자 쪽 잠금 보정의 짧은 디코드와 코덱 지연 측정은 메인 스레드에 남는다.

## 보정: Firefox 는 출력 지연을 읽지 않는다 (2026-11-17, M22 FX4 #577, KI-066)

Firefox(Gecko) 에서는 SongAnchor 의 출력 부분을 `getOutputTimestamp()` 가 아니라 `currentTime − performance.now()/1000` 으로 쓴다. Firefox 의 도장 `{ currentTime − outputLatency, performance.now() }` 에서 `− outputLatency` 만 뺀 값이다. 보정 추정(`estimateLatency`, 루프백 측정이 없을 때)도 Firefox 에서는 `outputLatency` 를 더하지 않는다. 판정은 UA 문자열이 아니라 Gecko 에만 있는 `mozInnerScreenX` 로 한다(`shared/lib/audio/output-clock.ts` 의 `canReadOutputLatency`·`outputClock`). Chromium 은 그대로 `getOutputTimestamp()` 를 쓴다.

이유: Linux Firefox(cubeb-pulse, AudioIPC 원격 오디오)에서는 그래프마다 첫 출력 지연 읽기가 탭을 영영 멈출 수 있다(KI-066). 그 읽기는 그래프 모니터를 쥔 채 오디오 서버에 동기로 묻는다. 그 순간 서버의 PulseAudio 메인루프가 이 그래프의 렌더 콜백 안에 있으면, 콜백은 그래프 모니터를 기다리고 요청은 메인루프를 기다린다. JS 에서 안전한 때는 없다. 오디오 드라이버가 돌기 전에는 0 을 돌려주고 캐시하지 않기 때문이다. 그래서 읽는 때를 옮기는 방법(시작할 때 미리 읽기, FX4 B안)은 경합을 옮길 뿐이라 채택하지 않았다.

대가(L = 출력 지연, 이 호스트의 PulseAudio/PipeWire-pulse 에서 31ms, Bluetooth A2DP 는 약 100–300ms):

- 청중(Firefox): 반주와 공연자 목소리 링은 같은 기준점으로 놓이므로 둘 다 L 만큼 늦게 들린다. 일정하고 흐르지 않는다. 둘 사이 정렬(perform.spec 과 이 ADR 이 재는 것)은 그대로다. 링의 늦은 조각 여유는 L 만큼 늘어난다. `positionMs()` 가 렌더 위치를 읽으므로 진행 바 등 위치를 따르는 화면이 소리보다 L 앞선다(가사 없음 ADR-0023, 무대·아바타는 곡 위치와 무관). Chromium 청중보다 방 소리를 L 늦게 듣는다. 31ms 는 느껴지지 않고, Bluetooth 의 100–300ms 는 곡에 반응하는 음성 대화에서 느껴질 수 있다(흔한 Bluetooth 입술 싱크 차이 정도).
- 공연자(Firefox): 반주를 L 늦게 듣고 그에 맞춰 부른다. **루프백 측정 보정**이 있으면 도장은 정확하다. 측정이 렌더 시계 왕복 L + I 를 기준점과 무관하게 재므로 L 이 상쇄된다. **추정만** 있으면(`baseLatency + inputLatency`, L 없음) 도장이 L 늦어 청중은 공연자 목소리를 반주보다 L 늦게 듣는다(31ms, Bluetooth 는 100–300ms 로 이 ADR 기준에서 깨진 것). 추정에서 L 을 읽지 않는 것은 이 위험을 받아들인 것이다. 그 읽기 자체가 같은 교착을 일으킬 수 있다.
- 서버·프로토콜·Chromium 경로는 바뀌지 않는다.

검증: `output-clock.test.ts`, `storage.test.ts`(Firefox 추정은 `outputLatency` 를 읽지 않음), 라이브 `perform.spec.ts` 의 Firefox 페이지가 `AudioContext` 의 `getOutputTimestamp`·`outputLatency` 를 한 번도 부르지 않는다는 단언. 다시 볼 때: Firefox 가 AudioIPC 의 동기 지연 조회를 고치면(그래프 모니터 밖에서 묻거나 비동기로) Firefox 도 `getOutputTimestamp()` 로 돌아가 L 을 되찾는다.
