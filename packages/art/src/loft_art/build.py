"""Write generator outputs into a repo root, or check them (write nothing).

Files are compared byte for byte (Pillow is pinned by ``uv.lock``; PNGs are
byte-identical for the same input). Tilesets (``*.tsj``) must keep their tile
ids: every tile already on disk keeps its id and name; new tiles may only be
appended. A renumbered tileset fails both ``build`` and ``--check`` because
maps reference tiles by GID. (If a tileset is not used by any map yet and you
really mean to reorder it, delete the ``.tsj`` and build again.)
"""

from __future__ import annotations

import json
from collections.abc import Mapping
from dataclasses import dataclass, field
from pathlib import Path

from .registry import OUTPUT_ROOTS


@dataclass
class Report:
    missing: list[str] = field(default_factory=list)
    different: list[str] = field(default_factory=list)
    stale: list[str] = field(default_factory=list)
    renumbered: list[str] = field(default_factory=list)
    unchanged: list[str] = field(default_factory=list)
    written: list[str] = field(default_factory=list)
    removed: list[str] = field(default_factory=list)

    @property
    def ok(self) -> bool:
        return not (self.missing or self.different or self.stale or self.renumbered)


def tile_names(data: bytes) -> dict[int, str | None]:
    """Tile id -> ``name`` property of a ``.tsj`` file."""
    tileset = json.loads(data)
    names: dict[int, str | None] = {}
    for tile in tileset.get("tiles", []):
        props = {p.get("name"): p.get("value") for p in tile.get("properties", [])}
        names[int(tile["id"])] = props.get("name")
    return names


def keeps_tile_ids(old: bytes, new: bytes) -> bool:
    """True if every tile of ``old`` has the same id and name in ``new``."""
    try:
        before = tile_names(old)
    except (ValueError, KeyError, TypeError, AttributeError):
        return True  # unreadable old file: nothing to preserve, it gets rewritten
    after = tile_names(new)
    return all(after.get(i) == name for i, name in before.items())


def _files_under_roots(root: Path) -> list[str]:
    files = []
    for out_root in OUTPUT_ROOTS:
        base = root / out_root
        if base.is_dir():
            files.extend(p.relative_to(root).as_posix() for p in base.rglob("*") if p.is_file())
    return sorted(files)


def check(root: Path, outputs: Mapping[str, bytes]) -> Report:
    """Compare ``outputs`` with files under ``root``; writes nothing."""
    report = Report()
    for path, data in sorted(outputs.items()):
        target = root / path
        if not target.is_file():
            report.missing.append(path)
            continue
        existing = target.read_bytes()
        if existing == data:
            report.unchanged.append(path)
            continue
        report.different.append(path)
        if path.endswith(".tsj") and not keeps_tile_ids(existing, data):
            report.renumbered.append(path)
    report.stale = [p for p in _files_under_roots(root) if p not in outputs]
    return report


def build(root: Path, outputs: Mapping[str, bytes]) -> Report:
    """Write missing/different outputs and delete stale files (the output
    roots are generator-owned). Writes nothing if a tileset was renumbered."""
    report = check(root, outputs)
    if report.renumbered:
        return report
    for path in sorted(report.missing + report.different):
        target = root / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(outputs[path])
        report.written.append(path)
    for path in report.stale:
        target = root / path
        target.unlink()
        report.removed.append(path)
        _prune_empty_dirs(root, target.parent)
    return report


def _prune_empty_dirs(root: Path, directory: Path) -> None:
    keep = {(root / r).resolve() for r in OUTPUT_ROOTS}
    d = directory.resolve()
    while d not in keep and d != root.resolve() and d.is_dir() and not any(d.iterdir()):
        d.rmdir()
        d = d.parent
