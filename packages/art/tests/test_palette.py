import pytest
from PIL import Image

from loft_art import palette
from loft_art.palette import PaletteError


def test_names_and_colors_are_unique():
    names = [s.name for s in palette.PALETTE]
    colors = [s.rgb for s in palette.PALETTE]
    assert len(names) == len(set(names))
    assert len(colors) == len(set(colors))


def test_no_near_duplicate_colors():
    swatches = palette.PALETTE
    for i, a in enumerate(swatches):
        for b in swatches[i + 1 :]:
            dist = sum((x - y) ** 2 for x, y in zip(a.rgb, b.rgb, strict=True)) ** 0.5
            assert dist >= palette.MIN_DISTANCE, (a.name, b.name, dist)


def test_names_are_upper_snake():
    for s in palette.PALETTE:
        assert s.name.replace("_", "").isalnum() and s.name.upper() == s.name


def test_avatar_ramps_match_the_kit_counts():
    assert len(palette.SKIN_TONES) == 5
    assert len(palette.HAIR_COLORS) == 8
    assert len(palette.OUTFIT_COLORS) == 8


def test_every_ramp_refers_to_palette_names():
    ramps = [*palette.SKIN_TONES, *palette.HAIR_COLORS.values(), *palette.OUTFIT_COLORS.values()]
    for ramp in ramps:
        for name in ramp:
            if name is not None:
                palette.rgb(name)


def test_rgb_and_name_roundtrip():
    assert palette.rgb("OUTLINE") == (43, 34, 51)
    assert palette.rgba("OUTLINE") == (43, 34, 51, 255)
    assert palette.name_of((43, 34, 51, 255)) == "OUTLINE"
    assert palette.name_of((43, 34, 51)) == "OUTLINE"


def test_unknown_name_fails():
    with pytest.raises(PaletteError):
        palette.rgb("NOT_A_COLOR")


def test_out_of_palette_color_fails():
    with pytest.raises(PaletteError):
        palette.name_of((1, 2, 3, 255))


def test_check_image_rejects_out_of_palette_pixel():
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    im.putpixel((3, 4), palette.rgba("WOOD_3"))
    palette.check_image(im)
    im.putpixel((5, 6), (1, 2, 3, 255))
    with pytest.raises(PaletteError, match=r"\(5, 6\)"):
        palette.check_image(im)


def test_check_image_rejects_partial_alpha():
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    r, g, b = palette.rgb("PINK")
    im.putpixel((0, 0), (r, g, b, 128))
    with pytest.raises(PaletteError, match="alpha"):
        palette.check_image(im)


def test_groups_cover_every_color_once():
    grouped = [name for names in palette.GROUPS.values() for name in names]
    assert grouped == [s.name for s in palette.PALETTE]
