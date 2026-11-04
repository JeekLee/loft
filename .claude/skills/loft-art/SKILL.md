---
name: loft-art
description: Use when creating or changing pixel art, tilesets or maps
---

# loft-art

출처: 설계 문서 §9, §14.7 (`docs/superpowers/specs/2026-11-04-loft-design.md`).

## 경로

- `packages/art` — 픽셀아트 생성 스크립트(Python + Pillow) → 스프라이트 시트, 타일셋. M2 에서 생긴다(아직 없음). 명령은 그때 이 스킬에 적는다.
- `maps/` — Tiled 맵(`.tmj`). M2 에서 생긴다(아직 없음).
- 참고 이미지(`docs/superpowers/specs/assets/`): `character-sheet.png`(캐릭터), `layout-options.png`(화면 배치), `studio-scene.png`(작업실 장면).

## 규칙

- 스타일은 **ZEP 같은 픽셀아트**. (결정)
- **코드로 직접 도트를 찍는다**(Python + Pillow). AI 이미지 생성은 쓰지 않는다. 이유: 프레임 간 일관성이 약하다. (시제품을 보고 확정)
- 모든 아트는 `packages/art` 스크립트로 **다시 생성할 수 있어야** 한다. 생성물을 손으로 고치지 않는다. 바꾸려면 스크립트를 고치고 다시 생성한다.
- **32×32 격자, 고정 팔레트, 외곽선 자동 생성.** 변형(머리색, 옷 색)은 **팔레트 교체**로 만든다.
- 캐릭터: 2등신, **4방향 × 3프레임 걷기**. 추가 포즈: **앉기**(소파, 스툴), 부스에서 **노래하기**. 캐릭터 종류는 최소 4종.
- 타일과 소품은 같은 스크립트 체계로 만들고 **Tiled 타일셋**으로 내보낸다.
- 무드등과 조명은 그림에 넣지 않는다. **엔진의 빛 레이어**(반투명 원형 그라디언트)로 얹는다(`loft-frontend` 의 Phaser 절).
- 시제품 장면 스크립트는 레포 밖에 버렸다. `packages/art` 는 새로 작성하되 같은 방식(격자 + 팔레트 + 외곽선 자동 생성)을 따른다.
- 1층 맵, 분양 층 템플릿의 세부 레이아웃(메인홀, 엘리베이터, 복도)과 충돌 영역은 빌더 재량(§13). 설계 문서와 `docs/superpowers/specs/assets/` 에 없는 새 화면 요소는 먼저 묻는다.
