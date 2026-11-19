"""The one Loft art palette.

Every pixel of every generated sprite is one of these named colors (or fully
transparent). Colors were harvested from the approved mockups (loft-kit
``draw*.py`` literals behind ``hall-lpbar.png``, ``floor-corridor.png``,
``avatar/*.png`` and ``studio-scene.png``), near-duplicates merged, then
grouped and named.

Rules:
- Order is stable. Append new colors at the end of the group they belong to
  (or a new group); never rename or reorder existing ones.
- Ramps run dark to light: ``WOOD_1`` is the darkest wood.
- Names are unique and so are RGB values (``name_of`` must be unambiguous);
  no two colors are closer than ``MIN_DISTANCE`` (reuse the existing one).
  A ramp may reuse a color from another group (e.g. the pink outfit uses the
  brand ``PINK``) instead of adding a near-duplicate.
"""

from __future__ import annotations

from collections.abc import Iterable, Mapping
from dataclasses import dataclass
from typing import NamedTuple

from PIL import Image

RGB = tuple[int, int, int]
RGBA = tuple[int, int, int, int]


class PaletteError(ValueError):
    """A color name or pixel that is not in the art palette."""


@dataclass(frozen=True)
class Swatch:
    name: str
    rgb: RGB
    group: str


_GROUPS: tuple[tuple[str, tuple[tuple[str, RGB], ...]], ...] = (
    (
        "outline",
        (
            ("INK", (21, 18, 29)),  # darkest ink: eyes, deep shadows, slits
            ("OUTLINE", (43, 34, 51)),  # default sprite outline
            ("OUTLINE_WARM", (60, 44, 36)),  # outline for warm wood props
        ),
    ),
    (
        "neutral",
        (
            ("GREY_1", (30, 29, 34)),  # electronics black
            ("GREY_2", (40, 36, 44)),
            ("GREY_3", (46, 44, 51)),
            ("GREY_4", (58, 58, 66)),
            ("GREY_5", (70, 70, 80)),
            ("GREY_6", (90, 90, 100)),
            ("GREY_7", (112, 108, 120)),
            ("GREY_8", (132, 130, 140)),  # studio wall
            ("GREY_9", (150, 150, 160)),  # metal
            ("GREY_10", (170, 170, 180)),
            ("GREY_11", (190, 190, 200)),
            ("GREY_12", (206, 206, 214)),
            ("GREY_13", (220, 220, 226)),
            ("GREY_14", (236, 236, 240)),
            ("GREY_15", (250, 250, 250)),
            ("WHITE", (255, 255, 255)),
            ("STUDIO_WALL_LIGHT", (146, 144, 154)),
        ),
    ),
    (
        "paper",
        (
            ("BONE", (236, 230, 220)),  # LP sleeves, paper, silver hair
            ("PAPER", (240, 236, 228)),  # white trim, labels
            ("PAPER_LILAC", (236, 230, 245)),  # books, notes
            ("PAPER_WARM", (250, 248, 240)),  # cups
        ),
    ),
    (
        "wood",
        (
            ("WOOD_1", (40, 26, 20)),
            ("WOOD_2", (48, 34, 30)),
            ("WOOD_3", (70, 50, 40)),
            ("WOOD_4", (80, 54, 38)),
            ("WOOD_5", (100, 66, 42)),
            ("WOOD_6", (110, 76, 52)),  # wall panel
            ("WOOD_7", (120, 84, 56)),  # chair rail, shelf edge
            ("WOOD_8", (140, 98, 64)),
            ("WOOD_9", (150, 104, 66)),  # counter top
            ("WOOD_10", (176, 126, 84)),  # counter highlight
            ("WOOD_PANEL_DARK", (92, 62, 44)),  # baseboard
        ),
    ),
    (
        "tan",
        (
            ("TAN_1", (146, 110, 70)),
            ("TAN_2", (176, 124, 76)),  # beige sofa shade
            ("TAN_3", (201, 150, 98)),  # beige sofa, light desk
            ("TAN_4", (222, 176, 124)),
            ("TAN_5", (226, 210, 176)),
            ("STUDIO_WOOD", (176, 138, 92)),  # studio wall wood trim
        ),
    ),
    (
        "door",
        (
            ("DOORWOOD_1", (84, 64, 56)),  # vacant door
            ("DOORWOOD_2", (96, 74, 64)),
            ("DOOR_FRAME", (60, 44, 70)),
        ),
    ),
    (
        "carpet",
        (
            ("BURGUNDY_1", (90, 30, 44)),
            ("BURGUNDY_2", (118, 30, 46)),  # LP bar carpet
            ("BURGUNDY_3", (132, 36, 52)),
            ("BURGUNDY_4", (146, 44, 60)),
            ("BURGUNDY_5", (150, 56, 76)),  # booth sofa, runner
            ("BURGUNDY_6", (176, 80, 100)),
            ("DUSK_1", (28, 23, 36)),  # studio carpet, darkest
            ("DUSK_2", (36, 30, 46)),
            ("DUSK_3", (48, 41, 64)),
            ("DUSK_4", (62, 54, 82)),
            ("DUSK_5", (78, 69, 102)),
            ("RUNNER_GOLD", (200, 150, 90)),  # carpet runner edge
        ),
    ),
    (
        "wall",
        (
            ("WALL_CREAM_1", (160, 138, 124)),
            ("WALL_CREAM_2", (168, 146, 130)),
            ("WALL_CREAM_3", (178, 156, 140)),
            ("CEILING_BAND", (88, 82, 92)),
            ("WALL_PLUM_1", (70, 62, 92)),
            ("WALL_PLUM_2", (92, 74, 102)),
            ("WALL_PLUM_3", (104, 84, 116)),
            ("ACOUSTIC_1", (96, 70, 120)),
        ),
    ),
    (
        "glass",
        (
            ("GLASS_1", (138, 196, 236)),
            ("GLASS_2", (176, 208, 214)),
            ("GLASS_3", (200, 230, 255)),  # lens, glass highlight
            ("GLASS_4", (220, 240, 244)),
            ("SCREEN_BLUE", (100, 160, 210)),  # monitor UI
        ),
    ),
    (
        "night",
        (
            ("NIGHT_1", (22, 24, 52)),  # night sky through windows
            ("NIGHT_2", (34, 32, 64)),  # skyline silhouettes
            ("NIGHT_3", (52, 50, 92)),
            ("MOON", (240, 236, 210)),
        ),
    ),
    (
        "plant",
        (
            ("LEAF_1", (58, 120, 66)),
            ("LEAF_2", (88, 160, 86)),
            ("LEAF_3", (110, 186, 120)),
            ("POT_1", (176, 98, 66)),
            ("POT_2", (200, 120, 84)),
        ),
    ),
    (
        "accent",
        (
            ("PINK", (255, 92, 138)),  # brand neon, ORDER sign, call button
            ("PINK_PALE", (255, 180, 200)),
            ("VIOLET", (180, 108, 255)),
            ("VIOLET_DEEP", (108, 64, 140)),  # velvet
            ("VIOLET_DARK", (84, 48, 112)),
            ("AMBER", (255, 180, 84)),
            ("MINT", (94, 227, 161)),
            ("SKY", (110, 150, 230)),
            ("SKY_PALE", (180, 220, 255)),
            ("GOLD", (214, 172, 82)),
            ("GOLD_PALE", (230, 200, 120)),  # door handles
            ("WARM_LIGHT", (255, 214, 120)),  # lit windows, warm strips
            ("LAMP_GLOW", (255, 226, 160)),  # sconce shade
            ("LAMP_WHITE", (255, 248, 230)),  # pendant bulb
            ("LAMP_YELLOW", (255, 214, 90)),  # pendant shade
            ("ORANGE", (255, 140, 60)),
            ("RED", (220, 80, 80)),
            ("RED_LED", (240, 70, 70)),
            ("RED_DEEP", (196, 50, 60)),
            ("LED_GREEN", (110, 220, 140)),
            ("MAGENTA", (240, 120, 200)),
            ("BOOK_GREEN", (120, 200, 140)),
            ("BOOK_RUST", (200, 120, 70)),
            ("BOOK_PURPLE", (140, 100, 200)),
            ("BOOK_RED", (214, 84, 84)),
            ("BOOK_BLUE", (84, 140, 214)),
            ("PAPER_YELLOW", (255, 214, 140)),  # board notes
            ("SUNBURST_1", (120, 40, 24)),  # guitar
            ("SUNBURST_2", (196, 92, 36)),
            ("SUNBURST_3", (240, 176, 64)),
            ("GRILLE_1", (96, 82, 68)),  # amp grille
            ("GRILLE_2", (120, 104, 86)),
        ),
    ),
    (
        "misc",
        (
            ("PIG_SHADE", (184, 92, 96)),  # piggy bank
            ("PIG", (214, 120, 120)),
        ),
    ),
    (
        "face",
        (("BLUSH", (242, 150, 150)),),
    ),
    (
        "skin",
        (
            ("SKIN_1_SHADE", (232, 186, 156)),
            ("SKIN_1", (255, 224, 196)),
            ("SKIN_2_SHADE", (226, 170, 140)),
            ("SKIN_2", (247, 211, 182)),
            ("SKIN_3_SHADE", (194, 140, 100)),
            ("SKIN_3", (222, 172, 130)),
            ("SKIN_4_SHADE", (148, 96, 64)),
            ("SKIN_4", (176, 120, 84)),
            ("SKIN_5_SHADE", (96, 60, 40)),
            ("SKIN_5", (120, 78, 54)),
        ),
    ),
    (
        "hair",
        (
            ("HAIR_PLUM_SHADE", (55, 39, 69)),
            ("HAIR_PLUM", (74, 52, 92)),
            ("HAIR_PLUM_LIGHT", (106, 78, 130)),
            ("HAIR_BROWN_SHADE", (90, 54, 30)),
            ("HAIR_BROWN", (120, 72, 40)),
            ("HAIR_BROWN_LIGHT", (150, 90, 50)),
            ("HAIR_BLONDE_SHADE", (160, 120, 54)),
            ("HAIR_BLONDE", (214, 160, 72)),
            ("HAIR_BLONDE_LIGHT", (238, 196, 110)),
            ("HAIR_ROSE_SHADE", (147, 63, 72)),
            ("HAIR_ROSE", (196, 84, 96)),
            ("HAIR_ROSE_LIGHT", (226, 124, 132)),
            ("HAIR_BLUE_SHADE", (82, 112, 172)),
            ("HAIR_BLUE_LIGHT", (150, 184, 245)),
            ("HAIR_SILVER_SHADE", (177, 172, 165)),
            ("HAIR_MINT_SHADE", (70, 135, 105)),
            ("HAIR_MINT", (94, 180, 140)),
            ("HAIR_MINT_LIGHT", (130, 206, 170)),
        ),
    ),
    (
        "outfit",
        (
            ("OUTFIT_ORANGE_SHADE", (196, 88, 58)),
            ("OUTFIT_ORANGE", (234, 120, 76)),
            ("OUTFIT_ORANGE_LIGHT", (255, 150, 104)),
            ("OUTFIT_BLUE_SHADE", (62, 116, 180)),
            ("OUTFIT_BLUE", (86, 150, 214)),
            ("OUTFIT_BLUE_LIGHT", (120, 178, 232)),
            ("OUTFIT_GREEN_SHADE", (76, 140, 92)),
            ("OUTFIT_GREEN", (104, 176, 120)),
            ("OUTFIT_GREEN_LIGHT", (140, 200, 150)),
            ("OUTFIT_VIOLET_SHADE", (144, 86, 204)),
            ("OUTFIT_VIOLET_LIGHT", (206, 150, 255)),
            ("OUTFIT_CREAM_SHADE", (206, 194, 176)),
            ("OUTFIT_CREAM", (240, 228, 210)),
            ("OUTFIT_CHARCOAL", (60, 60, 72)),
            ("OUTFIT_CHARCOAL_LIGHT", (84, 84, 98)),
            ("OUTFIT_PINK_SHADE", (204, 73, 110)),
            ("OUTFIT_PINK_LIGHT", (255, 140, 175)),
            ("OUTFIT_MUSTARD_SHADE", (188, 156, 70)),
            ("OUTFIT_MUSTARD", (236, 196, 88)),
            ("OUTFIT_MUSTARD_LIGHT", (250, 220, 130)),
        ),
    ),
    (
        "clothing",
        (
            ("PANTS_SHADE", (46, 52, 76)),
            ("PANTS", (58, 66, 96)),
            ("DENIM", (70, 100, 160)),  # overalls
        ),
    ),
    (
        "exit-door",
        (
            ("EXIT_GLASS", (159, 195, 204)),
            ("EXIT_GLASS_LIGHT", (185, 216, 222)),
            ("EXIT_GLASS_EDGE", (134, 170, 179)),
            ("EXIT_WINDOW", (93, 127, 138)),
            ("EXIT_BRASS", (201, 162, 74)),
            ("EXIT_BRASS_DARK", (138, 106, 46)),
            ("EXIT_BRASS_LIGHT", (243, 220, 140)),
        ),
    ),
)

PALETTE: tuple[Swatch, ...] = tuple(
    Swatch(name, rgb, group) for group, entries in _GROUPS for name, rgb in entries
)
GROUPS: Mapping[str, tuple[str, ...]] = {
    group: tuple(name for name, _ in entries) for group, entries in _GROUPS
}
NAMES: tuple[str, ...] = tuple(s.name for s in PALETTE)

_BY_NAME: dict[str, RGB] = {s.name: s.rgb for s in PALETTE}
_BY_RGB: dict[RGB, str] = {s.rgb: s.name for s in PALETTE}
if len(_BY_NAME) != len(PALETTE) or len(_BY_RGB) != len(PALETTE):  # pragma: no cover
    raise PaletteError("palette names and colors must be unique")


MIN_DISTANCE = 6.0  # Euclidean RGB distance between any two palette colors


class Ramp(NamedTuple):
    """Shades of one material, dark to light. ``light`` may be absent."""

    shade: str
    base: str
    light: str | None = None


# Avatar ramps, matching the approved avatar kit (5 skins, 8 hair colors,
# 8 outfit colors). Keys are stable option ids used in file names.
SKIN_TONES: tuple[Ramp, ...] = (
    Ramp("SKIN_1_SHADE", "SKIN_1"),
    Ramp("SKIN_2_SHADE", "SKIN_2"),
    Ramp("SKIN_3_SHADE", "SKIN_3"),
    Ramp("SKIN_4_SHADE", "SKIN_4"),
    Ramp("SKIN_5_SHADE", "SKIN_5"),
)
HAIR_COLORS: Mapping[str, Ramp] = {
    "plum": Ramp("HAIR_PLUM_SHADE", "HAIR_PLUM", "HAIR_PLUM_LIGHT"),
    "black": Ramp("GREY_3", "GREY_4", "GREY_6"),  # lifted off OUTLINE so the silhouette reads
    "brown": Ramp("HAIR_BROWN_SHADE", "HAIR_BROWN", "HAIR_BROWN_LIGHT"),
    "blonde": Ramp("HAIR_BLONDE_SHADE", "HAIR_BLONDE", "HAIR_BLONDE_LIGHT"),
    "rose": Ramp("HAIR_ROSE_SHADE", "HAIR_ROSE", "HAIR_ROSE_LIGHT"),
    "blue": Ramp("HAIR_BLUE_SHADE", "SKY", "HAIR_BLUE_LIGHT"),
    "silver": Ramp("HAIR_SILVER_SHADE", "BONE", "PAPER_WARM"),
    "mint": Ramp("HAIR_MINT_SHADE", "HAIR_MINT", "HAIR_MINT_LIGHT"),
}
OUTFIT_COLORS: Mapping[str, Ramp] = {
    "orange": Ramp("OUTFIT_ORANGE_SHADE", "OUTFIT_ORANGE", "OUTFIT_ORANGE_LIGHT"),
    "blue": Ramp("OUTFIT_BLUE_SHADE", "OUTFIT_BLUE", "OUTFIT_BLUE_LIGHT"),
    "green": Ramp("OUTFIT_GREEN_SHADE", "OUTFIT_GREEN", "OUTFIT_GREEN_LIGHT"),
    "violet": Ramp("OUTFIT_VIOLET_SHADE", "VIOLET", "OUTFIT_VIOLET_LIGHT"),
    "cream": Ramp("OUTFIT_CREAM_SHADE", "OUTFIT_CREAM", "PAPER_WARM"),
    "charcoal": Ramp("GREY_3", "OUTFIT_CHARCOAL", "OUTFIT_CHARCOAL_LIGHT"),
    "pink": Ramp("OUTFIT_PINK_SHADE", "PINK", "OUTFIT_PINK_LIGHT"),
    "mustard": Ramp("OUTFIT_MUSTARD_SHADE", "OUTFIT_MUSTARD", "OUTFIT_MUSTARD_LIGHT"),
}


def rgb(name: str) -> RGB:
    """RGB of a palette color name; raises PaletteError for unknown names."""
    try:
        return _BY_NAME[name]
    except KeyError:
        raise PaletteError(f"unknown palette color {name!r}") from None


def rgba(name: str) -> RGBA:
    return (*rgb(name), 255)


def name_of(color: Iterable[int]) -> str:
    """Palette name of an RGB or opaque RGBA color; raises PaletteError."""
    c = tuple(color)
    if len(c) == 4:
        if c[3] != 255:
            raise PaletteError(f"color {c} is not opaque")
        c = c[:3]
    try:
        return _BY_RGB[c]  # type: ignore[index]
    except KeyError:
        raise PaletteError(f"color {c} is not in the art palette") from None


def is_in_palette(color: Iterable[int]) -> bool:
    try:
        name_of(color)
    except PaletteError:
        return False
    return True


def pixels(image: Image.Image) -> list[RGBA]:
    """RGBA pixels of ``image`` in row-major order."""
    data = (image if image.mode == "RGBA" else image.convert("RGBA")).tobytes()
    it = iter(data)
    return list(zip(it, it, it, it, strict=True))


def normalized(image: Image.Image) -> Image.Image:
    """RGBA copy with every fully transparent pixel set to (0, 0, 0, 0), so
    hidden RGB under alpha 0 never changes output bytes."""
    im = image.convert("RGBA")
    clear = (0, 0, 0, 0)
    im.putdata([px if px[3] else clear for px in pixels(im)])
    return im


def check_image(image: Image.Image) -> None:
    """Raise PaletteError at the first pixel that is neither fully transparent
    nor an opaque palette color. Partial alpha is always an error."""
    im = image if image.mode == "RGBA" else image.convert("RGBA")
    width = im.width
    seen: set[tuple[int, int, int, int]] = set()
    for i, px in enumerate(pixels(im)):
        if px in seen:
            continue
        a = px[3]
        if a == 0:
            continue
        x, y = i % width, i // width
        if a != 255:
            raise PaletteError(f"pixel ({x}, {y}) has partial alpha {a}; use 0 or 255")
        if px[:3] not in _BY_RGB:
            raise PaletteError(f"pixel ({x}, {y}) color {px[:3]} is not in the art palette")
        seen.add(px)
