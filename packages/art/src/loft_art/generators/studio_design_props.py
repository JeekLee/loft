"""M18-only props; existing maps never embed this collection."""

from ..props.base import tileset_outputs
from ..props.studio_designs import TILES
from ..registry import Generator


def build():
    return tileset_outputs("studio-designs", TILES)


GENERATORS = [Generator("studio-design-props", build)]
