"""R13 studio cards, rendered from the same in-memory art as the build.

This also gates new source maps on layout regeneration and all map rules.
"""

from pathlib import Path
from tempfile import TemporaryDirectory

from PIL import Image

from ..cli import find_repo_root
from ..maps.render import BACKGROUND, render_map
from ..maps.studio_designs import DESIGNS, design_maps
from ..maps.tmj import load_map
from ..maps.validate import validate_file
from ..paths import ART
from ..preview import png
from ..registry import Generator, collect
from . import interior, lpbar_props, studio_design_props, studio_design_tiles, studio_props

CARD_SIZE = (240, 180)


def build() -> dict[str, bytes]:
    root = find_repo_root()
    sources = design_maps()
    for name, data in sources.items():
        if (root / "maps" / name).read_bytes() != data:
            raise ValueError(f"{name}: regenerate with python -m loft_art.maps.studio_designs")
    # Rendering from a temporary snapshot avoids a one-build lag when props change.
    assets = collect(
        (
            *interior.GENERATORS,
            *lpbar_props.GENERATORS,
            *studio_props.GENERATORS,
            *studio_design_props.GENERATORS,
            *studio_design_tiles.GENERATORS,
        )
    )
    out = {}
    with TemporaryDirectory() as directory:
        snapshot = Path(directory)
        for name, data in assets.items():
            target = snapshot / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
        for design, stem in DESIGNS.items():
            path = snapshot / "maps" / f"{stem}.tmj"
            path.write_bytes((root / "maps" / path.name).read_bytes())
            if design != "default" and (errors := validate_file(path)):
                raise ValueError("\n".join(map(str, errors)))
            image = render_map(load_map(path))
            scale = min(CARD_SIZE[0] / image.width, CARD_SIZE[1] / image.height)
            image = image.resize(
                (round(image.width * scale), round(image.height * scale)), Image.Resampling.NEAREST
            )
            card = Image.new("RGBA", CARD_SIZE, BACKGROUND)
            card.alpha_composite(
                image, ((card.width - image.width) // 2, (card.height - image.height) // 2)
            )
            out[f"{ART}/studio-designs/{design}.png"] = png(card)
    return out


GENERATORS = [Generator("studio-thumbnails", build)]
