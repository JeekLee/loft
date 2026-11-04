"""Layered avatar sheets + ``avatar-manifest.json`` (unit A2, ruling R9).

One sheet per layer option (hair: per style x color), pre-rendered; the
engine stacks the sheets in ``layerOrder``. Sheet layout (same for every
layer): rows = directions (down, left, right, up), columns = frames (walk0,
walk1, walk2, sit, sing), 32x32 cells. Schema: ``packages/art/README.md``.
"""

from __future__ import annotations

from collections.abc import Callable
from functools import cache

from loft_art import paths
from loft_art.avatar.accessory import ACCESSORIES
from loft_art.avatar.body import draw_body
from loft_art.avatar.canvas import FrameCanvas, HeadPen, Point
from loft_art.avatar.hair import HAIR_STYLES, MASTER, draw_hair
from loft_art.avatar.outfit import OUTFITS
from loft_art.avatar.pose import DIRECTIONS, FRAMES, WALK_CYCLE, Pose, pose
from loft_art.grid import TILE, Canvas
from loft_art.palette import HAIR_COLORS, SKIN_TONES
from loft_art.recolor import ramp_map, recolor
from loft_art.registry import Generator
from loft_art.sheet import json_bytes, pack_rows, png_bytes

ART = paths.ART + "/"
DIR = "avatar/"
MANIFEST = ART + DIR + "avatar-manifest.json"
OUTLINE = "OUTLINE"
LAYERS = ("body", "outfit", "hair", "accessory")
LAYER_AXES = {
    "body": ("skin",),
    "outfit": ("outfit",),
    "hair": ("hairStyle", "hairColor"),
    "accessory": ("accessory",),
}

# Stable ids (the server stores them): append only, never rename.
SKINS: tuple[str, ...] = tuple(f"tone-{i}" for i in range(1, len(SKIN_TONES) + 1))
HAIR_COLOR_IDS: tuple[str, ...] = tuple(HAIR_COLORS)  # plum, black, brown, ...
DEFAULT = {
    "skin": "tone-2",
    "hairStyle": "short",
    "hairColor": "brown",
    "outfit": "tee",
    "accessory": "none",
}

Painter = Callable[[FrameCanvas, Pose], None]


@cache
def body_silhouette(facing: str, frame: str) -> frozenset[Point]:
    c = FrameCanvas()
    draw_body(c, pose(facing, frame), SKIN_TONES[0])
    return c.filled()


def _frame(paint: Painter, direction: str, frame: str, *, is_body: bool) -> Canvas:
    p = pose(direction, frame)
    c = FrameCanvas()
    paint(c, p)
    keep_out = () if is_body else body_silhouette(p.facing, frame)
    out = c.frame(outline_color=OUTLINE, keep_out=keep_out)
    return out.flipped() if direction == "left" else out


def render_sheet(paint: Painter, *, is_body: bool = False) -> Canvas:
    return pack_rows([[_frame(paint, d, f, is_body=is_body) for f in FRAMES] for d in DIRECTIONS])


def _head_layer(draw: Callable[[HeadPen, str], None]) -> Painter:
    def paint(c: FrameCanvas, p: Pose) -> None:
        draw(HeadPen(c, p.top), p.facing)

    return paint


def sheets() -> dict[str, list[tuple[dict, Canvas | None]]]:
    """Per layer: (manifest option, sheet) in option order."""
    out: dict[str, list[tuple[dict, Canvas | None]]] = {k: [] for k in LAYERS}
    for sid, ramp in zip(SKINS, SKIN_TONES, strict=True):

        def paint_body(c: FrameCanvas, p: Pose, ramp=ramp) -> None:
            draw_body(c, p, ramp)

        out["body"].append(
            (
                _option(sid, f"avatar.skin.{sid}", f"body/{sid}", skin=sid),
                render_sheet(paint_body, is_body=True),
            )
        )
    for oid, paint in OUTFITS:
        out["outfit"].append(
            (_option(oid, f"avatar.outfit.{oid}", f"outfit/{oid}", outfit=oid), render_sheet(paint))
        )
    for style in HAIR_STYLES:
        master = render_sheet(
            _head_layer(lambda h, facing, style=style: draw_hair(h, facing, style))
        )
        for color in HAIR_COLOR_IDS:
            sheet = recolor(master, ramp_map(MASTER, HAIR_COLORS[color]))
            hid = f"{style}-{color}"
            opt = _option(
                hid, f"avatar.hair.{hid}", f"hair/{hid}", hairStyle=style, hairColor=color
            )
            out["hair"].append((opt, sheet))
    out["accessory"].append(
        ({**_option("none", "avatar.accessory.none", None, accessory="none")}, None)
    )
    for aid, draw in ACCESSORIES:
        opt = _option(aid, f"avatar.accessory.{aid}", f"accessory/{aid}", accessory=aid)
        out["accessory"].append((opt, render_sheet(_head_layer(draw))))
    return out


def _option(oid: str, key: str, stem: str | None, **select: str) -> dict:
    """A layer option; ``select`` is the appearance (axis -> id) it renders."""
    sheet = None if stem is None else f"{DIR}{stem}.png"
    return {"id": oid, "nameKey": key, "sheet": sheet, "select": select}


def axes() -> list[dict]:
    """The appearance axes a user picks (and the server stores/validates)."""

    def axis(aid: str, ids: tuple[str, ...], key: str) -> dict:
        return {
            "id": aid,
            "nameKey": f"avatar.axis.{aid}",
            "options": [{"id": i, "nameKey": f"{key}.{i}"} for i in ids],
        }

    return [
        axis("skin", SKINS, "avatar.skin"),
        axis("hairStyle", HAIR_STYLES, "avatar.hair.style"),
        axis("hairColor", HAIR_COLOR_IDS, "avatar.hair.color"),
        axis("outfit", tuple(o for o, _ in OUTFITS), "avatar.outfit"),
        axis("accessory", ("none", *(a for a, _ in ACCESSORIES)), "avatar.accessory"),
    ]


def manifest(layers: dict[str, list[tuple[dict, Canvas | None]]]) -> dict:
    frames = {
        d: {f: {"x": c * TILE, "y": r * TILE, "w": TILE, "h": TILE} for c, f in enumerate(FRAMES)}
        for r, d in enumerate(DIRECTIONS)
    }
    anchors = {
        d: {
            f: {
                "head": {"x": pose(d, f).head[0], "y": pose(d, f).head[1]},
                "feet": {"x": pose(d, f).feet[0], "y": pose(d, f).feet[1]},
            }
            for f in FRAMES
        }
        for d in DIRECTIONS
    }
    return {
        "version": 1,
        "frameWidth": TILE,
        "frameHeight": TILE,
        "sheetWidth": TILE * len(FRAMES),
        "sheetHeight": TILE * len(DIRECTIONS),
        "directions": list(DIRECTIONS),
        "frameNames": list(FRAMES),
        "walkCycle": list(WALK_CYCLE),
        "layerOrder": list(LAYERS),
        "frames": frames,
        "anchors": anchors,
        "layers": [
            {
                "id": layer,
                "nameKey": f"avatar.layer.{layer}",
                "optional": layer == "accessory",
                "axes": list(LAYER_AXES[layer]),
                "options": [opt for opt, _ in layers[layer]],
            }
            for layer in LAYERS
        ],
        "axes": axes(),
        "default": dict(DEFAULT),
    }


def build() -> dict[str, bytes]:
    layers = sheets()
    files = {
        ART + opt["sheet"]: png_bytes(sheet)
        for entries in layers.values()
        for opt, sheet in entries
        if sheet is not None
    }
    files[MANIFEST] = json_bytes(manifest(layers))
    return files


GENERATORS = [Generator("avatar", build)]
