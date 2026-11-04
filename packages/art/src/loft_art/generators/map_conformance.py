"""Walk-model conformance vectors for every ``maps/*.tmj`` (see
``loft_art.maps.conformance``). Reads the committed maps, so ``build --check``
fails when a map changes without its vector being regenerated."""

from __future__ import annotations

from pathlib import Path

from loft_art.maps.conformance import vector_path, walk_vector
from loft_art.maps.tmj import load_map
from loft_art.registry import Generator
from loft_art.sheet import json_bytes


def build(maps_dir: Path | None = None) -> dict[str, bytes]:
    if maps_dir is None:
        from loft_art.cli import find_repo_root

        maps_dir = find_repo_root() / "maps"
    out = {}
    for path in sorted(maps_dir.glob("*.tmj")):
        m = load_map(path)
        out[vector_path(m)] = json_bytes(walk_vector(m))
    return out


GENERATORS = [Generator("map-conformance", build)]
