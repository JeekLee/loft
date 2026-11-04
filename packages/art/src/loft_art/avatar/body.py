"""Body layer: skull and face, skin under the clothes, hands and shoes.

The body is the full silhouette under every outfit (outfits only paint inside
it), so upper layers can drop their outline pixels inside it.
"""

from __future__ import annotations

from ..palette import SKIN_TONES, Ramp
from .canvas import FrameCanvas, HeadPen
from .pose import FRONT_EYES, SIDE_EYES, SKULL, SKULL_CUT, Pose

SHOE = "DUSK_2"
EYE = "INK"
BLUSH = "BLUSH"
# Deep skin tones: INK eyes are ~2:1 against the skin, so each eye gets a 1-px
# light catchlight on its outer top side (front: outside each eye; side: in front).
DEEP_SKINS = frozenset(r.base for r in SKIN_TONES[3:])
CATCHLIGHT = "BONE"
FRONT_CATCHLIGHTS = ((11, 8), (20, 8))
SIDE_CATCHLIGHTS = ((21, 8),)


def draw_body(c: FrameCanvas, p: Pose, skin: Ramp) -> None:
    # body under the clothes (outfits cover all of it but the hands)
    c.rect(*p.torso, skin.base)
    for arm in p.arms:
        for seg in arm:
            c.rect(*seg, skin.base)
    for r in p.legs:
        c.rect(*r, skin.shade)
    for r in p.hand_rects:
        c.rect(*r, skin.base)
    for r in p.shoes:
        c.rect(*r, SHOE)
    _head(HeadPen(c, p.top), p, skin)


def _head(h: HeadPen, p: Pose, skin: Ramp) -> None:
    h.rect(*SKULL, skin.base, cut=SKULL_CUT)
    if p.facing == "down":
        h.points(FRONT_EYES, EYE)
        if skin.base in DEEP_SKINS:
            h.points(FRONT_CATCHLIGHTS, CATCHLIGHT)
        h.px(11, 11, BLUSH)
        h.px(20, 11, BLUSH)
        if p.singing:
            h.rect(15, 11, 16, 11, EYE)  # open mouth
            h.rect(15, 12, 16, 12, BLUSH)
        else:
            h.rect(15, 11, 16, 11, skin.shade)
    elif p.facing == "right":
        h.points(SIDE_EYES, EYE)
        if skin.base in DEEP_SKINS:
            h.points(SIDE_CATCHLIGHTS, CATCHLIGHT)
        h.px(21, 11, BLUSH)
        h.rect(16, 8, 16, 9, skin.shade)  # ear
        if p.singing:
            h.px(22, 11, EYE)  # open mouth
            h.px(21, 12, EYE)
    else:  # up: back of the head, nape shade
        h.rect(11, 13, 20, 13, skin.shade)
