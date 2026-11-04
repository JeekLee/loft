from loft_art.grid import Canvas
from loft_art.outline import darkest, outline


def filled(c):
    return {(x, y): c.get(x, y) for y in range(c.height) for x in range(c.width) if c.get(x, y)}


def test_outline_only_on_4_adjacent_empty_cells():
    c = Canvas(32, 32)
    c.px(10, 10, "PINK")
    out = outline(c, "OUTLINE")
    assert filled(out) == {
        (10, 10): "PINK",
        (9, 10): "OUTLINE",
        (11, 10): "OUTLINE",
        (10, 9): "OUTLINE",
        (10, 11): "OUTLINE",
    }


def test_outline_never_touches_diagonals_or_filled_cells():
    c = Canvas(32, 32)
    c.rect(4, 4, 6, 5, "WOOD_5")
    c.px(5, 6, "WOOD_2")
    out = outline(c, "OUTLINE")
    for (x, y), name in filled(c).items():
        assert out.get(x, y) == name
    expected = set()
    for x, y in filled(c):
        for nx, ny in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if c.get(nx, ny) is None:
                expected.add((nx, ny))
    got = {p for p, n in filled(out).items() if p not in filled(c)}
    assert got == expected
    assert (3, 3) not in got and (7, 6) not in got  # diagonal neighbours stay empty


def test_outline_is_a_single_pass_and_clipped_at_edges():
    c = Canvas(32, 32)
    c.px(0, 0, "PINK")
    out = outline(c, "INK")
    assert {p for p in filled(out)} == {(0, 0), (1, 0), (0, 1)}


def test_outline_does_not_mutate_input():
    c = Canvas(32, 32)
    c.px(3, 3, "PINK")
    outline(c, "OUTLINE")
    assert filled(c) == {(3, 3): "PINK"}


def test_darkest_picks_the_darkest_used_color():
    c = Canvas(32, 32)
    c.px(0, 0, "WOOD_8")
    c.px(1, 0, "WOOD_2")
    c.px(2, 0, "PAPER")
    assert darkest(c) == "WOOD_2"
