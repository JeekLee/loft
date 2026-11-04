import pytest

from loft_art import palette
from loft_art.grid import TILE, Canvas, SizeError, check_frame_size, check_size
from loft_art.palette import PaletteError


def test_tile_is_32():
    assert TILE == 32


@pytest.mark.parametrize("size", [(32, 32), (64, 32), (32, 96)])
def test_sizes_multiple_of_32_pass(size):
    check_size(*size)
    Canvas(*size)


@pytest.mark.parametrize("size", [(0, 32), (33, 32), (32, 16), (-32, 32)])
def test_sizes_not_multiple_of_32_fail(size):
    with pytest.raises(SizeError):
        check_size(*size)
    with pytest.raises(SizeError):
        Canvas(*size)


def test_part_canvas_skips_grid_check():
    c = Canvas(5, 7, grid=False)
    assert c.size == (5, 7)


def test_frame_size_is_exactly_32():
    check_frame_size(32, 32)
    with pytest.raises(SizeError):
        check_frame_size(64, 32)


def test_px_and_get_by_name():
    c = Canvas(32, 32)
    assert c.get(1, 2) is None
    c.px(1, 2, "WOOD_3")
    assert c.get(1, 2) == "WOOD_3"
    assert c.image().getpixel((1, 2)) == palette.rgba("WOOD_3")
    c.px(1, 2, None)
    assert c.get(1, 2) is None


def test_unknown_color_name_fails_at_draw_time():
    c = Canvas(32, 32)
    with pytest.raises(PaletteError):
        c.px(0, 0, "NOPE")


def test_rect_is_inclusive_and_clipped():
    c = Canvas(32, 32)
    c.rect(30, 30, 40, 40, "PINK")
    filled = {(x, y) for y in range(32) for x in range(32) if c.get(x, y)}
    assert filled == {(30, 30), (31, 30), (30, 31), (31, 31)}


def test_rect_cut_rounds_corners():
    c = Canvas(32, 32)
    c.rect(0, 0, 5, 5, "PINK", cut=2)
    assert c.get(0, 0) is None and c.get(1, 0) is None and c.get(0, 1) is None
    assert c.get(2, 0) == "PINK" and c.get(1, 1) == "PINK"
    assert c.get(5, 5) is None and c.get(4, 4) == "PINK"


def test_paste_copies_only_filled_pixels():
    base = Canvas(32, 32)
    base.fill("GREY_5")
    part = Canvas(2, 2, grid=False)
    part.px(0, 0, "PINK")
    base.paste(part, 10, 10)
    assert base.get(10, 10) == "PINK"
    assert base.get(11, 11) == "GREY_5"


def test_flipped_mirrors_horizontally():
    c = Canvas(32, 32)
    c.px(0, 3, "PINK")
    assert c.flipped().get(31, 3) == "PINK"


def test_from_image_rejects_out_of_palette():
    from PIL import Image

    im = Image.new("RGBA", (32, 32), (9, 9, 9, 255))
    with pytest.raises(PaletteError):
        Canvas.from_image(im)
