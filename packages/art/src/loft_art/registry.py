"""Generator registry.

A generator is a named function returning ``{repo-relative POSIX path: bytes}``.
Generators are discovered by scanning ``loft_art.generators``: every module
(or subpackage) there, in sorted name order, may define

    GENERATORS = [Generator("tiles", build_tiles), ...]

Modules whose name starts with ``_`` are skipped (use them for helpers). So a
new art unit adds a module; nothing else (``cli.py`` included) changes.

Every output path must live under one of ``OUTPUT_ROOTS``; those directories
are owned by the generators (anything there not produced is stale).
"""

from __future__ import annotations

import importlib
import pkgutil
import posixpath
from collections.abc import Callable, Iterable, Mapping
from dataclasses import dataclass

from .paths import ART, TILESETS

DEFAULT_PACKAGE = "loft_art.generators"
OUTPUT_ROOTS = (ART, TILESETS, "maps/conformance")


class RegistryError(ValueError):
    """Bad generator registration or output."""


@dataclass(frozen=True)
class Generator:
    name: str
    build: Callable[[], Mapping[str, bytes]]


def discover(package: str = DEFAULT_PACKAGE) -> tuple[Generator, ...]:
    """Import every non-underscore module of ``package`` in sorted order and
    gather their ``GENERATORS``."""
    pkg = importlib.import_module(package)
    found: list[Generator] = []
    for info in sorted(pkgutil.iter_modules(pkg.__path__), key=lambda m: m.name):
        if info.name.startswith("_"):
            continue
        module = importlib.import_module(f"{package}.{info.name}")
        for gen in getattr(module, "GENERATORS", ()):
            if not isinstance(gen, Generator):
                raise RegistryError(f"{module.__name__}.GENERATORS has a non-Generator {gen!r}")
            found.append(gen)
    return tuple(found)


def check_output_path(path: str) -> None:
    if (
        "\\" in path
        or path.startswith("/")
        or posixpath.normpath(path) != path
        or not any(path.startswith(root + "/") for root in OUTPUT_ROOTS)
    ):
        raise RegistryError(f"output path {path!r} must be a normalized path under {OUTPUT_ROOTS}")


def collect(generators: Iterable[Generator]) -> dict[str, bytes]:
    """Run generators and merge their outputs, sorted by path."""
    names: set[str] = set()
    owner: dict[str, str] = {}
    outputs: dict[str, bytes] = {}
    for gen in generators:
        if gen.name in names:
            raise RegistryError(f"duplicate generator name {gen.name!r}")
        names.add(gen.name)
        for path, data in gen.build().items():
            check_output_path(path)
            if not isinstance(data, bytes):
                raise RegistryError(f"{gen.name}: output {path!r} is not bytes")
            if path in owner:
                raise RegistryError(f"{path!r} produced by both {owner[path]!r} and {gen.name!r}")
            owner[path] = gen.name
            outputs[path] = data
    return {p: outputs[p] for p in sorted(outputs)}
