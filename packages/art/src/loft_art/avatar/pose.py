"""Per-frame avatar geometry shared by every layer.

Frame coordinates: pixels, origin top-left of the 32x32 frame, rectangles
inclusive ``(x0, y0, x1, y1)``. The skull is 16x14 at x 8..23 with its top at
``top``; standing, the skull top is y 5 and the shoes are on row 30, which
leaves three rows above the skull for hats and curls.

``left`` is the horizontal mirror of ``right`` (every layer is drawn facing
right and flipped), so a left pose mirrors the right pose's points.

Anchors use pixel-edge coordinates: ``head`` is the top edge of the skull at
its centre line (x 16); ``feet`` is the bottom edge of the shoes at the centre
line, or for ``sit`` the seat contact point (bottom of the hips/thighs) that
the engine puts on the seat.
"""

from __future__ import annotations

from dataclasses import dataclass, replace
from functools import cache

from ..grid import TILE

Rect = tuple[int, int, int, int]
Point = tuple[int, int]

DIRECTIONS = ("down", "left", "right", "up")
FRAMES = ("walk0", "walk1", "walk2", "sit", "sing")
WALK_CYCLE = ("walk1", "walk0", "walk2", "walk0")
CENTRE_X = 16  # pixel edge between columns 15 and 16

SKULL: Rect = (8, 0, 23, 13)  # head-local (y from the skull top)
SKULL_CUT = 3
STAND_TOP = 5
SIT_TOP = 7

# head-local face features
FRONT_EYES: tuple[Point, ...] = ((12, 8), (12, 9), (19, 8), (19, 9))
SIDE_EYES: tuple[Point, ...] = ((20, 8), (20, 9))


@dataclass(frozen=True)
class Pose:
    direction: str
    frame: str
    top: int  # skull top y
    torso: Rect
    arms: tuple[tuple[Rect, ...], ...]  # per arm, shoulder -> wrist (no hand)
    hand_rects: tuple[Rect, ...]
    legs: tuple[Rect, ...]  # covered by pants
    shoes: tuple[Rect, ...]
    feet: Point
    singing: bool = False

    @property
    def facing(self) -> str:
        """The drawn facing: ``left`` frames are drawn as ``right``."""
        return "right" if self.direction == "left" else self.direction

    @property
    def head(self) -> Point:
        return (CENTRE_X, self.top)

    @property
    def eyes(self) -> tuple[Point, ...]:
        local = {"down": FRONT_EYES, "right": SIDE_EYES, "up": ()}[self.facing]
        pts = tuple((x, y + self.top) for x, y in local)
        return _mirror_points(pts) if self.direction == "left" else pts

    @property
    def hands(self) -> tuple[Point, ...]:
        pts = tuple(p for r in self.hand_rects for p in rect_points(r))
        return _mirror_points(pts) if self.direction == "left" else pts


def rect_points(r: Rect) -> tuple[Point, ...]:
    x0, y0, x1, y1 = r
    return tuple((x, y) for y in range(y0, y1 + 1) for x in range(x0, x1 + 1))


def _mirror_points(pts: tuple[Point, ...]) -> tuple[Point, ...]:
    return tuple((TILE - 1 - x, y) for x, y in pts)


def _bob(frame: str) -> int:
    return -1 if frame in ("walk1", "walk2") else 0


def _front(direction: str, frame: str) -> Pose:
    """``down`` and ``up`` share the body geometry."""
    if frame == "sit":
        t = SIT_TOP
        lap: tuple[Rect, ...] = ((11, 27, 20, 28),)
        shins: tuple[Rect, ...] = ((12, 29, 14, 29), (17, 29, 19, 29))
        return Pose(
            direction,
            frame,
            t,
            torso=(11, t + 14, 20, 26),
            arms=(((9, t + 15, 10, t + 18),), ((21, t + 15, 22, t + 18),)),
            hand_rects=((9, t + 19, 10, t + 19), (21, t + 19, 22, t + 19)),
            legs=lap + shins if direction == "down" else lap,
            shoes=((12, 30, 14, 30), (17, 30, 19, 30)) if direction == "down" else (),
            feet=(CENTRE_X, 29),
        )
    t = STAND_TOP + _bob(frame)
    torso = (11, t + 14, 20, 25)
    lift = {"walk1": (1, 0), "walk2": (0, 1)}.get(frame, (0, 0))
    legs = tuple((x, 26, x + 2, 29 - lift[i]) for i, x in enumerate((12, 17)))
    shoes = tuple((x, 30 - lift[i], x + 2, 30 - lift[i]) for i, x in enumerate((12, 17)))
    if frame == "sing":
        # both hands up under the chin, as if holding the booth mic
        arms = (
            ((9, t + 15, 10, t + 17), (11, t + 15, 13, t + 16)),
            ((21, t + 15, 22, t + 17), (18, t + 15, 20, t + 16)),
        )
        hands = ((14, t + 14, 15, t + 15), (16, t + 14, 17, t + 15))
        if direction == "up":
            hands = ()  # hands are in front of the body
            arms = (((9, t + 15, 10, t + 17),), ((21, t + 15, 22, t + 17),))
        return Pose(direction, frame, t, torso, arms, hands, legs, shoes, (CENTRE_X, 31), True)
    sw = {"walk1": (1, -1), "walk2": (-1, 1)}.get(frame, (0, 0))
    arms = tuple(((x, t + 15 + s, x + 1, t + 18 + s),) for x, s in zip((9, 21), sw, strict=True))
    hands = tuple((x, t + 19 + s, x + 1, t + 19 + s) for x, s in zip((9, 21), sw, strict=True))
    return Pose(direction, frame, t, torso, arms, hands, legs, shoes, (CENTRE_X, 31))


def _side(frame: str) -> Pose:
    """Facing right."""
    if frame == "sit":
        t = SIT_TOP
        return Pose(
            "right",
            frame,
            t,
            torso=(12, t + 14, 19, 26),
            arms=(((16, t + 15, 17, t + 18),),),
            hand_rects=((17, 26, 18, 26),),
            legs=((12, 27, 21, 28), (19, 29, 21, 29)),  # thigh forward, shin down
            shoes=((19, 30, 22, 30),),
            feet=(CENTRE_X, 29),
        )
    t = STAND_TOP + _bob(frame)
    torso = (12, t + 14, 19, 25)
    spread = {"walk1": (-2, 2), "walk2": (2, -2)}.get(frame, (0, 0))
    legs, shoes = [], []
    for i, off in enumerate(spread):  # i = 0 back leg, 1 front leg
        x = 14 + off + i
        legs.append((x, 26, x + 2, 29))
        shoes.append((x, 30, x + 2 + i, 30))
    if frame == "sing":
        arms = (((15, t + 15, 16, t + 16), (17, t + 15, 20, t + 16)),)
        hands = ((21, t + 14, 22, t + 15),)
        return Pose(
            "right", frame, t, torso, arms, hands, tuple(legs), tuple(shoes), (CENTRE_X, 31), True
        )
    s = {"walk1": 1, "walk2": -1}.get(frame, 0)
    arms = (((15 + s, t + 15, 16 + s, t + 19),),)
    hands = ((15 + s, t + 20, 16 + s, t + 20),)
    return Pose("right", frame, t, torso, arms, hands, tuple(legs), tuple(shoes), (CENTRE_X, 31))


@cache
def pose(direction: str, frame: str) -> Pose:
    if direction not in DIRECTIONS or frame not in FRAMES:
        raise ValueError(f"unknown avatar cell {direction}/{frame}")
    if direction in ("down", "up"):
        return _front(direction, frame)
    p = _side(frame)
    return p if direction == "right" else replace(p, direction="left")
