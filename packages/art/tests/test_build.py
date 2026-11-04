import io

import pytest
from PIL import Image

from loft_art import cli
from loft_art.build import build, check
from loft_art.registry import Generator, collect, discover
from loft_art.sheet import json_bytes, png_bytes

ART = "apps/web/public/assets/art"


def pixel_png(name="PINK"):
    from loft_art.grid import Canvas

    c = Canvas(32, 32)
    c.px(0, 0, name)
    return png_bytes(c)


def outputs():
    return collect(
        [
            Generator(
                "sample",
                lambda: {
                    f"{ART}/a/one.png": pixel_png(),
                    "maps/tilesets/one.tsj": b'{"type": "tileset"}\n',
                },
            )
        ]
    )


def test_check_passes_when_up_to_date(tmp_path):
    build(tmp_path, outputs())
    report = check(tmp_path, outputs())
    assert report.ok
    assert (report.missing, report.different, report.stale) == ([], [], [])


def test_check_detects_missing_file(tmp_path):
    build(tmp_path, outputs())
    (tmp_path / "maps/tilesets/one.tsj").unlink()
    report = check(tmp_path, outputs())
    assert report.missing == ["maps/tilesets/one.tsj"] and not report.ok


def test_check_detects_changed_file(tmp_path):
    build(tmp_path, outputs())
    (tmp_path / f"{ART}/a/one.png").write_bytes(pixel_png("MINT"))
    report = check(tmp_path, outputs())
    assert report.different == [f"{ART}/a/one.png"] and not report.ok


def test_check_detects_stale_file(tmp_path):
    build(tmp_path, outputs())
    (tmp_path / f"{ART}/old").mkdir()
    (tmp_path / f"{ART}/old/gone.png").write_bytes(b"x")
    report = check(tmp_path, outputs())
    assert report.stale == [f"{ART}/old/gone.png"] and not report.ok


def test_files_outside_output_roots_are_not_stale(tmp_path):
    build(tmp_path, outputs())
    (tmp_path / "maps/hall-1f.tmj").write_text("{}")
    (tmp_path / "apps/web/public/favicon.ico").write_bytes(b"x")
    assert check(tmp_path, outputs()).ok


def test_check_writes_nothing(tmp_path):
    report = check(tmp_path, outputs())
    assert sorted(report.missing) == sorted(outputs())
    assert list(tmp_path.iterdir()) == []


def test_build_writes_fixes_and_removes_stale(tmp_path):
    build(tmp_path, outputs())
    (tmp_path / f"{ART}/a/one.png").write_bytes(b"broken")
    (tmp_path / f"{ART}/old").mkdir()
    (tmp_path / f"{ART}/old/gone.png").write_bytes(b"x")
    report = build(tmp_path, outputs())
    assert report.written == [f"{ART}/a/one.png"]
    assert report.removed == [f"{ART}/old/gone.png"]
    assert not (tmp_path / f"{ART}/old").exists()
    assert check(tmp_path, outputs()).ok
    again = build(tmp_path, outputs())
    assert (again.written, again.removed) == ([], [])


def test_png_reencoded_with_same_pixels_is_different(tmp_path):
    build(tmp_path, outputs())
    path = tmp_path / f"{ART}/a/one.png"
    im = Image.open(path)
    buf = io.BytesIO()
    im.save(buf, "PNG", compress_level=1)
    assert buf.getvalue() != path.read_bytes()
    path.write_bytes(buf.getvalue())
    assert check(tmp_path, outputs()).different == [f"{ART}/a/one.png"]
    assert build(tmp_path, outputs()).written == [f"{ART}/a/one.png"]


TSJ = "maps/tilesets/props.tsj"


def tsj(*names):
    tiles = [
        {"id": i, "properties": [{"name": "name", "type": "string", "value": n}]}
        for i, n in enumerate(names)
    ]
    return json_bytes({"type": "tileset", "tiles": tiles})


def test_appending_tiles_is_allowed(tmp_path):
    build(tmp_path, {TSJ: tsj("a", "b")})
    new = {TSJ: tsj("a", "b", "c")}
    report = check(tmp_path, new)
    assert report.different == [TSJ] and report.renumbered == []
    assert build(tmp_path, new).written == [TSJ]
    assert check(tmp_path, new).ok


@pytest.mark.parametrize("names", [("b", "a"), ("a",), ("b",), ("a", "x", "b")])
def test_reordering_or_removing_tiles_fails_check_and_build(tmp_path, names):
    build(tmp_path, {TSJ: tsj("a", "b")})
    new = {TSJ: tsj(*names)}
    report = check(tmp_path, new)
    assert report.renumbered == [TSJ] and not report.ok
    report = build(tmp_path, new)
    assert report.renumbered == [TSJ] and not report.ok
    assert report.written == []
    assert (tmp_path / TSJ).read_bytes() == tsj("a", "b")


def test_cli_fails_on_renumbered_tileset(tmp_path, capsys, monkeypatch):
    build(tmp_path, {TSJ: tsj("a", "b")})
    monkeypatch.setattr(cli, "collect", lambda _gens: {TSJ: tsj("b", "a")})
    for argv in (["build"], ["build", "--check"]):
        assert cli.main([*argv, "--root", str(tmp_path)]) == 1
        assert f"renumbered: {TSJ}" in capsys.readouterr().out
    assert (tmp_path / TSJ).read_bytes() == tsj("a", "b")


def test_cli_build_then_check(tmp_path, capsys):
    assert cli.main(["build", "--check", "--root", str(tmp_path)]) == 1
    assert "missing" in capsys.readouterr().out
    assert cli.main(["build", "--root", str(tmp_path)]) == 0
    assert cli.main(["build", "--check", "--root", str(tmp_path)]) == 0
    produced = sorted(collect(discover()))
    on_disk = sorted(p.relative_to(tmp_path).as_posix() for p in tmp_path.rglob("*") if p.is_file())
    assert on_disk == produced


def test_cli_check_reports_each_problem(tmp_path, capsys):
    cli.main(["build", "--root", str(tmp_path)])
    first = sorted(collect(discover()))[0]
    (tmp_path / first).write_bytes(b"changed")
    (tmp_path / f"{ART}/stale.png").write_bytes(b"x")
    capsys.readouterr()
    assert cli.main(["build", "--check", "--root", str(tmp_path)]) == 1
    out = capsys.readouterr().out
    assert f"different: {first}" in out
    assert f"stale: {ART}/stale.png" in out


def test_repo_root_is_found_from_the_package():
    root = cli.find_repo_root()
    assert (root / "pnpm-workspace.yaml").is_file()
    assert (root / "packages/art/pyproject.toml").is_file()
