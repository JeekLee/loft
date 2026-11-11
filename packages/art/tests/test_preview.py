"""``loft-art preview``: deterministic, writes only its out dir; docs map
composites stay current."""

from __future__ import annotations

import re
import subprocess
from pathlib import Path

import pytest
from PIL import Image

from loft_art import cli, preview

REPO = Path(__file__).resolve().parents[3]


def git_status() -> str:
    return subprocess.run(
        ["git", "status", "--porcelain", "--untracked-files=all"],
        cwd=REPO, capture_output=True, text=True, check=True,
    ).stdout  # fmt: skip


@pytest.fixture(scope="module")
def files(tmp_path_factory: pytest.TempPathFactory) -> tuple[Path, dict[str, bytes]]:
    out = tmp_path_factory.mktemp("preview")
    return out, preview.preview_outputs(REPO, out)


def test_preview_lists_every_map_and_avatar_view(files) -> None:
    _, out = files
    stems = sorted(p.stem for p in preview.map_paths(REPO))
    assert stems == [
        "floor-template",
        "hall-1f",
        "studio",
        "studio-listening",
        "studio-live",
        "studio-recording",
        "studio-vinyl",
    ]
    for s in stems:
        assert f"maps/{s}.png" in out and f"maps/{s}-debug.png" in out
    for name in ("axis-skin", "axis-outfit", "axis-accessory", "hair-grid", "sheet-0"):
        assert f"avatar/{name}.png" in out
    assert "index.html" in out and "palette.png" in out


def test_preview_is_deterministic(files, tmp_path: Path) -> None:
    out, first = files
    assert preview.preview_outputs(REPO, out) == first


def test_page_links_resolve_and_need_no_network(files) -> None:
    out, data = files
    page = data["index.html"].decode()
    assert "http://" not in page and "https://" not in page
    for src in re.findall(r'(?:src|url\()=?["\']([^"\']+)["\']', page):
        if src.startswith(("maps/", "avatar/")) or src == "palette.png":
            assert src in data, src
        else:
            assert (out / src).resolve().is_file(), src


def test_hair_grid_is_style_by_color(files) -> None:
    _, data = files
    import io

    im = Image.open(io.BytesIO(data["avatar/hair-grid.png"]))
    cell, gap, s = 32, 4, preview.AVATAR_SCALE
    assert im.size == ((8 * (cell + gap) + gap) * s, (6 * (cell + gap) + gap) * s)


def test_cli_writes_only_its_out_dir(tmp_path: Path) -> None:
    before = git_status()
    assert cli.main(["preview", "--out", str(tmp_path / "pv")]) == 0
    assert git_status() == before
    assert (tmp_path / "pv" / "index.html").is_file()
    first = {p: p.read_bytes() for p in sorted((tmp_path / "pv").rglob("*")) if p.is_file()}
    assert cli.main(["preview", "--out", str(tmp_path / "pv")]) == 0
    again = {p: p.read_bytes() for p in sorted((tmp_path / "pv").rglob("*")) if p.is_file()}
    assert first == again


def test_default_out_dir_is_git_ignored() -> None:
    probe = f"{preview.DEFAULT_OUT}/index.html"
    r = subprocess.run(["git", "check-ignore", "-q", probe], cwd=REPO, check=False)
    assert r.returncode == 0


def test_docs_map_composites_are_current() -> None:
    """``docs/superpowers/specs/assets/map-*.png`` = ``loft-art preview --docs``.
    A map edit without regenerating them fails here."""
    for rel, data in preview.docs_outputs(REPO).items():
        target = REPO / rel
        assert target.is_file(), f"{rel} missing: run `uv run loft-art preview --docs`"
        assert target.read_bytes() == data, f"{rel} stale: run `uv run loft-art preview --docs`"


def test_size_budget() -> None:
    """Review Focus 5: committed art + maps stay within 1 MB."""
    total = sum(b for _, _, b in preview.size_report(REPO))
    assert 0 < total <= preview.SIZE_BUDGET
