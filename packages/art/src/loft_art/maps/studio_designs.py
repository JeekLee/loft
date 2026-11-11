"""Deterministic M18 Tiled sources.

Run ``uv run python -m loft_art.maps.studio_designs`` after editing layouts,
then ``loft-art build``. Existing hand-authored maps are never rewritten.
"""

from __future__ import annotations

import json
from pathlib import Path

from ..grid import TILE
from ..sheet import json_bytes

DESIGNS = {
    "default": "studio",
    **{s: f"studio-{s}" for s in ("listening", "recording", "vinyl", "live")},
}


class Room:
    def __init__(self, width: int, height: int, door: int, *, warm: bool = False):
        from ..generators.web_maps import tileset_outputs

        self.w, self.h = width, height
        self.tiles = {}
        self.refs = []
        outputs = tileset_outputs()
        for name, first in [("interior", 1), ("fixtures", 1001), ("lpbar", 2001), ("studio", 3001)]:
            self.refs.append(dict(firstgid=first, source=f"tilesets/{name}.tsj"))
            ts = json.loads(outputs[f"maps/tilesets/{name}.tsj"])
            for tile in ts["tiles"]:
                props = {p["name"]: p["value"] for p in tile["properties"]}
                self.tiles[(name, props["name"])] = (first + tile["id"], tile, props)
        self.layers = []
        for name in ("floor", "walls", "glass"):
            self.layers.append(
                dict(
                    type="tilelayer",
                    name=name,
                    width=width,
                    height=height,
                    data=[0] * (width * height),
                    visible=True,
                    opacity=1,
                    x=0,
                    y=0,
                )
            )
        for name in ("props", "collision", "spawn", "door", "seat", "light", "computer", "booth"):
            self.layers.append(
                dict(type="objectgroup", name=name, objects=[], visible=True, opacity=1, x=0, y=0)
            )
        self.nextid = 1
        for y in range(height):
            for x in range(width):
                if 1 <= x < width - 1 and 2 <= y < height - 1:
                    self.tile("floor", x, y, "wood-floor-" + str(1 + (x + 2 * y) % 4))
                wall = None
                if y < 2:
                    wall = (
                        ("wall-cream-top-plain" if y == 0 else "wall-cream-wainscot")
                        if warm
                        else ("wall-grey-top" if y == 0 else "wall-grey-bottom")
                    )
                if x in (0, width - 1):
                    side = "left" if x == 0 else "right"
                    wall = (
                        f"frame-{side}" + ("-wall" if y < 2 else "")
                        if warm
                        else f"frame-grey-{side}" + ("-wall" if y < 2 else "")
                    )
                if y == height - 1:
                    wall = (
                        ("frame-" if warm else "frame-grey-")
                        + "bottom"
                        + ("-left" if x == 0 else "-right" if x == width - 1 else "")
                    )
                if wall:
                    self.tile("walls", x, y, wall)
        self.obj("collision", 0, 0, width * TILE, 2 * TILE, name="top wall")
        self.obj("collision", 0, 0, TILE, height * TILE, name="left frame")
        self.obj("collision", (width - 1) * TILE, 0, TILE, height * TILE, name="right frame")
        self.obj("collision", 0, (height - 1) * TILE, width * TILE, TILE, name="bottom frame")
        self.prop("fixtures", "glass-door", door * TILE, 2 * TILE)
        self.obj("door", door * TILE, 2 * TILE, TILE, TILE, target="exit")
        self.obj("spawn", door * TILE, 3 * TILE, TILE, TILE)

    def layer(self, name):
        return next(layer for layer in self.layers if layer["name"] == name)

    def tile(self, layer, x, y, name):
        self.layer(layer)["data"][y * self.w + x] = self.tiles[("interior", name)][0]

    def obj(self, kind, x, y, w=0, h=0, *, name="", point=False, **props):
        obj = dict(
            id=self.nextid,
            name=name,
            type=kind,
            x=x,
            y=y,
            width=w,
            height=h,
            rotation=0,
            visible=True,
        )
        self.nextid += 1
        if point:
            obj["point"] = True
        if props:
            types = {"seatOf": "object", "color": "color", "radius": "float", "intensity": "float"}
            obj["properties"] = [
                dict(name=k, type=types.get(k, "string"), value=v) for k, v in props.items()
            ]
        self.layer(kind)["objects"].append(obj)
        return obj

    def prop(self, ts, name, x, bottom, *, seats=0, computer=False, group=""):
        gid, tile, p = self.tiles[(ts, name)]
        w, h = tile["imagewidth"], tile["imageheight"]
        obj = self.obj("props", x, bottom, w, h, name=name)
        obj["type"] = ""
        obj["gid"] = gid
        if p["collides"]:
            self.obj(
                "collision",
                x + p.get("footprintX", 0) * TILE,
                bottom - p["footprintH"] * TILE,
                p["footprintW"] * TILE,
                p["footprintH"] * TILE,
                name=name,
            )
        if seats:
            for i in range(seats):
                self.obj(
                    "seat",
                    x + 16 + i * TILE,
                    bottom - h + p["seatY"],
                    point=True,
                    facing=p["seatFacing"],
                    group=group or name,
                    seatOf=obj["id"],
                )
        if p.get("seatPart") == "back":
            frontname = name.removesuffix("-back") + "-front"
            front = self.prop(ts, frontname, x, bottom)
            front["properties"] = [dict(name="seatOf", type="object", value=obj["id"])]
        if computer:
            self.obj("computer", x + 32, bottom - 35, 32, 20)
        return obj

    def light(self, x, y, color, radius=80, intensity=0.4):
        self.obj("light", x, y, point=True, color=color, radius=radius, intensity=intensity)

    def raw(self):
        for i, layer in enumerate(self.layers, 1):
            layer["id"] = i
        return dict(
            type="map",
            version="1.10",
            tiledversion="1.11.2",
            orientation="orthogonal",
            renderorder="right-down",
            infinite=False,
            width=self.w,
            height=self.h,
            tilewidth=TILE,
            tileheight=TILE,
            nextlayerid=len(self.layers) + 1,
            nextobjectid=self.nextid,
            layers=self.layers,
            tilesets=self.refs,
        )


def listening():
    r = Room(12, 9, 8, warm=True)
    r.prop("fixtures", "night-window", 96, 64)
    r.prop("studio", "floor-speaker", 64, 128)
    r.prop("studio", "floor-speaker", 192, 128)
    r.prop("lpbar", "turntable", 128, 128)
    r.prop("studio", "rug-large", 96, 192)
    r.prop("lpbar", "coffee-table", 112, 192)
    r.prop("studio", "leather-sofa-back", 96, 256, seats=2, group="listening-sofa")
    r.prop("studio", "floor-lamp", 64, 256)
    r.prop("studio", "potted-plant", 192, 256)
    r.prop("studio", "desk-set", 256, 192, computer=True)
    r.prop("studio", "desk-chair-back", 288, 224, seats=1)
    r.prop("studio", "rug-small", 256, 128)
    r.obj("booth", 288, 96, 64, 64, name="open listening corner")
    r.prop("studio", "pop-filter-mic", 320, 160)
    r.prop("studio", "bookshelf", 32, 128)
    r.light(80, 212, "#ffffc46a", 110, 0.55)
    r.light(144, 100, "#ffffc46a", 100, 0.35)
    r.light(296, 182, "#ff9fd8ff", 60, 0.25)
    return r


def recording():
    r = Room(13, 10, 7)
    for x in (1, 2, 3, 4, 9, 10, 11):
        r.tile("walls", x, 0, "acoustic-panel")
        r.tile("walls", x, 1, "acoustic-panel-base")
    r.prop("studio", "mixing-console", 64, 128, computer=True)
    r.prop("studio", "monitor-speaker", 32, 128)
    r.prop("studio", "monitor-speaker", 160, 128)
    r.prop("studio", "desk-chair-back", 96, 160, seats=1)
    r.prop("studio", "rug-large", 64, 256)
    r.prop("studio", "leather-sofa-back", 64, 288, seats=2, group="control-sofa")
    r.prop("studio", "bass-trap", 32, 96)
    r.prop("studio", "bookshelf", 192, 288)
    r.prop("studio", "headphones", 320, 58)
    # Existing glass vocabulary, with an open doorway at row 6.
    for y, name in [
        (1, "glass-wall-cap"),
        (2, "glass-wall-pane-top"),
        (3, "glass-wall-pane-bottom"),
        (4, "glass-wall-pane"),
        (5, "glass-wall-end-top"),
        (7, "glass-wall-end-bottom"),
    ]:
        r.tile("glass", 9, y, name)
        # Exact alpha coverage of each 8px pane, including cap; opening stays walkable.
        r.obj("collision", 288, y * TILE, 8, TILE, name="vocal booth glass")
    for y in range(2, 9):
        for x in range(9, 12):
            r.tile("floor", x, y, "booth-floor-" + str(1 + (x + y) % 2))
    r.obj("booth", 296, 96, 88, 160, name="vocal booth")
    r.prop("studio", "pop-filter-mic", 352, 160)
    r.prop("studio", "bass-trap", 352, 96)
    r.prop("studio", "rug-small", 320, 224)
    r.prop("studio", "floor-lamp", 256, 288)
    r.light(112, 92, "#ff9fd8ff", 100, 0.4)
    r.light(344, 180, "#ffe8e2d0", 100, 0.4)
    r.light(272, 238, "#ffff6fa8", 70, 0.4)
    return r


def vinyl():
    r = Room(12, 10, 9, warm=True)
    for x in (32, 128, 224):
        r.prop("studio", "record-wall", x, 64)
    r.prop("studio", "turntable-counter", 64, 128)
    for x in (64, 96, 128):
        r.prop("lpbar", "bar-stool", x, 160, seats=1, group="bar")
    r.prop("studio", "desk-set", 224, 256, computer=True)
    r.prop("studio", "desk-chair-back", 256, 288, seats=1)
    r.prop("lpbar", "record-crate", 32, 224)
    r.prop("lpbar", "record-crate", 32, 256)
    r.prop("lpbar", "cafe-table", 128, 256)
    r.prop("lpbar", "cafe-chair-facing-right", 96, 256, seats=1, group="cafe")
    r.prop("lpbar", "cafe-chair-facing-left", 160, 256, seats=1, group="cafe")
    r.prop("studio", "rug-small", 224, 160)
    r.obj("booth", 224, 96, 64, 96, name="DJ guest corner")
    r.prop("studio", "pop-filter-mic", 320, 160)
    r.prop("studio", "potted-plant", 32, 288)
    r.light(96, 96, "#ffffc46a", 110, 0.5)
    r.light(192, 52, "#ffff6fa8", 90, 0.4)
    r.light(272, 140, "#ffffc46a", 70, 0.4)
    return r


def live():
    r = Room(16, 12, 2)
    for x in range(5, 14):
        r.tile("walls", x, 0, "acoustic-panel")
        r.tile("walls", x, 1, "acoustic-panel-base")
    for x in (192, 320):
        r.prop("studio", "stage-platform", x, 160)
    r.obj("booth", 192, 96, 256, 64, name="stage")
    r.prop("studio", "drum-kit", 288, 128)
    r.prop("studio", "amplifier", 192, 96)
    r.prop("studio", "amplifier", 416, 96)
    r.prop("studio", "pop-filter-mic", 384, 128)
    r.prop("studio", "floor-speaker", 160, 160)
    r.prop("studio", "floor-speaker", 448, 160)
    r.prop("studio", "desk-set", 32, 256, computer=True)
    r.prop("studio", "desk-chair-back", 64, 288, seats=1)
    for x in (224, 320):
        r.prop("lpbar", "corridor-bench", x, 352, seats=2, group="audience")
    r.prop("studio", "potted-plant", 448, 352)
    r.prop("studio", "floor-lamp", 128, 352)
    for x in (224, 320, 416):
        r.light(x, 100, "#ffff6fa8" if x == 320 else "#ff9fd8ff", 90, 0.5)
    r.light(144, 306, "#ffffc46a", 80, 0.4)
    return r


BUILDERS = dict(listening=listening, recording=recording, vinyl=vinyl, live=live)


def design_maps() -> dict[str, bytes]:
    return {f"studio-{name}.tmj": json_bytes(builder().raw()) for name, builder in BUILDERS.items()}


def write_maps(root: Path):
    for name, data in design_maps().items():
        (root / "maps" / name).write_bytes(data)


if __name__ == "__main__":
    from ..cli import find_repo_root

    write_maps(find_repo_root())
