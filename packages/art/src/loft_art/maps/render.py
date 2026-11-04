"""Compose a Tiled map into a PNG (``loft-art render-map``), for previews and review.

Draw order mirrors the engine contract:
1. tile layers, in map order (flip flags honoured);
2. the ``props`` object layer: ``underlay`` props (rugs), then ``wallMounted``
   props (wall decor, ceiling pieces) in object order, then every other prop
   y-sorted by its bottom edge (ties by object id) — what avatars sort against.
Lights are engine glow and are NOT drawn, except as markers with ``debug``,
which overlays collision, spawn, door, seat, light and the other markers.
"""

from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

from .tmj import FLIP_H, FLIP_V, MapObject, TiledMap
from .validate import TILE, WalkGrid, seat_cell

BACKGROUND = (16, 14, 22, 255)

_DEBUG_STYLE: dict[str, tuple[int, int, int]] = {
    "collision": (230, 40, 40),
    "spawn": (40, 220, 90),
    "door": (60, 140, 255),
    "elevator": (0, 220, 220),
    "board": (255, 160, 40),
    "nowPlaying": (255, 80, 200),
    "booth": (180, 90, 255),
    "floorLabel": (255, 255, 255),
    "nameplate": (255, 255, 255),
}


def _flipped(im: Image.Image, gid: int) -> Image.Image:
    if gid & FLIP_H:
        im = im.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    if gid & FLIP_V:
        im = im.transpose(Image.Transpose.FLIP_TOP_BOTTOM)
    return im


def _draw_tile_layers_and_props(m: TiledMap, canvas: Image.Image) -> None:
    for lyr in m.layers:
        if not lyr.get("visible", True):
            continue
        if lyr.get("type") == "tilelayer" and isinstance(lyr.get("data"), list):
            for i, gid in enumerate(lyr["data"]):
                tile = m.tile(gid) if isinstance(gid, int) else None
                if tile is None:
                    continue
                x, y = (i % m.width) * TILE, (i // m.width) * TILE
                canvas.alpha_composite(_flipped(tile.image(), gid), (x, y + TILE - tile.height))
        elif lyr.get("type") == "objectgroup" and lyr.get("name") == "props":
            for o in _depth_order(m, [o for o in m.objects if o.layer == "props"]):
                tile = m.tile(o.gid or 0)
                if tile is None or not o.raw.get("visible", True):
                    continue
                im = _flipped(tile.image(), o.gid or 0)
                canvas.alpha_composite(im, (round(o.x), round(o.y) - im.height))


def _depth_order(m: TiledMap, objs: list[MapObject]) -> list[MapObject]:
    def layer_of(o: MapObject) -> int:
        tile = m.tile(o.gid or 0)
        if tile is None:
            return 3
        if tile.prop("underlay"):
            return 0
        if tile.prop("wallMounted"):
            return 1
        return 2

    under = [o for o in objs if layer_of(o) == 0]
    wall = [o for o in objs if layer_of(o) == 1]
    sorted_ = sorted((o for o in objs if layer_of(o) == 2), key=lambda o: (o.y, o.id))
    return under + wall + sorted_


def _debug_overlay(m: TiledMap, size: tuple[int, int], scale: int) -> Image.Image:
    overlay = Image.new("RGBA", size, (0, 0, 0, 0))
    draw = ImageDraw.Draw(overlay)
    font = ImageFont.load_default(size=max(10, 4 * scale))
    s = scale

    def box(r, color, fill_alpha=60, width=2):
        x0, y0, x1, y1 = (round(v * s) for v in r)
        draw.rectangle((x0, y0, x1 - 1, y1 - 1), fill=(*color, fill_alpha), outline=(*color, 230),
                       width=width)  # fmt: skip

    def label(x, y, text, color):
        draw.text((round(x * s) + 2, round(y * s) + 1), text, fill=(*color, 255), font=font,
                  stroke_width=1, stroke_fill=(0, 0, 0, 255))  # fmt: skip

    for o in m.of_type("light"):
        color = o.prop("color") or "#ffffffff"
        rgb = tuple(int(color[i : i + 2], 16) for i in (3, 5, 7)) if len(color) == 9 else (255,) * 3
        r = float(o.prop("radius") or 0) * s
        cx, cy = o.x * s, o.y * s
        draw.ellipse((cx - r, cy - r, cx + r, cy + r), outline=(*rgb, 200), width=max(1, s // 2))
        draw.ellipse((cx - 3 * s, cy - 3 * s, cx + 3 * s, cy + 3 * s), fill=(*rgb, 255),
                     outline=(0, 0, 0, 255))  # fmt: skip
    for o in m.of_type("collision"):
        box(o.rect(), _DEBUG_STYLE["collision"], 90, 1)
    for kind in ("elevator", "board", "nowPlaying", "booth", "floorLabel", "nameplate"):
        for o in m.of_type(kind):
            color = _DEBUG_STYLE[kind]
            if o.is_point:
                box((o.x - 3, o.y - 3, o.x + 3, o.y + 3), color, 200)
            else:
                box(o.rect(), color, 30)
            text = kind + (f" {o.prop('slot')}" if kind == "nameplate" else "")
            label(o.rect()[0], o.rect()[1], text, color)
    for o in m.of_type("spawn"):
        r = o.rect() if not o.is_point else (o.x - 4, o.y - 4, o.x + 4, o.y + 4)
        box(r, _DEBUG_STYLE["spawn"], 110)
        label(r[0], r[1], "spawn", _DEBUG_STYLE["spawn"])
    for o in m.of_type("door"):
        box(o.rect(), _DEBUG_STYLE["door"], 90)
        label(o.rect()[0], o.rect()[1], str(o.prop("target")), _DEBUG_STYLE["door"])
    arrow = {"up": (0, -1), "down": (0, 1), "left": (-1, 0), "right": (1, 0)}
    for o in m.of_type("seat"):
        cx, cy = seat_cell(o)
        x, y = (cx * TILE + TILE / 2) * s, (cy * TILE + TILE / 2) * s
        dx, dy = arrow.get(str(o.prop("facing")), (0, 0))
        yellow = (255, 220, 40, 255)
        draw.ellipse((x - 4 * s, y - 4 * s, x + 4 * s, y + 4 * s), fill=yellow,
                     outline=(0, 0, 0, 255))  # fmt: skip
        draw.line((x, y, x + dx * 12 * s, y + dy * 12 * s), fill=yellow, width=max(2, s))
    grid = WalkGrid.from_map(m)
    for cy in range(m.height):
        for cx in range(m.width):
            if not grid.walkable((cx, cy)):
                x, y = (cx * TILE + TILE / 2) * s, (cy * TILE + TILE / 2) * s
                draw.line((x - 2 * s, y - 2 * s, x + 2 * s, y + 2 * s), fill=(230, 40, 40, 200))
                draw.line((x - 2 * s, y + 2 * s, x + 2 * s, y - 2 * s), fill=(230, 40, 40, 200))
    return overlay


def render_map(m: TiledMap, *, scale: int = 1, debug: bool = False) -> Image.Image:
    if scale < 1:
        raise ValueError("scale must be >= 1")
    canvas = Image.new("RGBA", (m.width * TILE, m.height * TILE), BACKGROUND)
    _draw_tile_layers_and_props(m, canvas)
    if scale != 1:
        canvas = canvas.resize(
            (canvas.width * scale, canvas.height * scale), Image.Resampling.NEAREST
        )
    if debug:
        canvas.alpha_composite(_debug_overlay(m, canvas.size, scale))
    return canvas


def write_png(im: Image.Image, out: Path) -> None:
    out.parent.mkdir(parents=True, exist_ok=True)
    im.save(out, format="PNG")
