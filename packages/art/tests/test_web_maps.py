"""Web-ready maps (``apps/web/public/assets/art/maps/<map>.json``): the source
map with its tilesets embedded and image paths relative to ``assets/art/``."""

from __future__ import annotations

import json
from pathlib import Path

import pytest

from loft_art.generators import web_maps
from loft_art.paths import ART, WEB_MAPS

REPO = Path(__file__).resolve().parents[3]
NAMES = (
    "floor-template",
    "hall-1f",
    "studio",
    "studio-listening",
    "studio-live",
    "studio-recording",
    "studio-vinyl",
)


@pytest.fixture(scope="module")
def built() -> dict[str, bytes]:
    return web_maps.build()


def test_one_web_map_per_source_map(built):
    assert sorted(built) == sorted(f"{WEB_MAPS}/{n}.json" for n in NAMES)


@pytest.mark.parametrize("name", NAMES)
def test_web_map_embeds_tilesets_and_keeps_everything_else(built, name):
    web = json.loads(built[f"{WEB_MAPS}/{name}.json"])
    src = json.loads((REPO / "maps" / f"{name}.tmj").read_text())
    assert web["layers"] == src["layers"]  # GIDs, objects, properties unchanged
    assert {k: v for k, v in web.items() if k != "tilesets"} == {
        k: v for k, v in src.items() if k != "tilesets"
    }
    assert [t["firstgid"] for t in web["tilesets"]] == [t["firstgid"] for t in src["tilesets"]]
    for ts, ref in zip(web["tilesets"], src["tilesets"], strict=True):
        assert "source" not in ts
        tsj = json.loads((REPO / "maps" / ref["source"]).read_text())
        assert ts["name"] == tsj["name"]
        if name.startswith("studio-"):
            source_ids = {t["id"] for t in tsj["tiles"]}
            assert all(t["id"] in source_ids for t in ts["tiles"])
        else:
            assert len(ts["tiles"]) == len(tsj["tiles"])
        images = [ts["image"]] if "image" in ts else [t["image"] for t in ts["tiles"]]
        for image in images:
            assert not image.startswith(("/", ".")), image
            assert (REPO / ART / image).is_file(), image


def test_web_maps_are_deterministic_and_compact(built):
    assert web_maps.build() == built
    for data in built.values():
        assert data.endswith(b"}\n") and b"\n" not in data[:-1]


def test_unknown_tileset_source_fails(tmp_path):
    with pytest.raises(ValueError, match="not produced"):
        web_maps.web_map({"tilesets": [{"firstgid": 1, "source": "tilesets/nope.tsj"}]}, {})
