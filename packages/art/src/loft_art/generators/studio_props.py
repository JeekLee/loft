"""Studio (control room + booth) props → ``props/studio/*.png`` + ``studio.tsj``.

``TILES`` order is the tile id order: append only (maps reference GIDs).
The potted plant reuses the LP bar sprite (``props/lpbar/potted-plant.png``).
"""

from __future__ import annotations

from dataclasses import replace

from loft_art.props import decor, lamps, music, rugs, seating, shelves, studio_designs
from loft_art.props.base import tileset_outputs
from loft_art.registry import Generator

TILES = (
    music.DESK_SET,
    music.MONITOR_SPEAKER,
    seating.LEATHER_SOFA,
    rugs.RUG_LARGE,
    rugs.RUG_SMALL,
    music.POP_FILTER_MIC,
    music.HEADPHONES,
    decor.BASS_TRAP,
    shelves.BOOKSHELF,
    decor.AIR_CONDITIONER,
    lamps.RAIL_LIGHT,
    lamps.FLOOR_LAMP,
    replace(decor.POTTED_PLANT, image_set="lpbar"),
    seating.DESK_CHAIR,
    lamps.MOOD_LAMP,
    seating.LEATHER_SOFA_BACK,
    seating.LEATHER_SOFA_FRONT,
    seating.DESK_CHAIR_BACK,
    seating.DESK_CHAIR_FRONT,
    *studio_designs.TILES,
)


def build() -> dict[str, bytes]:
    return tileset_outputs("studio", TILES)


GENERATORS = [Generator("studio-props", build)]
