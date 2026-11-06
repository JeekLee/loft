import json

import pytest

from loft_art import palette
from loft_art.interior.doors import studio_door
from loft_art.interior.tileset import build_fixtures


@pytest.mark.parametrize("state", ["occupied", "locked"])
@pytest.mark.parametrize(
    "color,pal", [("sky", "SKY"), ("orange", "ORANGE"), ("leaf", "LEAF_3"), ("bone", "BONE")]
)
def test_new_plate_palette_swap(state, color, pal):
    image = studio_door(state, color).image()
    assert image.getpixel((15, 9)) == palette.rgba(pal)
    master = studio_door(state).image()
    for y in range(64):
        for x in range(32):
            expected = (
                palette.rgba(pal)
                if master.getpixel((x, y)) == palette.rgba("VIOLET")
                else master.getpixel((x, y))
            )
            assert image.getpixel((x, y)) == expected


def test_photo_frame_and_metadata():
    image = studio_door("occupied").image()
    for y in range(17, 39):
        for x in range(5, 27):
            assert image.getpixel((x, y)) == palette.rgba(
                "OUTLINE" if x in (5, 26) or y in (17, 38) else "WOOD_8"
            )
    tiles = json.loads(build_fixtures()["maps/tilesets/fixtures.tsj"])["tiles"]
    filled = [
        t
        for t in tiles
        if any(
            p["name"] == "doorState" and p["value"] in ("occupied", "locked")
            for p in t["properties"]
        )
    ]
    filled = [
        t
        for t in filled
        if not any(p["name"] == "name" and p["value"].endswith("-legacy") for p in t["properties"])
    ]
    assert len(filled) == 16
    for tile in filled:
        assert (
            next(p["value"] for p in tile["properties"] if p["name"] == "photoRect") == "6,18,20,20"
        )


def test_pipeline_rejects_a_broken_window_frame():
    from loft_art.interior.doors import validate_photo_window

    broken = studio_door("occupied")
    broken.px(5, 17, "WOOD_8")
    with pytest.raises(ValueError, match="frame"):
        validate_photo_window(broken)


def test_flag_off_preserves_the_old_panel_and_plate():
    image = studio_door("occupied", customized=False)
    assert image.get(5, 17) == "WOOD_7"
    assert image.get(5, 18) == "WOOD_8"
    assert image.get(26, 38) == "WOOD_8"
    assert image.get(15, 9) == "VIOLET"
