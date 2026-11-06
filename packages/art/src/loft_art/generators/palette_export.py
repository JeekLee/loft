"""The shared, ordered opaque art palette for browser quantization and server validation."""

from loft_art.palette import PALETTE
from loft_art.paths import ART
from loft_art.registry import Generator
from loft_art.sheet import json_bytes


def build() -> dict[str, bytes]:
    return {
        f"{ART}/palette.json": json_bytes(
            [{"name": swatch.name, "rgb": list(swatch.rgb)} for swatch in PALETTE]
        )
    }


GENERATORS = [Generator("palette-export", build)]
