"""M23 door easel: small, static, non-colliding client-placed floor prop."""

import io
import json

import pytest
from PIL import Image

from loft_art import palette
from loft_art.registry import collect, discover

PNG = "apps/web/public/assets/art/props/easel/studio-easel.png"
TSJ = "maps/tilesets/easel.tsj"


@pytest.fixture(scope="module")
def generated():
    outputs = collect(g for g in discover() if g.name == "easel-props")
    return outputs, Image.open(io.BytesIO(outputs[PNG]))


def test_easel_is_one_tile_with_mockup_scale_and_floor_contact(generated):
    _, image = generated
    assert image.size == (32, 32)
    assert image.getchannel("A").getbbox() == (8, 6, 24, 32)
    assert image.getpixel((16, 0))[3] == 0
    assert image.getpixel((0, 31))[3] == 0


def test_easel_uses_only_opaque_palette_colors_and_clear_background(generated):
    _, image = generated
    palette.check_image(image)
    assert {p[3] for p in palette.pixels(image)} == {0, 255}
    assert {palette.rgba(n) for n in ("WOOD_7", "TAN_3", "BONE", "PAPER_LILAC")} <= set(
        palette.pixels(image)
    )


def test_easel_outline_is_the_automatic_four_neighbour_border(generated):
    _, image = generated
    edge = palette.rgba("OUTLINE")
    assert edge in set(palette.pixels(image))
    for y in range(image.height):
        for x in range(image.width):
            p = image.getpixel((x, y))
            neighbours = [
                image.getpixel((nx, ny))
                for nx, ny in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1))
                if 0 <= nx < image.width and 0 <= ny < image.height
            ]
            if p == edge:
                assert any(n[3] and n != edge for n in neighbours)
            elif p[3]:
                assert all(n[3] for n in neighbours)


def test_easel_registry_exports_a_static_non_colliding_floor_prop(generated):
    outputs, _ = generated
    tileset = json.loads(outputs[TSJ])
    assert tileset["name"] == "easel"
    assert len(tileset["tiles"]) == 1
    tile = tileset["tiles"][0]
    properties = {p["name"]: p["value"] for p in tile["properties"]}
    assert tile["id"] == 0
    assert properties["name"] == "studio-easel"
    assert properties["collides"] is False
    assert properties["wallMounted"] is False
    assert properties["underlay"] is False
    assert "animation" not in tile
    assert (tile["imagewidth"], tile["imageheight"]) == (32, 32)
    assert tile["image"].endswith("/props/easel/studio-easel.png")
