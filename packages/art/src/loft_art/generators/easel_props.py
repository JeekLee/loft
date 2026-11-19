"""M23 client-placed door easel → its own prop image and tileset catalogue.

The dedicated set avoids changing existing map-embedded tilesets. The client
loads the sprite directly and places it relative to doors; no map references
this set and the easel has no collision footprint in any source map.
"""

from loft_art.props.base import tileset_outputs
from loft_art.props.easel import STUDIO_EASEL
from loft_art.registry import Generator

TILES = (STUDIO_EASEL,)


def build() -> dict[str, bytes]:
    return tileset_outputs("easel", TILES)


GENERATORS = [Generator("easel-props", build)]
