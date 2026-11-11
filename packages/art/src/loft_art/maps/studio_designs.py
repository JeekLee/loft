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
    def __init__(self, width: int, height: int, door: int, *, design: str):
        from ..generators.web_maps import tileset_outputs

        self.w, self.h = width, height
        warm = design in ("listening", "vinyl")
        self.tiles = {}
        self.refs = []
        outputs = tileset_outputs()
        for name, first in [
            ("interior", 1),
            ("fixtures", 1001),
            ("lpbar", 2001),
            ("studio", 3001),
            ("studio-design-interior", 4001),
            ("studio-designs", 5001),
        ]:
            self.refs.append(dict(firstgid=first, source=f"tilesets/{name}.tsj"))
            ts = json.loads(outputs[f"maps/tilesets/{name}.tsj"])
            for tile in ts["tiles"]:
                props = {p["name"]: p["value"] for p in tile["properties"]}
                self.tiles[(name, props["name"])] = (first + tile["id"], tile, props)
        # Layouts resolve by semantic family/name; their M18-only names now
        # live in dedicated tilesets, preserving every original shared tileset.
        for (family, name), value in list(self.tiles.items()):
            if family == "studio-design-interior":
                self.tiles[("interior", name)] = value
            elif family == "studio-designs":
                self.tiles[("studio", name)] = value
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
                    self.tile("floor", x, y, f"{design}-floor-{1 + (x + y) % 2}")
                wall = None
                if y < 2:
                    wall = f"{design}-wall-{'top' if y == 0 else 'base'}"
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
    r = Room(12, 9, 8, design="listening")
    r.prop("fixtures", "night-window", 160, 64)
    r.prop("studio", "hifi-cabinet", 128, 128)
    r.obj("computer", 162, 85, 26, 20, name="hi-fi laptop")
    for x in (96, 224):
        r.prop("studio", "floor-speaker", x, 128)
    for x in (32, 288):
        r.prop("studio", "record-cabinet", x, 128)
    r.prop("lpbar", "coffee-table", 128, 192)
    r.prop("studio", "leather-sofa-back", 128, 256, seats=2, group="listening-sofa")
    for x in (64, 224):
        r.prop("studio", "armchair-back", x, 224, seats=1, group="listening-armchairs")
    for x in (32, 288):
        r.prop("studio", "floor-lamp", x, 256)
        r.light(x + 16, 210, "#ffffc46a", 116, 0.65)
    r.obj("booth", 288, 128, 64, 64, name="listening performance alcove")
    r.light(168, 90, "#ffffc46a", 92, 0.3)
    return r


def recording():
    r = Room(13, 10, 7, design="recording")
    # A left-side tracking booth opens at row 5; the control island is central.
    for y, name in [
        (1, "glass-wall-cap"),
        (2, "glass-wall-pane-top"),
        (3, "glass-wall-pane-bottom"),
        (4, "glass-wall-end-top"),
    ]:
        r.tile("glass", 4, y, name)
        r.obj("collision", 128, y * TILE, 8, TILE, name="tracking booth glass")
    r.obj("booth", 32, 64, 96, 128, name="left tracking booth")
    r.prop("studio", "pop-filter-mic", 64, 128)
    r.prop("studio", "bass-trap", 32, 96)
    r.prop("studio", "headphones", 64, 56)
    r.prop("studio", "mixing-console", 192, 224)
    r.obj("computer", 258, 185, 24, 18, name="console display")
    r.prop("studio", "desk-chair-back", 224, 256, seats=1, group="engineer")
    for x in (160, 288):
        r.prop("studio", "monitor-speaker", x, 224)
    for x in (160, 288, 320, 352):
        r.prop("studio", "equipment-rack", x, 128)
    for x in (32, 64, 352):
        r.prop("studio", "equipment-rack", x, 288)
    r.prop("studio", "desk-chair-back", 288, 256, seats=1, group="producer")
    r.prop("studio", "pop-filter-mic", 32, 224)
    r.prop("studio", "cable-mat", 288, 160)
    r.prop("studio", "leather-sofa-back", 160, 288, seats=2, group="listeners")
    r.prop("studio", "mood-lamp", 320, 224)
    r.light(80, 112, "#ff9fd8ff", 92, 0.4)
    r.light(260, 180, "#ff9fd8ff", 115, 0.55)
    r.light(336, 210, "#ffffc46a", 100, 0.6)
    r.light(192, 252, "#ffffc46a", 100, 0.35)
    r.light(224, 96, "#ffe8e2d0", 140, 0.3)
    r.light(336, 82, "#ff5ee3a1", 70, 0.22)
    return r


def vinyl():
    r = Room(12, 10, 9, design="vinyl")
    r.prop("studio", "bar-back-shelf", 32, 64)
    for x in (128, 224):
        r.prop("studio", "record-wall", x, 64)
    r.prop("studio", "bar-pendant", 128, 32)
    for x in (32, 64, 96, 128):
        r.prop("lpbar", "bar-counter", x, 160)
    r.prop("studio", "turntable-counter", 160, 160)
    r.obj("computer", 192, 132, 32, 16, name="DJ controls")
    for x in (64, 128, 192, 256):
        r.prop("lpbar", "bar-stool", x, 192, seats=1, group="bar")
    r.obj("booth", 32, 64, 128, 64, name="behind the bar DJ area")
    r.prop("studio", "pop-filter-mic", 32, 96)
    r.prop("lpbar", "cafe-table", 96, 256)
    r.prop("lpbar", "cafe-chair-facing-right", 64, 256, seats=1, group="cafe")
    r.prop("lpbar", "cafe-chair-facing-left", 128, 256, seats=1, group="cafe")
    r.prop("studio", "record-cabinet", 256, 288)
    for y in (256, 288):
        r.prop("lpbar", "record-crate", 32, y)
    for x in (144, 177):
        r.light(x, 48, "#ffffc46a", 110, 0.65)
    r.light(72, 72, "#ffffb454", 90, 0.4)
    r.light(272, 64, "#ffff6fa8", 88, 0.35)
    # Wall decorations draw in object order. The shelf overlaps this column;
    # finish the existing exit above it without changing any interaction geometry.
    r.prop("studio", "vinyl-exit-door", 9 * TILE, 2 * TILE)
    return r


def live():
    r = Room(16, 12, 2, design="live")
    for x in (160, 288):
        r.prop("studio", "light-truss", x, 32)
        r.prop("studio", "stage-platform", x, 192)
    r.obj("booth", 160, 128, 256, 64, name="stage")
    r.prop("studio", "drum-kit", 256, 160)
    for x in (160, 384):
        r.prop("studio", "amplifier", x, 160)
    r.prop("studio", "pop-filter-mic", 352, 160)
    for x in (192, 352):
        r.prop("studio", "stage-monitor", x, 192)
    for x in (128, 416):
        r.prop("studio", "floor-speaker", x, 192)
    r.prop("studio", "audience-rug", 160, 320)
    r.prop("studio", "foh-mixer", 32, 288)
    r.obj("computer", 68, 249, 24, 18, name="FOH display")
    r.prop("studio", "desk-chair-back", 64, 320, seats=1, group="sound engineer")
    r.prop("studio", "equipment-rack", 128, 352)
    r.prop("studio", "cable-mat", 32, 320)
    for x in (192, 288):
        r.prop("studio", "audience-bench", x, 352, seats=2, group="audience")
    for i, x in enumerate((176, 208, 272, 304, 368, 400)):
        r.light(x, 110, "#ffff6fa8" if i % 2 else "#ff9fd8ff", 125, 0.55)
    r.light(76, 250, "#ff9fd8ff", 60, 0.2)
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
