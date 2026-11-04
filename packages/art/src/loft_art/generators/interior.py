"""A3: interior grid tileset and fixtures image-collection tileset."""

from __future__ import annotations

from loft_art.interior.tileset import build_fixtures, build_interior
from loft_art.registry import Generator

GENERATORS = [
    Generator("interior-tiles", build_interior),
    Generator("fixtures", build_fixtures),
]
