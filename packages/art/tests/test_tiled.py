import json

import pytest

from loft_art.grid import Canvas
from loft_art.tiled import (
    TILED_FORMAT_VERSION,
    TILED_VERSION,
    GridTile,
    SpriteTile,
    TilesetError,
    collection_tileset,
    grid_tileset,
    relative_image_path,
    tiled_properties,
    tileset_bytes,
)

ART = "apps/web/public/assets/art"


def props(tile):
    return {p["name"]: (p["type"], p["value"]) for p in tile["properties"]}


def test_relative_image_path_is_relative_to_the_tsj():
    assert (
        relative_image_path("maps/tilesets/lpbar.tsj", f"{ART}/props/lpbar/stool.png")
        == "../../apps/web/public/assets/art/props/lpbar/stool.png"
    )


def test_property_types():
    got = tiled_properties({"b": True, "a": 2, "c": 1.5, "d": "x"})
    assert got == [
        {"name": "a", "type": "int", "value": 2},
        {"name": "b", "type": "bool", "value": True},
        {"name": "c", "type": "float", "value": 1.5},
        {"name": "d", "type": "string", "value": "x"},
    ]


def test_grid_tileset_shape():
    ts = grid_tileset(
        name="interior",
        tsj_path="maps/tilesets/interior.tsj",
        image_path=f"{ART}/tiles/interior.png",
        image=Canvas(128, 64),
        tiles=[
            GridTile("wood-floor", "floor", collides=False),
            GridTile("cream-wall", "wall", collides=True, extra={"variant": 2}),
        ],
    )
    assert ts["type"] == "tileset"
    assert ts["tiledversion"] == TILED_VERSION
    assert ts["version"] == TILED_FORMAT_VERSION
    assert ts["name"] == "interior"
    assert (ts["tilewidth"], ts["tileheight"]) == (32, 32)
    assert ts["columns"] == 4
    assert ts["tilecount"] == 8
    assert ts["image"] == "../../apps/web/public/assets/art/tiles/interior.png"
    assert (ts["imagewidth"], ts["imageheight"]) == (128, 64)
    assert [t["id"] for t in ts["tiles"]] == [0, 1]
    assert props(ts["tiles"][0]) == {
        "name": ("string", "wood-floor"),
        "kind": ("string", "floor"),
        "collides": ("bool", False),
    }
    assert props(ts["tiles"][1])["variant"] == ("int", 2)


def test_collection_tileset_shape():
    ts = collection_tileset(
        name="lpbar",
        tsj_path="maps/tilesets/lpbar.tsj",
        tiles=[
            SpriteTile(
                "stool",
                "prop",
                collides=True,
                image=f"{ART}/props/lpbar/stool.png",
                canvas=Canvas(32, 32),
                footprint_w=1,
                footprint_h=1,
                seat_facing="up",
            ),
            SpriteTile(
                "shelf",
                "wall-decor",
                collides=False,
                image=f"{ART}/props/lpbar/shelf.png",
                canvas=Canvas(96, 64),
                footprint_w=3,
                footprint_h=1,
                wall_mounted=True,
                footprint_x=0,
            ),
        ],
    )
    assert ts["type"] == "tileset"
    assert ts["columns"] == 0
    assert ts["tilecount"] == 2
    assert (ts["tilewidth"], ts["tileheight"]) == (96, 64)
    assert ts["grid"] == {"height": 1, "orientation": "orthogonal", "width": 1}
    stool, shelf = ts["tiles"]
    assert stool["id"] == 0 and shelf["id"] == 1
    assert stool["image"] == "../../apps/web/public/assets/art/props/lpbar/stool.png"
    assert (shelf["imagewidth"], shelf["imageheight"]) == (96, 64)
    assert props(stool) == {
        "name": ("string", "stool"),
        "kind": ("string", "prop"),
        "collides": ("bool", True),
        "footprintW": ("int", 1),
        "footprintH": ("int", 1),
        "wallMounted": ("bool", False),
        "seat": ("bool", True),
        "seatFacing": ("string", "up"),
    }
    assert "seat" not in props(shelf)  # seat properties only on seats
    assert "seatFacing" not in props(shelf)
    assert props(shelf)["footprintX"] == ("int", 0)
    assert props(shelf)["wallMounted"] == ("bool", True)


def test_tileset_bytes_is_valid_json_with_trailing_newline():
    ts = grid_tileset(
        name="t",
        tsj_path="maps/tilesets/t.tsj",
        image_path=f"{ART}/tiles/t.png",
        image=Canvas(32, 32),
        tiles=[GridTile("a", "floor", collides=False)],
    )
    data = tileset_bytes(ts)
    assert data.endswith(b"\n")
    assert json.loads(data) == ts


def sprite(**kw):
    base = dict(
        name="x",
        kind="prop",
        collides=False,
        image=f"{ART}/props/x.png",
        canvas=Canvas(32, 32),
        footprint_w=1,
        footprint_h=1,
    )
    size = kw.pop("size", None)
    if size:
        base["canvas"] = Canvas(*size, grid=False)
    base.update(kw)
    return SpriteTile(**base)


@pytest.mark.parametrize(
    "tiles",
    [
        [],
        [sprite(), sprite()],  # duplicate names
        [sprite(kind="floor")],
        [sprite(size=(33, 32))],
        [sprite(footprint_w=2)],
        [sprite(footprint_h=0)],
        [sprite(seat_facing="north")],
        [sprite(extra={"name": "y"})],
    ],
)
def test_collection_tileset_rejects_contract_violations(tiles):
    with pytest.raises(TilesetError):
        collection_tileset(name="x", tsj_path="maps/tilesets/x.tsj", tiles=tiles)


@pytest.mark.parametrize(
    ("tiles", "w"),
    [
        ([GridTile("a", "prop", collides=False)], 32),
        ([GridTile("a", "floor", collides=False)] * 2, 64),
        ([GridTile("a", "floor", collides=False), GridTile("b", "floor", collides=False)], 32),
        ([GridTile("a", "floor", collides=False)], 48),
    ],
)
def test_grid_tileset_rejects_contract_violations(tiles, w):
    with pytest.raises(TilesetError):
        grid_tileset(
            name="x",
            tsj_path="maps/tilesets/x.tsj",
            image_path=f"{ART}/tiles/x.png",
            image=Canvas(w, 32, grid=False),
            tiles=tiles,
        )


def test_sprite_size_comes_from_its_canvas():
    t = sprite(size=(64, 96), footprint_w=2)
    assert (t.width, t.height) == (64, 96)
    ts = collection_tileset(name="x", tsj_path="maps/tilesets/x.tsj", tiles=[t])
    assert (ts["tiles"][0]["imagewidth"], ts["tiles"][0]["imageheight"]) == (64, 96)
