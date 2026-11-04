import json
import os
import struct
import subprocess
import sys

import pytest
from PIL import Image

from loft_art.grid import Canvas, SizeError
from loft_art.palette import PaletteError
from loft_art.sheet import json_bytes, pack, pack_rows, png_bytes


def sample():
    c = Canvas(64, 32)
    c.rect(2, 2, 40, 20, "WOOD_5", cut=2)
    c.px(50, 30, "PINK")
    return c


def chunks(data):
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    i, out = 8, []
    while i < len(data):
        (n,) = struct.unpack(">I", data[i : i + 4])
        out.append(data[i + 4 : i + 8].decode())
        i += 12 + n
    return out


def test_same_input_twice_is_byte_identical():
    assert png_bytes(sample()) == png_bytes(sample())


def test_png_has_no_metadata_chunks():
    kinds = chunks(png_bytes(sample()))
    assert kinds[0] == "IHDR" and kinds[-1] == "IEND"
    assert set(kinds) == {"IHDR", "IDAT", "IEND"}


def test_png_roundtrips_pixels():
    import io

    im = Image.open(io.BytesIO(png_bytes(sample()))).convert("RGBA")
    assert im.tobytes() == sample().image().tobytes()


SCRIPT = (
    "import hashlib,sys;sys.path.insert(0,{tests!r});"
    "from test_sheet import sample;from loft_art.sheet import png_bytes;"
    "print(hashlib.sha256(png_bytes(sample())).hexdigest())"
)


def test_byte_identical_across_processes_and_hash_seeds():
    tests = os.path.dirname(__file__)
    digests = set()
    for seed in ("1", "2"):
        env = {**os.environ, "PYTHONHASHSEED": seed}
        out = subprocess.run(
            [sys.executable, "-c", SCRIPT.format(tests=tests)],
            env=env,
            check=True,
            capture_output=True,
            text=True,
        )
        digests.add(out.stdout.strip())
    assert len(digests) == 1


def test_export_refuses_out_of_palette_pixels():
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    im.putpixel((1, 1), (1, 2, 3, 255))
    with pytest.raises(PaletteError):
        png_bytes(im)


def test_export_enforces_grid_size():
    with pytest.raises(SizeError):
        png_bytes(Canvas(5, 5, grid=False))
    png_bytes(Canvas(5, 5, grid=False), grid=False)


def test_pack_lays_out_frames_row_major():
    frames = []
    for name in ("PINK", "MINT", "SKY"):
        f = Canvas(32, 32)
        f.px(0, 0, name)
        frames.append(f)
    sheet = pack(frames, columns=2)
    assert sheet.size == (64, 64)
    assert sheet.get(0, 0) == "PINK"
    assert sheet.get(32, 0) == "MINT"
    assert sheet.get(0, 32) == "SKY"
    assert sheet.get(32, 32) is None


def test_pack_rejects_mixed_frame_sizes():
    with pytest.raises(SizeError):
        pack([Canvas(32, 32), Canvas(64, 32)], columns=2)


def test_pack_rows():
    a, b = Canvas(32, 32), Canvas(32, 32)
    b.px(1, 1, "PINK")
    sheet = pack_rows([[a], [a, b]])
    assert sheet.size == (64, 64)
    assert sheet.get(33, 33) == "PINK"


def test_json_bytes_is_stable_and_readable():
    data = json_bytes({"b": 1, "a": ["é", {"d": True, "c": None}]})
    assert data.endswith(b"}\n")
    text = data.decode("utf-8")
    assert "é" in text
    assert text.index('"a"') < text.index('"b"')
    assert text.splitlines()[1].startswith('  "a"')
    assert json.loads(text) == {"a": ["é", {"c": None, "d": True}], "b": 1}


def test_hidden_rgb_of_transparent_pixels_is_normalized():
    dirty = Image.new("RGBA", (32, 32), (9, 9, 9, 0))
    clean = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    assert png_bytes(dirty) == png_bytes(clean)
    assert Canvas.from_image(dirty).image().tobytes() == clean.tobytes()
