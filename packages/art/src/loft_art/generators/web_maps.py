"""Web-ready maps: ``apps/web/public/assets/art/maps/<map>.json``.

Phaser's ``load.tilemapTiledJSON`` cannot resolve external tilesets, and the
``.tsj`` image paths are repo-relative. So for every source ``maps/*.tmj`` this
writes the same map with each tileset embedded (``firstgid`` + the ``.tsj``
content, no ``source``) and every ``image`` path rewritten relative to
``assets/art/`` (e.g. ``tiles/interior.png``, ``props/lpbar/bar-stool.png``).
Everything else (layers, objects, GIDs, properties) is copied unchanged.

The tilesets come from the tileset generators' in-memory outputs, not from the
files on disk, so a tileset change and the web maps land in the same build.
Compact JSON (sorted keys, trailing newline) keeps the files small.
"""

from __future__ import annotations

import copy
import json
import posixpath
from pathlib import Path
from typing import Any

from loft_art.paths import ART, MAPS, TILESETS, WEB_MAPS
from loft_art.registry import Generator, collect


def tileset_outputs() -> dict[str, bytes]:
    """``maps/tilesets/*.tsj`` bytes from the generators that write them."""
    from loft_art.generators import (
        interior,
        lpbar_props,
        studio_design_props,
        studio_design_tiles,
        studio_props,
    )

    out: dict[str, bytes] = {}
    for mod in (interior, lpbar_props, studio_props, studio_design_props, studio_design_tiles):
        out.update(collect(mod.GENERATORS))
    return {p: b for p, b in out.items() if p.startswith(TILESETS + "/") and p.endswith(".tsj")}


def art_relative(tsj_path: str, image: str) -> str:
    """A ``.tsj``-relative image path -> a path relative to ``assets/art/``."""
    full = posixpath.normpath(posixpath.join(posixpath.dirname(tsj_path), image))
    if not full.startswith(ART + "/"):
        raise ValueError(f"{tsj_path}: image {image!r} is outside {ART}")
    return full[len(ART) + 1 :]


def embed(tsj_path: str, firstgid: int, tsj: dict[str, Any]) -> dict[str, Any]:
    ts = copy.deepcopy(tsj)
    if "image" in ts:
        ts["image"] = art_relative(tsj_path, ts["image"])
    for tile in ts.get("tiles", []):
        if "image" in tile:
            tile["image"] = art_relative(tsj_path, tile["image"])
    return {"firstgid": firstgid, **ts}


def web_map(
    tmj: dict[str, Any], tilesets: dict[str, bytes], *, used_only: bool = False
) -> dict[str, Any]:
    out = copy.deepcopy(tmj)
    embedded = []
    for ref in tmj.get("tilesets", []):
        path = posixpath.normpath(posixpath.join(MAPS, ref["source"]))
        if path not in tilesets:
            raise ValueError(f"tileset {ref['source']!r} is not produced by a generator")
        embedded.append(embed(path, int(ref["firstgid"]), json.loads(tilesets[path])))
    if used_only:
        # New studio maps have no runtime-swapped corridor fixtures. Keep stable
        # GIDs while omitting unused collection images from their web payload.
        used = {o["gid"] for layer in tmj["layers"] for o in layer.get("objects", []) if "gid" in o}
        for ts in embedded:
            if "image" not in ts:
                ts["tiles"] = [t for t in ts["tiles"] if ts["firstgid"] + t["id"] in used]
    out["tilesets"] = embedded
    return out


def map_bytes(data: dict[str, Any]) -> bytes:
    text = json.dumps(data, sort_keys=True, ensure_ascii=False, separators=(",", ":"))
    return (text + "\n").encode("utf-8")


def build(maps_dir: Path | None = None) -> dict[str, bytes]:
    if maps_dir is None:
        from loft_art.cli import find_repo_root

        maps_dir = find_repo_root() / MAPS
    tilesets = tileset_outputs()
    return {
        f"{WEB_MAPS}/{p.stem}.json": map_bytes(
            web_map(
                json.loads(p.read_text(encoding="utf-8")),
                tilesets,
                used_only=p.stem.startswith("studio-"),
            )
        )
        for p in sorted(maps_dir.glob("*.tmj"))
    }


GENERATORS = [Generator("web-maps", build)]
