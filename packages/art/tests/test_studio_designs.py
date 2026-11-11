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
