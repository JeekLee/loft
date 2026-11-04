"""LP bar (1F hall) and corridor props → ``props/lpbar/*.png`` + ``lpbar.tsj``.

``TILES`` order is the tile id order: append only (maps reference GIDs).
"""

from __future__ import annotations

from loft_art.props import counter, decor, lamps, music, seating, shelves, tables
from loft_art.props.base import tileset_outputs
from loft_art.registry import Generator

TILES = (
    *counter.PROPS,
    seating.BAR_STOOL,
    shelves.BACK_SHELF,
    lamps.PENDANT_FLOWER,
    lamps.PENDANT_DOME,
    music.TURNTABLE,
    shelves.LP_SHELF,
    seating.BOOTH_SOFA,
    tables.COFFEE_TABLE,
    tables.CAFE_TABLE,
    seating.CAFE_CHAIR_RIGHT,
    seating.CAFE_CHAIR_LEFT,
    decor.PIG,
    music.RECORD_CRATE,
    decor.COFFEE_MACHINE,
    decor.POTTED_PLANT,
    seating.CORRIDOR_BENCH,
    decor.WIRE_BASKET,
)


def build() -> dict[str, bytes]:
    return tileset_outputs("lpbar", TILES)


GENERATORS = [Generator("lpbar-props", build)]
