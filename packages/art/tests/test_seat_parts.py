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


def test_studio_sofa_faces_away_with_camera_side_backrest():
    """The original silhouette is a camera-side back, not front-facing seating."""
    from loft_art.avatar.pose import SKULL, pose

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
    head_bottom = seat_y - sitter.feet[1] + sitter.top + SKULL[3]
    shoulder = seat_y - sitter.feet[1] + sitter.torso[1]
    for x in (16, 48):
        backrest_top = next(y for y in range(64) if near.get(x, y))
        # The whole skull including the nape is above the crest, not a dome.
        assert head_bottom < backrest_top
        assert backrest_top <= shoulder <= backrest_top + 1
        assert near.get(x, shoulder) is not None  # body is behind the backrest
    # Back, arms and skirt are all camera-side; only the floor supports are far.
    for y in range(61):
        for x in range(64):
            assert near.get(x, y) == source.get(x, y)
            assert far.get(x, y) is None
