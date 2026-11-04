---
name: loft-art
description: Use when creating or changing pixel art, tilesets or maps
---

# loft-art

출처: 설계 문서 §4, §9, §14.7 (`docs/superpowers/specs/2026-11-04-loft-design.md`), ADR-0007. 세부 계약은 `packages/art/README.md` 가 원본이다. 이 스킬은 규칙과 계약의 요약이다.

## 경로

- `packages/art` — 생성기(Python 3.12 + Pillow, `uv` 프로젝트). `package.json` 이 없어 pnpm 이 건드리지 않는다.
- 생성물(커밋한다, 손으로 고치지 않는다):
  - `apps/web/public/assets/art/` — `avatar/<layer>/<option>.png`, `avatar/avatar-manifest.json`, `tiles/interior.png`, `fixtures/*.png`, `props/{lpbar,studio}/*.png`, `palette.png`
  - `maps/tilesets/*.tsj` — `interior`(격자), `fixtures`·`lpbar`·`studio`(이미지 모음)
  - `maps/conformance/<map>.walk.json` — 맵별 걷기 적합성 벡터
- 원본(사람이 편집): `maps/hall-1f.tmj`, `maps/floor-template.tmj`, `maps/studio.tmj`
- 설계 문서용 맵 합성: `docs/superpowers/specs/assets/map-{hall-1f,floor-template,studio}.png` (`preview --docs` 생성물)
- 승인된 참고 이미지: `character-sheet.png`(캐릭터), `layout-options.png`(화면 배치), `studio-scene.png`(작업실 시제품)

## 명령

`packages/art` 에서 실행한다.

```sh
uv sync
uv run loft-art build                 # 모든 생성물을 레포에 쓴다
uv run loft-art build --check         # 쓰지 않는다. missing/different/stale/renumbered 면 exit 1
uv run loft-art validate-maps         # maps/*.tmj 규칙 검사
uv run loft-art render-map ../../maps/hall-1f.tmj /tmp/hall.png --scale 3 [--debug]
uv run loft-art preview [--docs]      # 미리보기 페이지(아래), --docs 는 설계 문서 맵 PNG 도
uv run pytest
uv run ruff check && uv run ruff format --check
```

- 아트를 바꾼 커밋은 위 검사가 모두 통과해야 한다. 루트 `pnpm test`·CI 에는 아직 없다(TD-004).
- **`build` 는 `apps/web/public/assets/art/`, `maps/tilesets/`, `maps/conformance/` 를 소유한다.** 생성기가 만들지 않는 파일은 지운다(`--check` 는 `stale` 로 보고). 거기에 손으로 만든 파일을 두지 않는다.
- 비교는 바이트 단위다. 같은 입력이면 같은 PNG 다(시계·시드 없는 난수·메타데이터 없음). Pillow 는 `uv.lock` 으로 고정한다. Pillow 빌드가 다르면 `--check` 가 거짓 실패할 수 있다(R13).
- `render-map --debug` 는 Pillow 기본 글꼴을 써서 빌드마다 바이트가 다를 수 있다. 커밋하거나 바이트 비교하지 않는다.

## 미리보기

- `uv run loft-art preview` → `packages/art/preview/out/index.html`(git 무시). 파일을 브라우저로 바로 연다(서버·네트워크 없음). 커밋된 생성물을 읽으므로 `build` 를 먼저 한다.
- 내용: 세 맵(3×, 일반 + debug), 아바타 선택기(모든 조합, 4방향 × 걷기·앉기·노래 애니메이션), 축별 띠·머리 스타일 × 색 격자·합성 시트, 타일셋 접촉 시트(id, `name`, 종류, 크기, 발자국, 플래그), 팔레트, 용량 표.
- 맵을 바꾸면 `uv run loft-art preview --docs` 로 설계 문서 PNG 를 다시 만든다. 안 하면 `tests/test_preview.py` 가 실패한다.

## 규칙

- 스타일은 **ZEP 같은 픽셀아트**. (결정)
- **코드로 직접 도트를 찍는다**(Python + Pillow). AI 이미지 생성은 쓰지 않는다. 이유: 프레임 간 일관성이 약하다. (시제품을 보고 확정)
- 모든 아트는 `packages/art` 로 **다시 생성할 수 있어야** 한다. 생성물을 손으로 고치지 않는다. 바꾸려면 생성기를 고치고 `build` 한다.
- **32×32 격자.** 모든 스프라이트는 1× 로 그리고 변의 길이는 32 의 배수다. 아바타 프레임은 정확히 32×32 다.
- **팔레트 하나**(`loft_art/palette.py`): 이름 있는 색, 순서 고정, 덧붙이기만 한다. 팔레트 밖 색이나 반투명 픽셀(알파 0·255 외)은 내보낼 때 오류다. 반투명(유리, 빛)은 엔진 몫이거나 팔레트 색이다.
- **외곽선은 자동 생성**(4-이웃 투명 픽셀에만). 손으로 찍지 않는다.
- **변형은 팔레트 교체**(`recolor.py`)로 만들고, 빌드 때 미리 렌더한다(R9). 런타임 재색칠은 없다.
- **빛은 그림에 넣지 않는다.** 무드등·조명의 빛은 맵의 `light` 객체이고 엔진이 반투명 원형 그라디언트로 얹는다. 램프 스프라이트는 몸체만 그린다.
- **그림자도 그리지 않는다.** 아바타 발밑 그림자는 엔진이 `feet` 앵커 아래에 반투명 타원으로 그린다(R20).
- **동적 글자는 엔진이 그린다**(R7): 층 번호, 작업실 이름, 아바타 이름표. 아트는 빈 판만 준다.
- 설계 문서와 `docs/superpowers/specs/assets/` 에 없는 새 화면 요소는 먼저 묻는다.

## 아트 추가 (생성기 레지스트리)

- `src/loft_art/generators/` 에 모듈을 추가하고 `GENERATORS = [Generator("name", build)]` 를 둔다. `build()` 는 `{레포 상대 경로: bytes}` 를 돌려준다. `_` 로 시작하는 모듈은 도우미라 스캔하지 않는다.
- 출력 경로는 `OUTPUT_ROOTS`(`registry.py`) 안이어야 한다. `cli.py` 는 고치지 않는다.
- PNG 는 `sheet.png_bytes`, JSON 은 `sheet.json_bytes`(키 정렬, indent 2, 끝 줄바꿈)로 쓴다.
- 소품은 `loft_art/props/` 의 계열 모듈에 그리고 `generators/{lpbar,studio}_props.py` 목록 **끝에** 붙인다. 구조물·벽 장식은 `loft_art/interior/` 와 `generators/interior.py`.

## 타일셋 계약

- 격자 타일셋 `interior.tsj`: 32×32 타일. 속성 `name`(고유, 안정), `kind`(`floor`|`wall`), `collides`.
- 이미지 모음 `fixtures.tsj`·`lpbar.tsj`·`studio.tsj`: 스프라이트 하나가 타일 하나. 속성 `name`, `kind`(`fixture`|`prop`|`wall-decor`), `collides`, `footprintW`·`footprintH`(타일 단위, 아래쪽 행 기준 왼쪽 정렬), `wallMounted`(아바타 뒤, y 정렬 안 함), `underlay`(러그, 아바타 아래), `ceiling`(천장에 매단 것), 의자류는 `seat` + `seatFacing`. 문은 `doorState`(`occupied`|`locked`|`empty`).
- **타일 id 는 덧붙이기만 한다.** 맵은 GID 로 타일을 가리킨다. 순서를 바꾸거나 빼면 `build`·`--check` 가 `renumbered` 로 실패하고 아무것도 쓰지 않는다.
- `.tsj` 의 `image` 경로는 `.tsj` 기준 상대 경로다(`../../apps/web/public/assets/art/...`). Tiled 로 바로 열린다(R5).
- 앉는 소품은 모두 `collides: true` 다(R18). 앉기는 상호작용이다.

## 맵 계약

- `maps/*.tmj` 는 **원본 파일**이다(R6). `build` 가 다시 만들지 않는다. **Tiled 로 연다**(외부 타일셋 `tilesets/*.tsj`). 편집 후 `validate-maps`, `build`(적합성 벡터 갱신), `preview --docs` 를 돌린다.
- 32px 직교 맵. 타일 레이어 `floor`, `walls`(작업실은 `glass` 도). firstgid: `interior` 1, `fixtures` 33, `lpbar` 56, `studio` 83.
- `props` 객체 레이어: 타일 객체만, 스프라이트 크기, 왼쪽 아래 기준. 엔진은 `underlay` → `wallMounted` → 나머지(객체 아래 y 로 정렬) 순으로 그린다.
- 나머지 객체 레이어는 객체 `type` 과 같은 이름이다:
  - `spawn` — 시작 위치.
  - `collision` — **명시적이고 완전한 사각형**. 벽 + 충돌하는 모든 소품 발자국. 타일셋 `collides` 에서 추론하지 않는다. 유리벽은 8px 띠다.
  - `door` — 문 **앞 걸을 수 있는 칸** 위 사각형. `target` ∈ `elevator` | `exit` | `studio:<1-4>` | `public-studio:<1|2>`. `exit` 는 작업실에서 들어온 곳으로 나간다(R16). 작업실 문은 `slot`(정수)도 갖는다.
  - `elevator`, `board`, `nowPlaying`, `booth` — 상호작용 영역.
  - `seat` — 가구 칸 위 점 또는 1타일 이하 사각형. `facing`(`up|down|left|right`), 선택 `group`(비어 있지 않은 문자열). **충돌 칸 위에 있어도 되지만 4-이웃에 걸을 수 있는 칸이 있어야 한다.** 거기서 들어가 앉는다.
  - `light` — 맵 안의 점. `color`(Tiled `#AARRGGBB`), `radius`(px, 0 < r ≤ 512), `intensity`(0 < i ≤ 1).
  - `floorLabel` — 층 템플릿에서 엔진이 층 번호를 그리는 곳.
  - `nameplate` — 엔진이 작업실 이름을 그리는 곳. `slot` 을 갖는다.
- 층 템플릿의 작업실 칸 1–4: 문 스프라이트(`props`), `door` 사각형, `nameplate` 가 같은 `slot` 을 가진다. 엔진은 위치가 아니라 slot 으로 짝짓는다(문 상태에 따라 GID 교체, 이름 그리기).
- 모든 spawn 에서 모든 문 앞 칸과 모든 의자의 이웃 칸에 갈 수 있어야 한다.
- 맵마다 `loft_art/maps/validate.py` 의 `MAP_SPECS` 에 항목이 있어야 한다(필수 객체, 문, slot, 크기 범위). 규칙은 `@rule` 함수 하나씩이다.

### 걷기 모델 (모든 맵 소비자의 계약, R21)

서버 충돌 격자와 웹 경로 찾기는 `collision` 레이어만으로 정확히 이렇게 계산한다.

- 칸 `(cx, cy)` 는 `[32cx, 32cx+32) × [32cy, 32cy+32)`, 중심은 `(32cx+16, 32cy+16)`.
- 충돌 사각형 `R = [x, x+width) × [y, y+height)` (왼쪽·위 포함, 오른쪽·아래 제외).
- 칸은 중심이 어떤 `R` 안에 있거나 맵 밖이면 **막힘**이다.
- 4-이웃 두 칸 사이 **걸음**은 두 중심을 잇는 닫힌 선분이 어떤 `R` 과 만나면 막힘이다. 그래서 얇은 유리벽이 양옆 칸은 막지 않고 건너기만 막는다. 대각 이동은 없다.
- `build` 가 쓰는 `maps/conformance/<map>.walk.json`(충돌 사각형, `rows`, `blockedCells`, `blockedSteps`)과 같은 결과가 나와야 한다. M2 의 Java 로더와 웹 경로 찾기는 이 벡터로 테스트한다.

## 아바타

- 스키마 원본: `packages/art/README.md` 의 "Avatar" 절, 파일 `apps/web/public/assets/art/avatar/avatar-manifest.json`.
- 레이어 `body` → `outfit` → `hair` → `accessory`(`layerOrder`). 시트 160×128: 행 `down, left, right, up`, 열 `walk0, walk1, walk2, sit, sing`. `walkCycle` 은 `walk1, walk0, walk2, walk0`, `walk0` 이 서 있는 자세다.
- 축: `skin` 5, `hairStyle` 6 × `hairColor` 8, `outfit` 8, `accessory` 5(`none` 은 시트 없음). 9 600 조합.
- **매니페스트가 아바타 id 의 유일한 출처다.** id 는 안정된 kebab-case 문자열이고 덧붙이기만 한다(이름 바꾸기·재사용 금지). 서버는 축마다 값을 검증하고, 없거나 모르는 값은 `default` 의 그 축 값으로 바꾼다.
- 앵커: `head`(이름표는 그 위, 머리카락·모자는 3px 더 올라감), `feet`(바닥 접점, `sit` 에서는 좌석 접점).

## 용량

- 2026-11-04 기준 `apps/web/public/assets/art/**` 131,697 B + `maps/**` 142,353 B = **274,050 B**(목표 ≤ 1 MB). 아바타 시트가 110 KB, 타일셋 JSON 이 82 KB 로 가장 크다.
- `tests/test_preview.py` 가 1 MB 를 넘으면 실패한다. 현재 값은 미리보기의 Size 표에 있다.
