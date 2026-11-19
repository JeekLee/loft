"""A4: LP bar and studio prop tilesets (image-collection ``.tsj`` + PNGs)."""

import io
import json
import posixpath
import subprocess
import sys

import pytest
from PIL import Image

from loft_art import palette
from loft_art.build import check
from loft_art.cli import find_repo_root
from loft_art.generators import lpbar_props, studio_design_props, studio_props
from loft_art.registry import collect

ART = "apps/web/public/assets/art"
SETS = {
    "studio-designs": (
        studio_design_props,
        "maps/tilesets/studio-designs.tsj",
        f"{ART}/props/studio-designs",
    ),
    "lpbar": (lpbar_props, "maps/tilesets/lpbar.tsj", f"{ART}/props/lpbar"),
    "studio": (studio_props, "maps/tilesets/studio.tsj", f"{ART}/props/studio"),
}
CONTRACT = {
    "name": "string",
    "kind": "string",
    "collides": "bool",
    "footprintW": "int",
    "footprintH": "int",
    "wallMounted": "bool",
    "underlay": "bool",
    "ceiling": "bool",
}

# What the hall/corridor/studio mockups and design §4.2 need (R8).
REQUIRED = {
    "studio-designs": {p.name for p in studio_design_props.TILES},
    "lpbar": {
        "bar-counter",
        "bar-counter-end-left",
        "bar-counter-end-right",
        "bar-counter-corner-left",
        "bar-counter-leg-left",
        "bar-counter-leg-end-left",
        "bar-counter-order-sign",
        "bar-stool",
        "back-shelf",
        "pendant-flower",
        "pendant-dome",
        "turntable",
        "lp-shelf",
        "booth-sofa",
        "coffee-table",
        "cafe-table",
        "cafe-chair-facing-right",
        "cafe-chair-facing-left",
        "pig",
        "record-crate",
        "coffee-machine",
        "potted-plant",
        "corridor-bench",
        "wire-basket",
    },
    "studio": {
        "desk-set",
        "monitor-speaker",
        "leather-sofa",
        "rug-large",
        "rug-small",
        "pop-filter-mic",
        "headphones",
        "bass-trap",
        "bookshelf",
        "air-conditioner",
        "rail-light",
        "floor-lamp",
        "potted-plant",
        "desk-chair",
        "mood-lamp",
    },
}
SEATS = {
    "bar-stool": "up",
    "booth-sofa": "down",
    "cafe-chair-facing-right": "right",
    "cafe-chair-facing-left": "left",
    "corridor-bench": "down",
    "leather-sofa": "up",
    "desk-chair": "up",
    "leather-sofa-back": "up",
    "desk-chair-back": "up",
    "armchair-back": "up",
    "audience-bench": "up",
}
UNDERLAYS = {"rug-large", "rug-small", "stage-platform", "cable-mat", "audience-rug"}
CEILING = {"pendant-flower", "pendant-dome", "rail-light", "light-truss", "bar-pendant"}

# Tile id -> name, pinned: maps reference GIDs, so this list only grows.
PINNED = {
    "lpbar": [
        "bar-counter",
        "bar-counter-end-left",
        "bar-counter-end-right",
        "bar-counter-corner-left",
        "bar-counter-leg-left",
        "bar-counter-leg-end-left",
        "bar-counter-corner-right",
        "bar-counter-leg-right",
        "bar-counter-leg-end-right",
        "bar-counter-order-sign",
        "bar-stool",
        "back-shelf",
        "pendant-flower",
        "pendant-dome",
        "turntable",
        "lp-shelf",
        "booth-sofa",
        "coffee-table",
        "cafe-table",
        "cafe-chair-facing-right",
        "cafe-chair-facing-left",
        "pig",
        "record-crate",
        "coffee-machine",
        "potted-plant",
        "corridor-bench",
        "wire-basket",
    ],
    "studio": [
        "desk-set",
        "monitor-speaker",
        "leather-sofa",
        "rug-large",
        "rug-small",
        "pop-filter-mic",
        "headphones",
        "bass-trap",
        "bookshelf",
        "air-conditioner",
        "rail-light",
        "floor-lamp",
        "potted-plant",
        "desk-chair",
        "mood-lamp",
        "leather-sofa-back",
        "leather-sofa-front",
        "desk-chair-back",
        "desk-chair-front",
    ],
    "studio-designs": [
        "floor-speaker",
        "mixing-console",
        "record-wall",
        "turntable-counter",
        "amplifier",
        "drum-kit",
        "stage-platform",
        "armchair-back",
        "armchair-front",
        "hifi-cabinet",
        "record-cabinet",
        "equipment-rack",
        "cable-mat",
        "foh-mixer",
        "stage-monitor",
        "light-truss",
        "audience-rug",
        "bar-back-shelf",
        "bar-pendant",
        "audience-bench",
        "vinyl-exit-door",
        "default-exit-door",
        "listening-exit-door",
        "recording-exit-door",
        "live-exit-door",
        "framed-record-plate",
    ],
}


@pytest.fixture(scope="module")
def outputs():
    return {key: collect(mod.GENERATORS) for key, (mod, _, _) in SETS.items()}


def tileset(outputs, key):
    _, tsj, _ = SETS[key]
    return json.loads(outputs[key][tsj])


def props(tile):
    return {p["name"]: (p["type"], p["value"]) for p in tile["properties"]}


def values(tile):
    return {k: v for k, (_, v) in props(tile).items()}


def all_tiles(outputs):
    for key in SETS:
        for tile in tileset(outputs, key)["tiles"]:
            yield key, tile


def image_for(outputs, key, tile):
    """Resolve the tile image relative to the .tsj and load it from the build
    outputs (any generator may produce a shared image)."""
    _, tsj, _ = SETS[key]
    path = posixpath.normpath(posixpath.join(posixpath.dirname(tsj), tile["image"]))
    produced = {p: b for out in outputs.values() for p, b in out.items()}
    assert path in produced, f"{key}:{tile['image']} does not resolve to a built PNG"
    return Image.open(io.BytesIO(produced[path]))


def furniture_image(outputs, key, tile):
    im = image_for(outputs, key, tile)
    v = values(tile)
    if v.get("seatPart") == "back":
        name = v["name"].removesuffix("-back") + "-front"
        front = next(t for t in tileset(outputs, key)["tiles"] if values(t)["name"] == name)
        im = Image.alpha_composite(im, image_for(outputs, key, front))
    return im


def test_each_generator_writes_only_its_lane(outputs):
    for key, (_, tsj, img_dir) in SETS.items():
        for path in outputs[key]:
            assert path == tsj or (path.startswith(img_dir + "/") and path.endswith(".png"))


@pytest.mark.parametrize("key", sorted(SETS))
def test_tileset_is_a_tiled_image_collection(outputs, key):
    ts = tileset(outputs, key)
    assert ts["type"] == "tileset"
    assert ts["name"] == key
    assert ts["columns"] == 0
    assert ts["objectalignment"] == "bottomleft"
    assert ts["tilecount"] == len(ts["tiles"])
    assert [t["id"] for t in ts["tiles"]] == list(range(len(ts["tiles"])))
    assert ts["tilewidth"] == max(t["imagewidth"] for t in ts["tiles"])
    assert ts["tileheight"] == max(t["imageheight"] for t in ts["tiles"])


@pytest.mark.parametrize("key", sorted(SETS))
def test_catalogue_covers_the_mockups(outputs, key):
    names = [values(t)["name"] for t in tileset(outputs, key)["tiles"]]
    assert len(names) == len(set(names)), "tile names must be unique"
    assert REQUIRED[key] <= set(names), sorted(REQUIRED[key] - set(names))


def test_contract_properties_have_the_right_types(outputs):
    for key, tile in all_tiles(outputs):
        p = props(tile)
        for name, typ in CONTRACT.items():
            assert p.get(name, (None,))[0] == typ, (key, tile["id"], name)
        v = values(tile)
        assert v["kind"] in ("prop", "wall-decor")
        assert v["name"]
        if v.get("seat"):
            assert p["seat"] == ("bool", True)
            assert p["seatFacing"][0] == "string" and p["seatY"][0] == "int"
            assert v["seatFacing"] in ("up", "down", "left", "right")
        else:  # seat properties only on seats
            assert not {"seat", "seatFacing", "seatY"} & set(v)


def test_seats_and_facings(outputs):
    seats = {}
    for _, tile in all_tiles(outputs):
        v = values(tile)
        if v.get("seat"):
            seats[v["name"]] = v["seatFacing"]
            # R18: sitting is an interaction from a 4-adjacent walkable tile;
            # seat furniture is solid like any other furniture
            assert v["collides"], f"{v['name']}: seats collide (R18)"
    assert seats == SEATS


def test_seat_y_is_on_the_seat_surface(outputs):
    """``seatY`` (the sprite row where a sitter's `feet` go) is an opaque row in
    the sprite's middle columns: the cushion or stool top, not the legs' gap."""
    for key, tile in all_tiles(outputs):
        v = values(tile)
        if not v.get("seat"):
            continue
        im = furniture_image(outputs, key, tile)
        y = v["seatY"]
        assert 0 <= y < im.height, v["name"]
        row = [im.getpixel((x, y))[3] for x in range(im.width)]
        filled = [x for x, a in enumerate(row) if a]
        assert filled, f"{v['name']}: seatY {y} is a transparent row"
        # the surface spans the seat: at least 8 px wide without a gap
        assert max(filled) - min(filled) + 1 == len(filled) >= 8, (v["name"], y)


def test_rugs_are_walkable_underlays(outputs):
    for _, tile in all_tiles(outputs):
        v = values(tile)
        assert v["underlay"] == (v["name"] in UNDERLAYS)
        if v["underlay"]:
            assert not v["collides"] and not v["wallMounted"] and not v.get("seat")


def test_wall_mounted_pieces_do_not_collide(outputs):
    for _, tile in all_tiles(outputs):
        v = values(tile)
        if v["kind"] == "wall-decor":
            assert v["wallMounted"]
        if v["wallMounted"]:
            assert not v["collides"], v["name"]


def test_images_match_the_tileset_and_the_grid(outputs):
    for key, tile in all_tiles(outputs):
        im = image_for(outputs, key, tile)
        assert im.mode == "RGBA"
        assert im.size == (tile["imagewidth"], tile["imageheight"])
        assert im.width % 32 == 0 and im.height % 32 == 0


def test_images_are_palette_compliant_and_opaque_or_clear(outputs):
    for key, tile in all_tiles(outputs):
        im = image_for(outputs, key, tile)
        palette.check_image(im)  # raises on off-palette or partial alpha
        assert any(px[3] for px in palette.pixels(im)), f"{key}:{tile['id']} is empty"


def test_footprint_fits_and_is_drawn(outputs):
    for key, tile in all_tiles(outputs):
        v = values(tile)
        im = image_for(outputs, key, tile)
        fx = v.get("footprintX", 0)
        cols, rows = im.width // 32, im.height // 32
        assert v["footprintW"] >= 1 and fx + v["footprintW"] <= cols, v["name"]
        assert 1 <= v["footprintH"] <= rows, v["name"]
        if v["collides"]:
            # the collision footprint (bottom rows) covers something drawn
            x0, x1 = fx * 32, (fx + v["footprintW"]) * 32
            y0 = im.height - v["footprintH"] * 32
            alpha = im.getchannel("A")
            assert alpha.crop((x0, y0, x1, im.height)).getbbox(), v["name"]


def test_free_standing_props_stand_on_the_bottom_edge(outputs):
    """Bottom-left anchored objects: a floor prop's drawing reaches the last
    row or two, so its feet sit where Tiled places the object."""
    for key, tile in all_tiles(outputs):
        v = values(tile)
        if v["wallMounted"] or v["underlay"] or v.get("seatPart") == "front":
            continue
        im = furniture_image(outputs, key, tile)
        bbox = im.getchannel("A").getbbox()
        assert bbox[3] >= im.height - 1, f"{key}:{v['name']} floats {im.height - bbox[3]} px"


def test_sprites_are_outlined(outputs):
    """Every non-rug sprite carries the generated OUTLINE color."""
    outline = palette.rgba("OUTLINE")
    for key, tile in all_tiles(outputs):
        if values(tile)["underlay"]:
            continue
        im = image_for(outputs, key, tile)
        assert outline in set(palette.pixels(im)), f"{key}:{values(tile)['name']}"


def test_tile_ids_are_sequential_and_names_pinned(outputs):
    """Ids run 0..n-1 and each id keeps its pinned name; new tiles go at the
    end (extend PINNED), never in between."""
    for key in SETS:
        tiles = tileset(outputs, key)["tiles"]
        assert [t["id"] for t in tiles] == list(range(len(tiles)))
        names = [values(t)["name"] for t in tiles]
        assert names[: len(PINNED[key])] == PINNED[key]
        assert len(names) == len(PINNED[key]), "new tile: append its name to PINNED"


def test_ceiling_pieces_are_marked_and_hang_from_the_top(outputs):
    for key, tile in all_tiles(outputs):
        v = values(tile)
        assert v["ceiling"] == (v["name"] in CEILING)
        if v["ceiling"]:
            assert v["wallMounted"] and not v["collides"]
            bbox = image_for(outputs, key, tile).getchannel("A").getbbox()
            assert bbox[1] <= 1, f"{v['name']} must hang from the canvas top"


def test_wall_mounted_pieces_are_wall_decor(outputs):
    for _, tile in all_tiles(outputs):
        v = values(tile)
        assert v["wallMounted"] == (v["kind"] == "wall-decor"), v["name"]


def test_large_rug_keeps_the_mockup_proportions(outputs):
    tile = next(t for k, t in all_tiles(outputs) if values(t)["name"] == "rug-large")
    im = image_for(outputs, "studio", tile)
    x0, y0, x1, y1 = im.getchannel("A").getbbox()
    assert (x1 - x0, y1 - y0) == (96, 48)
    assert y1 == im.height  # lies on the bottom edge like every floor piece


def test_shared_plant_is_drawn_once():
    lp = next(t for t in lpbar_props.TILES if t.name == "potted-plant")
    st = next(t for t in studio_props.TILES if t.name == "potted-plant")
    assert st.image_set == "lpbar"
    assert st.draw is lp.draw
    assert lp.draw() is lp.draw()  # cached: one drawing per process


def test_build_is_deterministic_across_processes():
    code = (
        "import hashlib,sys\n"
        "from loft_art.generators import lpbar_props, studio_props, studio_design_props\n"
        "from loft_art.registry import collect\n"
        "out = collect(lpbar_props.GENERATORS + studio_props.GENERATORS"
        " + studio_design_props.GENERATORS)\n"
        "h = hashlib.sha256()\n"
        "[h.update(p.encode() + b) for p, b in out.items()]\n"
        "print(h.hexdigest())\n"
    )
    digests = {
        subprocess.run(
            [sys.executable, "-c", code],
            env={"PYTHONHASHSEED": seed, "PATH": ""},
            capture_output=True,
            text=True,
            check=True,
        ).stdout
        for seed in ("1", "2")
    }
    assert len(digests) == 1


def test_committed_outputs_are_up_to_date(outputs):
    root = find_repo_root()
    merged = {p: b for out in outputs.values() for p, b in out.items()}
    report = check(root, merged)
    assert not (report.missing or report.different or report.renumbered), report


@pytest.mark.parametrize(
    "key,name,width,height",
    [
        ("studio", "desk-set", (96, 96), (34, 36)),
        ("studio", "pop-filter-mic", (18, 20), (32, 36)),
        ("lpbar", "bar-stool", (16, 18), (20, 22)),
        ("lpbar", "corridor-bench", (56, 60), (16, 18)),
        ("studio", "floor-lamp", (14, 18), (44, 44)),
    ],
)
def test_m8_prop_scale(outputs, key, name, width, height):
    tile = next(t for t in tileset(outputs, key)["tiles"] if values(t)["name"] == name)
    im = image_for(outputs, key, tile)
    x0, y0, x1, y1 = im.getchannel("A").getbbox()
    assert width[0] <= x1 - x0 <= width[1], name
    assert height[0] <= y1 - y0 <= height[1], name
    assert y1 == im.height, name


def test_bench_supports_both_seat_centres(outputs):
    tile = next(
        t for t in tileset(outputs, "lpbar")["tiles"] if values(t)["name"] == "corridor-bench"
    )
    im = image_for(outputs, "lpbar", tile)
    y = values(tile)["seatY"]
    for centre in (16, 48):
        assert all(im.getpixel((x, y))[3] for x in range(centre - 6, centre + 7))


def test_mic_filter_is_at_standing_mouth_height(outputs):
    # Standing feet y31, mouth y(5+11): 15 px above the shared floor baseline.
    tile = next(
        t for t in tileset(outputs, "studio")["tiles"] if values(t)["name"] == "pop-filter-mic"
    )
    im = image_for(outputs, "studio", tile)
    mouth_y = im.height - 15
    assert im.getpixel((10, mouth_y)) == palette.rgba("GREY_6")  # filter mesh centre
    assert im.getpixel((6, mouth_y)) == palette.rgba("GREY_2")  # filter rim


def test_desk_body_height_without_laptop(outputs):
    tile = next(t for t in tileset(outputs, "studio")["tiles"] if values(t)["name"] == "desk-set")
    im = image_for(outputs, "studio", tile)
    # The left 6 px contain the table edge and its leg, with no desktop gear.
    # Measure outlined tabletop to floor independently of the complete bbox.
    body = im.getchannel("A").crop((0, 0, 6, im.height)).getbbox()
    assert body is not None
    assert body[3] == im.height
    assert 24 <= body[3] - body[1] <= 30
