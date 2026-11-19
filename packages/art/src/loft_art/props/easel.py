"""Small cork-board easel beside allocated studio doors (M23 mockup ①)."""

from ..grid import TILE, Canvas
from .base import Prop, part, place


def studio_easel() -> Canvas:
    # The mockup is drawn at 3x: its 48x78 easel becomes 16x26 outlined
    # pixels, beside a 32x64 door. Leave one row for the generated outline.
    d = part(14, 24)
    d.rect(1, 13, 2, 23, "WOOD_7")
    d.rect(11, 13, 12, 23, "WOOD_7")
    d.rect(6, 15, 7, 21, "WOOD_5")  # rear support visible between the feet
    d.rect(0, 0, 13, 16, "WOOD_7")
    d.hline(1, 12, 0, "WOOD_10")
    d.vline(0, 1, 15, "WOOD_10")
    d.rect(2, 2, 11, 14, "TAN_3")  # cork
    d.vline(2, 2, 14, "TAN_2")
    d.rect(3, 3, 6, 7, "BONE")
    d.rect(8, 4, 10, 8, "PAPER_LILAC")
    d.rect(4, 10, 7, 13, "BONE")
    for x, y in ((4, 3), (9, 4), (5, 10)):
        d.px(x, y, "BOOK_RUST")  # tiny muted pins; no text on the notes
    d.hline(0, 13, 16, "WOOD_5")  # board ledge
    return place(d, TILE, TILE)


STUDIO_EASEL = Prop("studio-easel", studio_easel, collides=False)
