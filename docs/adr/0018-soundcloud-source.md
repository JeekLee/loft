# ADR-0018: SoundCloud 공개 트랙을 키 없이 추가한다

> 가사 관련 결정은 [ADR-0023](0023-lyrics-removed.md)으로 일부 대체됨 (superseded in part by ADR-0023).
- 상태: 승인
- 날짜: 2026-11-05
- 근거: M9 계획 Task S1a, 판정 R5–R8·R16·R19

## 결정

플래너가 실제 Galaxy 휴대폰에서 화면을 끄고도 SoundCloud 음악이 이어지는 것을 확인했다. Android 백그라운드 재생을 위해 작업실 큐와 1층 홀에 SoundCloud 링크 출처를 추가한다. YouTube는 이 단계에서 유지하고 S2에서 코드와 저장된 항목을 제거한다.

서버는 API 키 없이 공개 oEmbed를 호출한다. 공개 트랙 permalink만 허용하고 모바일·www 호스트는 soundcloud.com으로 정규화한다. 짧은 on.soundcloud.com 링크는 서버가 리다이렉트 한 번만 받아 같은 규칙으로 목적지를 다시 검사한다. 사용자 페이지·세트·비공개·시크릿 링크는 거절한다. oEmbed html은 전체가 URL 인코딩된 문자열이 아니므로 iframe src의 url 파라미터만 디코딩한다. 그 안의 숫자 트랙 id를 sourceRef에, 정규 permalink를 sourceUrl에 저장한다. 제목은 oEmbed 제목 끝의 ` by <author_name>`을 저자 앞뒤 공백 제거·대소문자 무시로 정확히 일치할 때 한 번만 제거한 뒤 `<author_name> - <title>`이며 저자가 비면 제목만 쓴다. 기존 제목 길이 한도로 자른다(R19). 썸네일은 oEmbed 값을 쓴다.

연결·응답 본문 전체에 3초 제한을 두며 자동 리다이렉트와 재시도는 하지 않는다(기존 키 없는 YouTube oEmbed와 동일). 짧은 링크는 해석과 oEmbed에 각각 한 번이므로 최악 약 6초다. 401·403·404 또는 트랙 id 없음은 PLY-014 "이 링크는 추가할 수 없어요", 시간 초과·5xx·I/O는 PLY-015 일시 오류다. 테스트는 설정 가능한 엔드포인트와 가짜 HTTP 서버를 쓴다.

길이는 추가하는 브라우저의 위젯이 측정해 durationMs로 보낸다. 서버는 필수 값이며 1초–20분인지 검사한다. 키 없는 서버는 Go+ 미리듣기 여부를 알 수 없으므로 추가하는 클라이언트가 SNIP 또는 전체 길이보다 1초 초과 짧은 미리듣기를 거절한다. 듣는 쪽이 미리듣기를 받으면 안내하고 다음 곡까지 조용히 기다린다(R6, R22: 1초 이내 차이는 허용). perform은 LRC가 있는 업로드 mp3 전용이다.

웹은 SoundCloud 위젯을 **모든 플랫폼에서 숨긴 오디오 엔진**으로만 쓴다(M13 사용자 결정, R12; M9의 보이는 위젯·클릭 가림막 결정을 대체). iframe은 320×166 표면을 유지하며 opacity 0·clip-path로 가린다. display:none·visibility:hidden·0 크기로 재생 엔진을 제거하지 않는다. pointer-events:none, tabindex=-1, aria-hidden, inert로 포인터와 키보드·보조기술 접근을 막는다. 단일 iframe과 다음 곡 widget.load, 문서가 보이는 동안만 세는 READY/PLAY 타임아웃, recover(), 기존 소리 켜기를 유지하며 위젯 UI를 드러내는 흐름은 두지 않는다.

Loft 카드가 커버·제목·아티스트·진행·로컬 컨트롤을 담당한다. 저장한 oEmbed 제목을 첫 ` - `에서 저자와 제목으로 나누고, 저장 썸네일·원문 permalink를 우선한다. getCurrentSound의 저자·커버·permalink는 부족한 메타데이터만 보완하며 재생 타임라인에는 관여하지 않는다. 위젯 커버는 HTTPS i1.sndcdn.com만 쓴다. 지금 재생과 휴대폰 미니 플레이어에는 직접 그린 인라인 구름 SVG와 “SoundCloud에서 듣기” 원문 링크(새 탭, rel=noopener noreferrer)를 보인다. 이미지 확대는 일반 보간, DOM 글꼴은 Pretendard다. Media Session에도 같은 Loft 제목·저자·커버를 공급한다. 큐 추가 미리보기 역시 위젯은 길이 측정만 하고 같은 Loft 카드와 출처 링크로 표시한다.

별도 서버 author 필드는 추가하지 않는다. 홀은 관리자가 같은 링크·측정 길이 또는 자신의 mp3를 추가하며 신규 기본 곡은 없다. 기존 YouTube 시더 제거는 S2에서 한다(R16).

## 대가

길이를 서버가 독립적으로 확인할 수 없고 수정된 클라이언트가 잘못된 길이나 미리듣기를 넣을 수 있다. 서버의 길이 범위·권한·기존 큐 제한은 유지한다. oEmbed 장애는 업로드 재생에 영향을 주지 않는다. 업로드의 비공개 읽기 주소는 여전히 HTTP 청중 확인 뒤에만 반환한다.
