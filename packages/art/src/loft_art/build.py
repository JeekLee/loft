"""Write generator outputs into a repo root, or check them (write nothing)."""

from __future__ import annotations

import io
from collections.abc import Mapping
from dataclasses import dataclass, field
from pathlib import Path

from PIL import Image

from .registry import OUTPUT_ROOTS


@dataclass
class Report:
    missing: list[str] = field(default_factory=list)
    different: list[str] = field(default_factory=list)
    stale: list[str] = field(default_factory=list)
    unchanged: list[str] = field(default_factory=list)
    written: list[str] = field(default_factory=list)
    removed: list[str] = field(default_factory=list)

    @property
    def ok(self) -> bool:
        return not (self.missing or self.different or self.stale)


def _png_pixels(data: bytes) -> tuple[tuple[int, int], bytes] | None:
    try:
        with Image.open(io.BytesIO(data)) as im:
            if im.format != "PNG":
                return None
            rgba = im.convert("RGBA")
            return rgba.size, rgba.tobytes()
    except Exception:
        return None


def same_content(path: str, existing: bytes, expected: bytes) -> bool:
    """Byte-equal, or — for PNGs — the same decoded RGBA pixels. Generators
    write byte-identical PNGs on one machine; a zlib build on another machine
    may encode the same pixels differently, which is not an art change."""
    if existing == expected:
        return True
    if not path.endswith(".png"):
        return False
    a, b = _png_pixels(existing), _png_pixels(expected)
    return a is not None and a == b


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
        elif same_content(path, target.read_bytes(), data):
            report.unchanged.append(path)
        else:
            report.different.append(path)
    report.stale = [p for p in _files_under_roots(root) if p not in outputs]
    return report


def build(root: Path, outputs: Mapping[str, bytes]) -> Report:
    """Write missing/different outputs and delete stale files (the output
    roots are generator-owned)."""
    report = check(root, outputs)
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
