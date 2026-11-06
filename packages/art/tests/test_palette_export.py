import json
from pathlib import Path

from loft_art.palette import PALETTE


def test_committed_palette_matches_source():
    path = Path(__file__).resolve().parents[3] / "apps/web/public/assets/art/palette.json"
    assert json.loads(path.read_text()) == [
        {"name": swatch.name, "rgb": list(swatch.rgb)} for swatch in PALETTE
    ]
