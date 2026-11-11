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
    assert [p.name for p in TILES[15:19]] == [
        "leather-sofa-back",
        "leather-sofa-front",
        "desk-chair-back",
        "desk-chair-front",
    ]


def test_studio_sofa_faces_away_with_camera_side_backrest():
    """The original silhouette is a camera-side back, not front-facing seating."""
    from loft_art.avatar.pose import pose

    for prop in (seating.LEATHER_SOFA, seating.LEATHER_SOFA_BACK):
        assert prop.seat_facing == "up"
        assert prop.seat_y == seating.LEATHER_SOFA_BACK.seat_y
    assert seating.LEATHER_SOFA_BACK.part_facing == "up"
    assert seating.LEATHER_SOFA_FRONT.part_facing == "up"
    source = seating.leather_sofa()
    near = seating.LEATHER_SOFA_BACK.draw()
    far = seating.LEATHER_SOFA_FRONT.draw()
    sitter = pose("up", "sit")
    seat_y = seating.LEATHER_SOFA_BACK.seat_y
    offset = seat_y - sitter.feet[1]
    for centre in (16, 48):
        # Show head, shoulders, shirt and upper arms; cover waist and lap.
        waist = offset + sitter.torso[3]
        for row in range(sitter.top, sitter.torso[3]):
            assert near.get(centre, offset + row) is None
            assert far.get(centre, offset + row) == source.get(centre, offset + row)
        for arm in sitter.arms:
            for x0, y0, x1, y1 in arm:
                for x in range(x0, x1 + 1):
                    for y in range(y0, y1 + 1):
                        assert near.get(centre + x - 16, offset + y) is None
        assert near.get(centre, waist) is not None
        assert near.get(centre, offset + sitter.legs[0][3]) is not None
        # The hips meet the original cushion/front-skirt line (47), not a head-only anchor.
        assert offset + sitter.legs[0][3] == 47
    # Original pixels remain disjoint and are fully reconstructed above.
