"""Outfit layer: tops, sleeves and pants, one fixed color per outfit.

Outfits paint only inside the body silhouette (torso, arms, legs) and leave
hands and bare forearms unpainted so the body's skin shows through.
"""

from __future__ import annotations

from collections.abc import Callable
from dataclasses import dataclass

from ..palette import OUTFIT_COLORS, Ramp
from .canvas import FrameCanvas
from .pose import Pose, Rect, rect_points

PANTS = ("PANTS", "PANTS_SHADE")
WHITE = "PAPER"


@dataclass(frozen=True)
class Top:
    """Where an outfit drew, for its details."""

    x0: int
    y0: int
    x1: int
    y1: int


def _top(c: FrameCanvas, p: Pose, ramp: Ramp, *, hem: int) -> Top:
    x0, y0, x1, y1 = p.torso
    c.rect(x0, y0, x1, y1, ramp.base)
    c.rect(x0, y1 - hem + 1, x1, y1, ramp.shade)
    return Top(x0, y0, x1, y1)


def _sleeves(p: Pose, *, long_sleeves: bool) -> tuple[list[Rect], list[Rect]]:
    """(sleeve rects, bare-arm rects)."""
    sleeves: list[Rect] = []
    bare: list[Rect] = []
    for arm in p.arms:
        for i, (sx0, sy0, sx1, sy1) in enumerate(arm):
            if long_sleeves:
                sleeves.append((sx0, sy0, sx1, sy1))
            elif i == 0:
                cut = min(sy0 + 1, sy1)
                sleeves.append((sx0, sy0, sx1, cut))
                if cut < sy1:
                    bare.append((sx0, cut + 1, sx1, sy1))
            else:
                bare.append((sx0, sy0, sx1, sy1))
    return sleeves, bare


def _pants(c: FrameCanvas, p: Pose, base: str = PANTS[0], shade: str = PANTS[1]) -> None:
    for r in p.legs:
        c.rect(*r, base)
    if p.frame == "sit" and p.facing != "up":
        x0, _, x1, y1 = p.legs[0]
        c.rect(x0, y1, x1, y1, shade)  # under the lap


def _sleeve_color(p: Pose, ramp: Ramp) -> str:
    # sleeves in front of the torso (side view, singing) use the shade
    return ramp.shade if p.facing == "right" or p.singing else ramp.base


def _finish(c: FrameCanvas, p: Pose, bare: list[Rect]) -> None:
    for r in bare:
        c.clear(rect_points(r))
    for r in p.hand_rects:
        c.clear(rect_points(r))


def _outfit(
    ramp_id: str,
    *,
    long_sleeves: bool,
    details: Callable[[FrameCanvas, Pose, Ramp, Top, list[Rect]], None] | None = None,
    pants: tuple[str, str] = PANTS,
    hem: int = 2,
) -> Callable[[FrameCanvas, Pose], None]:
    ramp = OUTFIT_COLORS[ramp_id]

    def draw(c: FrameCanvas, p: Pose) -> None:
        _pants(c, p, *pants)
        top = _top(c, p, ramp, hem=hem)
        sleeves, bare = _sleeves(p, long_sleeves=long_sleeves)
        for r in sleeves:
            c.rect(*r, _sleeve_color(p, ramp))
        if details:
            details(c, p, ramp, top, sleeves)
        _finish(c, p, bare)

    return draw


# -- details -----------------------------------------------------------------


def _cuffs(c: FrameCanvas, p: Pose, ramp: Ramp) -> None:
    """Shade the wrist end of each long sleeve (the last arm segment's
    bottom row; a bent arm has no cuff at the elbow)."""
    for arm in p.arms:
        sx0, _, sx1, sy1 = arm[-1]
        c.rect(sx0, sy1, sx1, sy1, ramp.shade)


def _stripes(c: FrameCanvas, p: Pose, ramp: Ramp, t: Top, sleeves: list[Rect]) -> None:
    for y in range(t.y0 + 1, t.y1 - 1, 2):
        c.rect(t.x0, y, t.x1, y, WHITE)
        for sx0, sy0, sx1, sy1 in sleeves:
            if sy0 <= y <= sy1:
                c.rect(sx0, y, sx1, y, WHITE)


def _hoodie(c: FrameCanvas, p: Pose, ramp: Ramp, t: Top, sleeves: list[Rect]) -> None:
    if p.facing == "down":
        c.rect(t.x0 + 1, t.y0, t.x1 - 1, t.y0, ramp.shade)  # hood rim
        c.px(14, t.y0 + 1, WHITE)  # drawstrings
        c.px(17, t.y0 + 1, WHITE)
        c.px(14, t.y0 + 2, WHITE)
        c.px(17, t.y0 + 2, WHITE)
        c.rect(13, t.y0 + 4, 18, t.y0 + 4, ramp.shade)  # pocket
    elif p.facing == "up":
        c.rect(13, t.y0, 18, t.y0 + 2, ramp.shade, cut=1)  # hood on the back
        c.rect(14, t.y0, 17, t.y0, ramp.light)
    else:
        c.rect(t.x0, t.y0, t.x0 + 2, t.y0 + 2, ramp.shade, cut=1)  # hood behind
        c.px(t.x1 - 1, t.y0 + 1, WHITE)
        c.px(t.x1 - 1, t.y0 + 2, WHITE)
    _cuffs(c, p, ramp)


def _jacket(c: FrameCanvas, p: Pose, ramp: Ramp, t: Top, sleeves: list[Rect]) -> None:
    if p.facing == "down":
        c.rect(14, t.y0, 17, t.y1, WHITE)  # tee under the open jacket
        c.rect(13, t.y0, 13, t.y0 + 2, ramp.light)  # lapels
        c.rect(18, t.y0, 18, t.y0 + 2, ramp.light)
    elif p.facing == "up":
        c.rect(13, t.y0, 18, t.y0, ramp.shade)  # collar
        c.rect(15, t.y0 + 1, 16, t.y1 - 2, ramp.shade)  # back seam
    else:
        c.rect(t.x1, t.y0, t.x1, t.y1, WHITE)  # tee at the open front
        c.px(t.x1 - 1, t.y0, ramp.light)


def _overalls(c: FrameCanvas, p: Pose, ramp: Ramp, t: Top, sleeves: list[Rect]) -> None:
    denim = "DENIM"
    if p.facing == "down":
        c.rect(12, t.y0 + 3, 19, t.y1, denim)  # bib
        c.rect(13, t.y0, 13, t.y0 + 2, denim)  # straps
        c.rect(18, t.y0, 18, t.y0 + 2, denim)
        c.px(13, t.y0 + 3, "GOLD")
        c.px(18, t.y0 + 3, "GOLD")
        c.rect(14, t.y0 + 5, 17, t.y0 + 5, "PANTS")  # bib pocket
    elif p.facing == "up":
        c.rect(t.x0, t.y0 + 4, t.x1, t.y1, denim)
        c.rect(13, t.y0, 13, t.y0 + 3, denim)
        c.rect(18, t.y0, 18, t.y0 + 3, denim)
    else:
        c.rect(t.x0, t.y0 + 4, t.x1, t.y1, denim)
        c.rect(t.x1 - 1, t.y0, t.x1 - 1, t.y0 + 3, denim)
        c.px(t.x1 - 1, t.y0 + 3, "GOLD")


def _sweater(c: FrameCanvas, p: Pose, ramp: Ramp, t: Top, sleeves: list[Rect]) -> None:
    if p.facing == "down":
        c.rect(13, t.y0, 18, t.y0, ramp.shade)  # collar
    elif p.facing == "up":
        c.rect(13, t.y0, 18, t.y0, ramp.shade)
    else:
        c.rect(t.x1 - 2, t.y0, t.x1, t.y0, ramp.shade)
    y = t.y0 + 3
    for x in range(t.x0, t.x1 + 1):  # knit zigzag band
        c.px(x, y - ((x - t.x0) % 2), ramp.light)
    _cuffs(c, p, ramp)


def _track(c: FrameCanvas, p: Pose, ramp: Ramp, t: Top, sleeves: list[Rect]) -> None:
    stripe = "PINK"
    if p.facing == "down":
        c.rect(15, t.y0 + 1, 15, t.y1, WHITE)  # zip
        c.rect(14, t.y0, 17, t.y0, ramp.light)  # collar
    elif p.facing == "up":
        c.rect(14, t.y0, 17, t.y0, ramp.light)
    else:
        c.rect(t.x1 - 2, t.y0, t.x1, t.y0, ramp.light)
    if p.singing or p.facing == "right":
        for sx0, sy0, sx1, _ in sleeves:
            c.rect(sx0, sy0, sx1, sy0, stripe)  # stripe along the top of the arm
    else:
        for (sx0, sy0, sx1, sy1), outer in zip(sleeves, (0, 1), strict=False):
            x = sx0 if outer == 0 else sx1
            c.rect(x, sy0, x, sy1, stripe)
    if p.frame != "sit":
        for i, (lx0, ly0, lx1, ly1) in enumerate(p.legs):
            x = lx1 if p.facing == "right" or i == 1 else lx0  # outer side
            c.rect(x, ly0, x, ly1, stripe)


def _puffer(c: FrameCanvas, p: Pose, ramp: Ramp, t: Top, sleeves: list[Rect]) -> None:
    for y in range(t.y0 + 2, t.y1 - 1, 2):  # quilt lines
        c.rect(t.x0, y, t.x1, y, ramp.shade)
        for sx0, sy0, sx1, sy1 in sleeves:
            if sy0 <= y <= sy1:
                c.rect(sx0, y, sx1, y, ramp.light)
    if p.facing == "right":
        c.rect(t.x1 - 3, t.y0, t.x1, t.y0, ramp.light)  # high collar
    else:
        c.rect(t.x0 + 1, t.y0, t.x1 - 1, t.y0, ramp.light)


# (id, draw). The ids are a stable contract (stored by the server); append only.
OUTFITS: tuple[tuple[str, Callable[[FrameCanvas, Pose], None]], ...] = (
    ("tee", _outfit("orange", long_sleeves=False)),
    ("stripe", _outfit("blue", long_sleeves=True, details=_stripes)),
    ("hoodie", _outfit("violet", long_sleeves=True, details=_hoodie)),
    ("jacket", _outfit("green", long_sleeves=True, details=_jacket)),
    ("overalls", _outfit("cream", long_sleeves=False, details=_overalls, pants=("DENIM", "PANTS"))),
    ("sweater", _outfit("mustard", long_sleeves=True, details=_sweater)),
    (
        "track",
        _outfit("charcoal", long_sleeves=True, details=_track, pants=("OUTFIT_CHARCOAL", "GREY_3")),
    ),
    ("puffer", _outfit("pink", long_sleeves=True, details=_puffer, hem=1)),
)
