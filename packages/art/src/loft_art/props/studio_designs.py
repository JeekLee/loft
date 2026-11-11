"""M18 room signatures, drawn with the shared palette at native resolution."""

from ..grid import Canvas
from .base import Prop, part, place
from .seating import corridor_bench


def floor_speaker() -> Canvas:
    d = part(22, 47)
    d.rect(0, 0, 21, 46, "WOOD_3", cut=1)
    d.rect(3, 3, 18, 42, "GREY_1")
    for y, r in [(10, 4), (29, 7)]:
        d.rect(11 - r, y - r, 11 + r, y + r, "GREY_5", cut=3)
        d.rect(9, y - 2, 13, y + 2, "INK", cut=1)
    d.hline(3, 18, 44, "GOLD_PALE")
    return place(d, 32, 64)


def mixing_console() -> Canvas:
    d = part(94, 39)
    d.rect(0, 8, 93, 29, "GREY_3", cut=2)
    d.rect(0, 8, 4, 29, "WOOD_9")
    d.rect(89, 8, 93, 29, "WOOD_9")
    for x in range(8, 64, 7):
        d.rect(x, 10, x + 3, 13, "SKY")
        d.vline(x + 1, 17, 25, "GREY_9")
        d.rect(x, 20 + (x % 3), x + 3, 21 + (x % 3), "BONE")
    d.rect(66, 0, 86, 13, "GREY_5")
    d.rect(68, 2, 84, 11, "GLASS_1")
    for x in range(70, 83, 3):
        d.vline(x, 5 + (x % 4), 9, "LED_GREEN")
    for x in (4, 87):
        d.rect(x, 30, x + 2, 38, "GREY_9")
    return place(d, 96, 64)


def record_wall() -> Canvas:
    d = part(94, 48)
    d.rect(0, 0, 93, 47, "WOOD_3")
    for row in range(3):
        for col in range(8):
            x, y = 3 + 11 * col, 2 + 15 * row
            color = ("BURGUNDY_5", "MINT", "AMBER", "VIOLET", "SKY", "BONE", "PINK", "WOOD_9")[
                (col + row * 3) % 8
            ]
            d.rect(x, y, x + 8, y + 11, color)
            d.rect(x + 2, y + 3, x + 6, y + 7, "GREY_1", cut=1)
            d.px(x + 4, y + 5, "BONE")
        d.hline(1, 92, 14 + 15 * row, "WOOD_10")
    return place(d, 96, 64, top=4)


def dj_counter() -> Canvas:
    d = part(94, 30)
    d.rect(0, 10, 93, 29, "WOOD_3")
    d.rect(2, 16, 91, 26, "WOOD_7")
    for x in range(7, 90, 8):
        d.vline(x, 17, 25, "WOOD_5")
    d.rect(0, 7, 93, 12, "WOOD_10")
    for x in (7, 63):
        d.rect(x, 0, x + 24, 7, "GREY_5")
        d.rect(x + 3, 1, x + 13, 6, "INK", cut=2)
        d.px(x + 8, 3, "PINK")
        d.vline(x + 19, 1, 5, "GREY_13")
    d.rect(37, 1, 55, 7, "GREY_2")
    for x in range(39, 54, 4):
        d.vline(x, 2, 6, "GREY_9")
    return place(d, 96, 32)


def amplifier() -> Canvas:
    d = part(26, 29)
    d.rect(7, 0, 18, 2, "GREY_9")
    d.rect(0, 3, 25, 28, "GREY_2", cut=1)
    d.rect(2, 9, 23, 25, "GREY_5")
    for y in range(10, 25, 3):
        for x in range(3, 23, 3):
            d.px(x, y, "GREY_7")
    for x in (4, 9, 14, 20):
        d.px(x, 5, "GOLD_PALE")
    return place(d, 32, 32)


def drums() -> Canvas:
    d = part(62, 49)
    for x in (6, 52):
        d.vline(x, 7, 43, "GREY_9")
        d.hline(x - 4, x + 4, 44, "GREY_9")
        d.rect(x - 5, 4, x + 5, 7, "AMBER", cut=1)
    for x, y, w in [(13, 13, 14), (34, 13, 14), (20, 27, 24)]:
        d.rect(x, y, x + w, y + 17, "BURGUNDY_3", cut=3)
        d.rect(x + 2, y + 2, x + w - 2, y + 14, "BURGUNDY_5", cut=3)
        d.hline(x + 3, x + w - 3, y + 2, "GREY_13")
        d.rect(x + 5, y + 5, x + w - 5, y + 11, "GREY_2", cut=2)
    d.hline(12, 47, 47, "GREY_9")
    return place(d, 64, 64)


def stage() -> Canvas:
    d = part(126, 62)
    d.rect(0, 0, 125, 61, "WOOD_3")
    d.rect(1, 1, 124, 49, "WOOD_5")
    for y in range(2, 49, 8):
        d.hline(1, 124, y, "WOOD_7")
        for x in range(10 + (y % 3) * 12, 125, 32):
            d.vline(x, y, min(y + 7, 49), "WOOD_3")
    d.hline(1, 124, 51, "WOOD_10")
    for x in range(3, 124, 8):
        d.vline(x, 54, 59, "WOOD_1")
    return place(d, 128, 64)


FLOOR_SPEAKER = Prop("floor-speaker", floor_speaker, collides=True)
MIXING_CONSOLE = Prop("mixing-console", mixing_console, collides=True)
RECORD_WALL = Prop("record-wall", record_wall, collides=False, wall_mounted=True, kind="wall-decor")
DJ_COUNTER = Prop("turntable-counter", dj_counter, collides=True)
AMPLIFIER = Prop("amplifier", amplifier, collides=True)
DRUMS = Prop("drum-kit", drums, collides=True, footprint_w=2)
STAGE = Prop("stage-platform", stage, collides=False, underlay=True)
TILES = (FLOOR_SPEAKER, MIXING_CONSOLE, RECORD_WALL, DJ_COUNTER, AMPLIFIER, DRUMS, STAGE)


def armchair() -> Canvas:
    from .seating import sofa

    return place(sofa(28, "BURGUNDY_5", "BURGUNDY_3", "BURGUNDY_6", (13, 19)), 32, 64)


def armchair_part(front: bool) -> Canvas:
    source = armchair()
    result = Canvas(32, 64)
    for y in range(64):
        for x in range(32):
            near = 45 <= y <= 60 or x <= 6 or x >= 25
            if (not near) == front:
                result.px(x, y, source.get(x, y))
    return result


def hifi_cabinet() -> Canvas:
    d = part(62, 44)
    d.rect(0, 12, 61, 40, "WOOD_3")
    d.hline(0, 61, 12, "WOOD_10")
    for x in (3, 58):
        d.rect(x, 41, x + 1, 43, "WOOD_1")
    d.rect(4, 18, 28, 26, "GREY_1")
    d.rect(6, 20, 13, 22, "AMBER")
    for x in (21, 25):
        d.rect(x, 20, x + 1, 23, "GREY_10")
    d.rect(4, 29, 28, 36, "GREY_2")
    d.hline(7, 23, 32, "GREY_9")
    d.rect(34, 0, 58, 13, "WOOD_5")
    d.rect(36, 2, 56, 11, "GLASS_1")
    d.hline(38, 51, 6, "BONE")
    d.rect(32, 13, 60, 15, "GREY_10")
    for x in range(35, 58, 4):
        d.rect(x, 22, x + 2, 36, ("BURGUNDY_5", "BONE", "WOOD_9")[x % 3])
    return place(d, 64, 64)


def record_cabinet() -> Canvas:
    d = part(62, 43)
    d.rect(0, 0, 61, 42, "WOOD_3")
    for row in (3, 23):
        for i, x in enumerate(range(4, 58, 4)):
            d.rect(
                x, row, x + 2, row + 14, ("AMBER", "WOOD_9", "BONE", "BURGUNDY_5", "MINT")[i % 5]
            )
        d.hline(1, 60, row + 16, "WOOD_10")
    return place(d, 64, 64)


def gear_rack() -> Canvas:
    d = part(26, 54)
    d.rect(0, 0, 25, 53, "GREY_1", cut=1)
    for y in range(4, 48, 9):
        d.rect(3, y, 22, y + 6, "GREY_4")
        d.rect(5, y + 2, 10, y + 4, "SKY" if y % 2 else "AMBER")
        for x in (15, 19):
            d.px(x, y + 2, "GREY_13")
        d.hline(4, 21, y + 6, "GREY_2")
    d.rect(3, 50, 5, 53, "GREY_9")
    d.rect(20, 50, 22, 53, "GREY_9")
    return place(d, 32, 64)


def cable_mat() -> Canvas:
    d = part(62, 22)
    for color, offset in [("GREY_1", 0), ("GREY_5", 4), ("WOOD_3", 8)]:
        d.hline(2 + offset, 43, 3 + offset, color)
        d.vline(43, 3 + offset, 18, color)
        d.hline(43, 59, 18, color)
    for x, y in [(1, 3), (6, 7), (10, 11), (58, 18)]:
        d.rect(x, y, x + 2, y + 2, "GREY_9")
    return place(d, 64, 32)


def foh_mixer() -> Canvas:
    d = part(62, 37)
    d.rect(0, 8, 61, 23, "GREY_2", cut=2)
    d.rect(3, 10, 58, 20, "GREY_4")
    for x in range(6, 55, 5):
        d.vline(x, 12, 19, "GREY_9")
        d.px(x, 13 + x % 5, "BONE")
        d.px(x, 10, "PINK" if x % 2 else "LED_GREEN")
    d.rect(36, 0, 57, 9, "GREY_1")
    d.rect(38, 2, 55, 7, "GLASS_1")
    for x in (4, 56):
        d.rect(x, 24, x + 2, 36, "GREY_6")
    return place(d, 64, 64)


def stage_monitor() -> Canvas:
    d = part(26, 18)
    d.rect(0, 6, 25, 17, "GREY_1", cut=2)
    d.rect(3, 0, 22, 11, "GREY_5", cut=2)
    for y in (3, 6, 9):
        d.hline(5, 20, y, "GREY_2")
    return place(d, 32, 32)


def light_truss() -> Canvas:
    d = part(126, 26)
    d.hline(0, 125, 2, "GREY_9")
    d.hline(0, 125, 9, "GREY_6")
    for x in range(2, 125, 12):
        for k in range(7):
            d.px(x + k, 2 + k, "GREY_9")
    for i, x in enumerate((12, 44, 76, 108)):
        d.rect(x, 10, x + 2, 15, "GREY_9")
        d.rect(x - 4, 15, x + 7, 23, "GREY_1", cut=2)
        d.rect(x - 2, 21, x + 5, 25, "PINK" if i % 2 else "SKY", cut=1)
    return place(d, 128, 32, top=0)


def audience_rug() -> Canvas:
    d = part(190, 94)
    d.rect(0, 0, 189, 93, "WALL_PLUM_1")
    d.rect(3, 3, 186, 90, "WALL_PLUM_2")
    d.rect(6, 6, 183, 87, "WALL_PLUM_1")
    for y in range(10, 87, 8):
        d.hline(9, 180, y, "WALL_PLUM_2")
    for x in range(3, 189, 6):
        d.vline(x, 0, 2, "BONE")
        d.vline(x, 91, 93, "BONE")
    return place(d, 192, 96)


def bar_back_shelf() -> Canvas:
    d = part(94, 50)
    d.rect(0, 0, 93, 49, "WOOD_1")
    for y in (20, 44):
        d.hline(0, 93, y, "WOOD_10")
        d.hline(0, 93, y + 2, "WOOD_3")
        for i, x in enumerate(range(5, 90, 11)):
            color = ("GLASS_1", "LEAF_1", "AMBER", "BURGUNDY_5")[i % 4]
            d.rect(x, y - 13, x + 5, y - 2, color, cut=1)
            d.rect(x + 2, y - 18, x + 3, y - 13, color)
            d.rect(x + 1, y - 9, x + 4, y - 6, "BONE")
    return place(d, 96, 64, top=5)


def bar_pendant() -> Canvas:
    d = part(62, 27)
    d.hline(0, 61, 0, "WOOD_3")
    for x in (12, 45):
        d.vline(x, 0, 15, "GREY_2")
        d.rect(x - 8, 16, x + 8, 23, "WOOD_3", cut=3)
        d.hline(x - 7, x + 7, 24, "AMBER")
    return place(d, 64, 32, top=0)


ARMCHAIR_BACK = Prop(
    "armchair-back",
    lambda: armchair_part(False),
    collides=True,
    seat_facing="up",
    seat_y=48,
    seat_part="back",
    part_facing="up",
)
ARMCHAIR_FRONT = Prop(
    "armchair-front",
    lambda: armchair_part(True),
    collides=False,
    seat_part="front",
    part_facing="up",
)
HIFI = Prop("hifi-cabinet", hifi_cabinet, collides=True)
RECORD_CABINET = Prop("record-cabinet", record_cabinet, collides=True)
GEAR_RACK = Prop("equipment-rack", gear_rack, collides=True)
CABLE_MAT = Prop("cable-mat", cable_mat, collides=False, underlay=True)
FOH = Prop("foh-mixer", foh_mixer, collides=True)
STAGE_MONITOR = Prop("stage-monitor", stage_monitor, collides=True)
TRUSS = Prop(
    "light-truss", light_truss, collides=False, wall_mounted=True, ceiling=True, kind="wall-decor"
)
AUDIENCE_RUG = Prop("audience-rug", audience_rug, collides=False, underlay=True)
BAR_SHELF = Prop(
    "bar-back-shelf", bar_back_shelf, collides=False, wall_mounted=True, kind="wall-decor"
)
BAR_PENDANT = Prop(
    "bar-pendant", bar_pendant, collides=False, wall_mounted=True, ceiling=True, kind="wall-decor"
)
AUDIENCE_BENCH = Prop("audience-bench", corridor_bench, collides=True, seat_facing="up", seat_y=19)
TILES += (
    ARMCHAIR_BACK,
    ARMCHAIR_FRONT,
    HIFI,
    RECORD_CABINET,
    GEAR_RACK,
    CABLE_MAT,
    FOH,
    STAGE_MONITOR,
    TRUSS,
    AUDIENCE_RUG,
    BAR_SHELF,
    BAR_PENDANT,
    AUDIENCE_BENCH,
)


def vinyl_exit_door() -> Canvas:
    """Bright brass/cream finish, retaining the shared exit's exact silhouette."""
    from ..interior.doors import glass_door
    from ..recolor import recolor

    return recolor(
        glass_door(),
        {"GREY_14": "BONE", "GLASS_2": "GLASS_3", "GREY_9": "GOLD_PALE"},
    )


TILES += (
    Prop(
        "vinyl-exit-door",
        vinyl_exit_door,
        collides=False,
        wall_mounted=True,
        kind="wall-decor",
    ),
)
