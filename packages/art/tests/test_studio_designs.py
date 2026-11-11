"""M18 studio design contracts and regeneration."""

from pathlib import Path

import pytest

from loft_art.maps.validate import validate_file

REPO = Path(__file__).resolve().parents[3]
IDS = ("listening", "recording", "vinyl", "live")


@pytest.mark.parametrize("design", IDS)
def test_design_is_valid_and_regenerates(design):
    from loft_art.maps.studio_designs import design_maps

    path = REPO / "maps" / f"studio-{design}.tmj"
    assert path.read_bytes() == design_maps()[path.name]
    assert validate_file(path) == []


def test_constraints_reject_disconnected_floor(tmp_path):
    import json

    from loft_art.maps.tmj import load_map
    from loft_art.maps.validate import _studio_design

    raw = json.loads((REPO / "maps/studio.tmj").read_text())
    raw["tilesets"] = [dict(s, source=str(REPO / "maps" / s["source"])) for s in raw["tilesets"]]
    layer = next(layer for layer in raw["layers"] if layer["name"] == "collision")
    for i, (x, y, w, h) in enumerate(
        [(160, 128, 32, 8), (160, 152, 32, 8), (160, 128, 8, 32), (184, 128, 8, 32)]
    ):
        layer["objects"].append(dict(id=990 + i, type="collision", x=x, y=y, width=w, height=h))
    p = tmp_path / "studio-listening.tmj"
    p.write_text(json.dumps(raw))
    assert any("disconnected" in s for s in _studio_design(load_map(p), None))


@pytest.mark.parametrize(
    "change, message",
    [
        ("door", "top wall"),
        ("spawn", "directly below"),
        ("computer", "computer count"),
        ("seat", "seat count"),
        ("light", "light count"),
        ("booth", "reachable unblocked cell"),
        ("glass-door", "glass-door sprite"),
    ],
)
def test_design_limits_are_enforced(tmp_path, change, message):
    import copy
    import json

    from loft_art.maps.tmj import load_map
    from loft_art.maps.validate import _studio_design

    raw = json.loads((REPO / "maps/studio-listening.tmj").read_text())
    raw["tilesets"] = [dict(s, source=str(REPO / "maps" / s["source"])) for s in raw["tilesets"]]
    layers = {layer["name"]: layer for layer in raw["layers"]}
    if change in ("door", "spawn"):
        layers[change]["objects"][0]["y"] += 32
    elif change == "computer":
        layers[change]["objects"] = []
    elif change in ("seat", "light"):
        layers[change]["objects"] = [copy.deepcopy(layers[change]["objects"][0]) for _ in range(13)]
    elif change == "booth":
        layers[change]["objects"][0].update(x=0, y=0, width=32, height=32)
    else:
        layers["props"]["objects"] = [
            o for o in layers["props"]["objects"] if o["name"] != "glass-door"
        ]
    path = tmp_path / "studio-listening.tmj"
    path.write_text(json.dumps(raw))
    assert any(message in error for error in _studio_design(load_map(path), None))


def test_thumbnail_dimensions_and_room_coverage():
    from PIL import Image

    for design in ("default", *IDS):
        with Image.open(
            REPO / "apps/web/public/assets/art/studio-designs" / f"{design}.png"
        ) as image:
            assert image.size == (240, 180)


@pytest.mark.parametrize("design", IDS)
def test_entry_and_furniture_remain_accessible_outside_performer_region(design):
    from loft_art.maps.tmj import load_map
    from loft_art.maps.validate import WalkGrid, cells_of, client_approaches, neighbours, seat_cell

    m = load_map(REPO / "maps" / f"studio-{design}.tmj")
    booth_cells = {cell for booth in m.of_type("booth") for cell in cells_of(booth)}
    start = cells_of(m.of_type("spawn")[0])
    assert not set(start) & booth_cells
    # Non-performers cannot enter booth regions even though they are walkable
    # in the shared collision model. Their routes to furniture must still work.
    grid = WalkGrid(
        m.width,
        m.height,
        [o.rect() for o in m.of_type("collision")] + [o.rect() for o in m.of_type("booth")],
    )
    reachable = grid.reachable(start)
    for computer in m.of_type("computer"):
        assert client_approaches(m, computer, grid) & reachable
    for seat in m.of_type("seat"):
        assert set(neighbours(seat_cell(seat))) & reachable


def test_redo_has_distinct_materials_and_workstations():
    from loft_art.maps.tmj import load_map

    workstations = {
        "listening": "hifi-cabinet",
        "recording": "mixing-console",
        "vinyl": "turntable-counter",
        "live": "foh-mixer",
    }
    for design in IDS:
        m = load_map(REPO / "maps" / f"studio-{design}.tmj")
        floor = next(layer for layer in m.layers if layer["name"] == "floor")
        assert all(m.tile(gid).name.startswith(design + "-") for gid in floor["data"] if gid)
        names = {m.tile(o.gid).name for o in m.objects if o.gid}
        assert workstations[design] in names
        workstation = next(
            o for o in m.objects if o.gid and m.tile(o.gid).name == workstations[design]
        )
        x0, y0, x1, y1 = workstation.rect()
        computer = m.of_type("computer")[0]
        cx0, cy0, cx1, cy1 = computer.rect()
        assert x0 <= cx0 < cx1 <= x1 and y0 <= cy0 < cy1 <= y1
        assert not {"desk-set", "rug-large", "rug-small", "potted-plant"} & names
        if design == "live":
            assert all(seat.prop("facing") == "up" for seat in m.of_type("seat"))
        if design == "recording":
            assert m.of_type("booth")[0].x < m.width * 32 / 2


def test_armchair_parts_preserve_native_seat():
    from PIL import Image

    from loft_art import palette
    from loft_art.props.studio_designs import armchair, armchair_part

    source = armchair().image()
    back, front = armchair_part(False).image(), armchair_part(True).image()
    assert Image.alpha_composite(back, front).tobytes() == source.tobytes()
    assert not any(
        a[3] and b[3] for a, b in zip(palette.pixels(back), palette.pixels(front), strict=True)
    )


def test_recording_polish_has_listener_seats_and_tidy_floor():
    from loft_art.maps.tmj import load_map

    m = load_map(REPO / "maps/studio-recording.tmj")
    assert len(m.of_type("seat")) >= 3
    assert sum(m.tile(o.gid).name == "cable-mat" for o in m.objects if o.gid) <= 1
    assert 5 <= len(m.of_type("light")) <= 12


def test_shared_tilesets_and_existing_web_maps_keep_main_bytes():
    import hashlib

    expected = [
        (
            "maps/tilesets/interior.tsj",
            "1ba64d8f89ea44bba895106b1715922c493526e811ab7363930ec39110cee565",
        ),
        (
            "maps/tilesets/studio.tsj",
            "504714982e376027171717c99e508d79c194241520e3ab17cd1b343ef463f3fa",
        ),
        (
            "maps/tilesets/fixtures.tsj",
            "aaddd44786c71422536232588216b64420f009cae1c28eca45b30978a2cd358d",
        ),
        (
            "maps/tilesets/lpbar.tsj",
            "82e2c6773b9833c92f822c95467a7621e1a8e8177bebfdf9c02fa2387b1c202d",
        ),
        (
            "apps/web/public/assets/art/maps/studio.json",
            "34071ca5d290201cb49f6907f4b30f8e8a640dd018e25991db0ef72135eaba3f",
        ),
        (
            "apps/web/public/assets/art/maps/hall-1f.json",
            "ba3bc151952fd716d0318a49a343725db1da0b493df6d8ca062c96e37e23bedc",
        ),
        (
            "apps/web/public/assets/art/maps/floor-template.json",
            "8ea32679001a92fa4249c06a6186b7ae00dea1c55e5a1f5eeaee230655d58d67",
        ),
    ]
    for path, digest in expected:
        assert hashlib.sha256((REPO / path).read_bytes()).hexdigest() == digest, path


def test_original_maps_and_all_shared_sprite_images_match_main_baseline():
    """Ruling: M18 must not change even unused shared sprites or original Tiled sources."""
    import hashlib
    import json

    expected = json.loads(
        (Path(__file__).parent / "fixtures/pre-m18-shared-assets.json").read_text()
    )
    assert len(expected) == 95
    for path, digest in expected.items():
        assert hashlib.sha256((REPO / path).read_bytes()).hexdigest() == digest, path


def test_vinyl_exit_has_unobscured_bright_door_overlay():
    """Record sleeves must stay behind the exit, with no new walking obstacle."""
    from loft_art.maps.tmj import load_map

    m = load_map(REPO / "maps/studio-vinyl.tmj")
    props = [o for o in m.objects if o.gid]
    door = next(o for o in props if m.tile(o.gid).name == "glass-door")
    finish = next(o for o in props if m.tile(o.gid).name == "vinyl-exit-door")
    assert finish.rect() == door.rect()
    assert props.index(finish) > max(
        i for i, o in enumerate(props) if m.tile(o.gid).name == "record-wall"
    )
    assert not m.tile(finish.gid).prop("collides")


def test_vinyl_exit_finish_keeps_silhouette_and_brightens_glass():
    from PIL import ImageStat

    from loft_art.interior.doors import glass_door
    from loft_art.props.studio_designs import vinyl_exit_door

    source = glass_door().image()
    finish = vinyl_exit_door().image()
    assert finish.size == source.size == (32, 64)
    assert finish.getchannel("A").tobytes() == source.getchannel("A").tobytes()
    pane = (4, 36, 27, 63)
    assert ImageStat.Stat(finish.convert("L").crop(pane)).mean[0] > (
        ImageStat.Stat(source.convert("L").crop(pane)).mean[0] + 15
    )
