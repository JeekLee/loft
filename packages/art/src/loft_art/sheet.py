"""Sheet packing and deterministic file writers.

PNG: palette + alpha validated, grid size checked, rebuilt from raw RGBA bytes
(so no inherited ``info``), alpha-0 pixels normalized to (0, 0, 0, 0), written
with fixed options and no ancillary chunks
(no time, text, ICC, gamma, pHYs). JSON: sorted keys, indent 2, UTF-8,
trailing newline.
"""

from __future__ import annotations

import io
import json
from collections.abc import Sequence
from typing import Any

from PIL import Image

from . import palette
from .grid import Canvas, SizeError, check_size

PNG_OPTIONS: dict[str, Any] = {"format": "PNG", "optimize": False, "compress_level": 9}


def pack(frames: Sequence[Canvas], columns: int) -> Canvas:
    """Lay equal-size frames row-major into a sheet ``columns`` wide."""
    if not frames:
        raise ValueError("no frames to pack")
    if columns <= 0:
        raise ValueError("columns must be positive")
    w, h = frames[0].size
    if any(f.size != (w, h) for f in frames):
        raise SizeError("all frames in a sheet must have the same size")
    rows = -(-len(frames) // columns)
    sheet = Canvas(w * min(columns, len(frames)), h * rows, grid=False)
    for i, f in enumerate(frames):
        sheet.paste(f, (i % columns) * w, (i // columns) * h)
    return sheet


def pack_rows(rows: Sequence[Sequence[Canvas]]) -> Canvas:
    """One sheet row per sequence (e.g. one row per facing), cells of the
    first frame's size; short rows leave transparent cells."""
    frames = [f for row in rows for f in row]
    if not frames:
        raise ValueError("no frames to pack")
    w, h = frames[0].size
    if any(f.size != (w, h) for f in frames):
        raise SizeError("all frames in a sheet must have the same size")
    sheet = Canvas(w * max(len(r) for r in rows), h * len(rows), grid=False)
    for r, row in enumerate(rows):
        for c, f in enumerate(row):
            sheet.paste(f, c * w, r * h)
    return sheet


def png_bytes(source: Canvas | Image.Image, *, grid: bool = True) -> bytes:
    """Deterministic PNG bytes. Raises PaletteError / SizeError."""
    im = palette.normalized(source.image() if isinstance(source, Canvas) else source)
    palette.check_image(im)
    if grid:
        check_size(*im.size)
    clean = Image.frombytes("RGBA", im.size, im.tobytes())
    buf = io.BytesIO()
    clean.save(buf, **PNG_OPTIONS)
    return buf.getvalue()


def json_bytes(data: Any) -> bytes:
    """Deterministic JSON bytes (sorted keys, indent 2, UTF-8, newline)."""
    text = json.dumps(data, indent=2, sort_keys=True, ensure_ascii=False, allow_nan=False)
    return (text + "\n").encode("utf-8")
