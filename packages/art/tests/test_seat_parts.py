"""Split parts preserve empty furniture and its existing tile ids."""

import pytest
from PIL import Image

from loft_art import palette
from loft_art.generators.studio_props import TILES
from loft_art.props import seating


@pytest.mark.parametrize(
    "original,back,front",
    [
        (seating.LEATHER_SOFA, seating.LEATHER_SOFA_BACK, seating.LEATHER_SOFA_FRONT),
        (seating.DESK_CHAIR, seating.DESK_CHAIR_BACK, seating.DESK_CHAIR_FRONT),
    ],
)
def test_parts_reconstruct_original_without_seams(original, back, front):
    base, rear, near = (p.draw().image() for p in (original, back, front))
    assert base.size == rear.size == near.size
    assert rear.getbbox() and near.getbbox()
    assert Image.alpha_composite(rear, near).tobytes() == base.tobytes()
    assert not any(
        a[3] and b[3] for a, b in zip(palette.pixels(rear), palette.pixels(near), strict=True)
    )


def test_split_tiles_append_and_legacy_images_remain():
    assert TILES[2] is seating.LEATHER_SOFA
    assert TILES[13] is seating.DESK_CHAIR
    assert [p.name for p in TILES[15:]] == [
        "leather-sofa-back",
        "leather-sofa-front",
        "desk-chair-back",
        "desk-chair-front",
    ]
