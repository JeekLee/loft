import textwrap

import pytest

from loft_art.registry import Generator, RegistryError, collect, discover


def make_package(tmp_path, monkeypatch, name, modules):
    pkg = tmp_path / name
    pkg.mkdir()
    (pkg / "__init__.py").write_text("")
    for mod, body in modules.items():
        (pkg / f"{mod}.py").write_text(textwrap.dedent(body))
    monkeypatch.syspath_prepend(str(tmp_path))
    return name


GEN = """
from loft_art.registry import Generator
GENERATORS = [Generator({name!r}, lambda: {{{path!r}: b"x"}})]
"""


def test_discover_finds_modules_in_sorted_order(tmp_path, monkeypatch):
    pkg = make_package(
        tmp_path,
        monkeypatch,
        "gens_sorted",
        {
            "b_tiles": GEN.format(name="tiles", path="maps/tilesets/t.tsj"),
            "a_avatar": GEN.format(name="avatar", path="apps/web/public/assets/art/a.png"),
            "_helpers": "VALUE = 1\n",
            "c_nogens": "X = 1\n",
        },
    )
    gens = discover(pkg)
    assert [g.name for g in gens] == ["avatar", "tiles"]


def test_real_registry_is_discoverable():
    gens = discover()
    assert gens, "at least the sample generator is registered"
    outputs = collect(gens)
    assert all(isinstance(v, bytes) for v in outputs.values())


def test_collect_merges_outputs_sorted():
    gens = [
        Generator("b", lambda: {"maps/tilesets/b.tsj": b"b"}),
        Generator("a", lambda: {"apps/web/public/assets/art/a.png": b"a"}),
    ]
    assert list(collect(gens)) == ["apps/web/public/assets/art/a.png", "maps/tilesets/b.tsj"]


@pytest.mark.parametrize(
    "gens",
    [
        [Generator("a", lambda: {"maps/x.tmj": b""})],  # outside output roots
        [Generator("a", lambda: {"maps/tilesets/../x": b""})],
        [Generator("a", lambda: {"/abs/maps/tilesets/x": b""})],
        [Generator("a", lambda: {"maps\\tilesets\\x": b""})],
        [Generator("a", lambda: {"maps/tilesets/x": "str"})],
        [
            Generator("a", lambda: {"maps/tilesets/x": b""}),
            Generator("b", lambda: {"maps/tilesets/x": b""}),
        ],  # same path twice
        [Generator("a", lambda: {}), Generator("a", lambda: {})],  # duplicate names
    ],
)
def test_collect_rejects_bad_outputs(gens):
    with pytest.raises(RegistryError):
        collect(gens)
