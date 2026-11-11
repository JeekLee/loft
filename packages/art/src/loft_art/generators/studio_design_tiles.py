"""M18-only floor/wall atlas, isolated from the original interior tileset."""

from ..interior import studio_designs
from ..paths import ART, TILESETS
from ..registry import Generator
from ..sheet import pack, png_bytes
from ..tiled import GridTile, grid_tileset, tileset_bytes

TILES = (
    *(
        (
            GridTile(f"{design}-floor-{variant}", "floor", collides=False),
            studio_designs.floor(design, variant),
        )
        for design in ("listening", "recording", "vinyl", "live")
        for variant in (1, 2)
    ),
    *(
        (
            GridTile(f"{design}-wall-{part}", "wall", collides=True),
            studio_designs.wall(design, top=part == "top"),
        )
        for design in ("listening", "recording", "vinyl", "live")
        for part in ("top", "base")
    ),
)


def build():
    image = pack([canvas for _, canvas in TILES], 8)
    png = f"{ART}/tiles/studio-design-interior.png"
    tsj = f"{TILESETS}/studio-design-interior.tsj"
    data = grid_tileset(
        name="studio-design-interior",
        tsj_path=tsj,
        image_path=png,
        image=image,
        tiles=[tile for tile, _ in TILES],
    )
    return {png: png_bytes(image), tsj: tileset_bytes(data)}


GENERATORS = [Generator("studio-design-tiles", build)]
