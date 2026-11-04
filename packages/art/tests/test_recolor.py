import pytest
from PIL import Image

from loft_art import palette
from loft_art.grid import Canvas
from loft_art.palette import PaletteError
from loft_art.recolor import ramp_map, recolor


def test_recolor_maps_names_and_keeps_others():
    c = Canvas(32, 32)
    c.px(0, 0, "PINK")
    c.px(1, 0, "OUTLINE")
    out = recolor(c, {"PINK": "MINT"})
    assert out.get(0, 0) == "MINT"
    assert out.get(1, 0) == "OUTLINE"
    assert out.get(2, 0) is None
    assert c.get(0, 0) == "PINK"


def test_recolor_is_simultaneous_not_chained():
    c = Canvas(32, 32)
    c.px(0, 0, "PINK")
    c.px(1, 0, "MINT")
    out = recolor(c, {"PINK": "MINT", "MINT": "PINK"})
    assert (out.get(0, 0), out.get(1, 0)) == ("MINT", "PINK")


@pytest.mark.parametrize("mapping", [{"NOPE": "PINK"}, {"PINK": "NOPE"}])
def test_recolor_refuses_out_of_palette_names(mapping):
    with pytest.raises(PaletteError):
        recolor(Canvas(32, 32), mapping)


def test_recolor_refuses_out_of_palette_input_image():
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    im.putpixel((0, 0), (1, 2, 3, 255))
    with pytest.raises(PaletteError):
        recolor(im, {"PINK": "MINT"})


def test_ramp_map_pairs_shades():
    src = palette.HAIR_COLORS["plum"]
    dst = palette.HAIR_COLORS["blonde"]
    m = ramp_map(src, dst)
    assert m == {src.shade: dst.shade, src.base: dst.base, src.light: dst.light}
