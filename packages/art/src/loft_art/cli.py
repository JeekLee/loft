"""``loft-art`` command line.

    loft-art build            write every generator output into the repo
    loft-art build --check    write nothing; exit 1 on missing/different/stale
                              or renumbered tilesets

Add new subcommands in ``_parser`` + ``main`` (A5: ``validate-maps``).
"""

from __future__ import annotations

import argparse
import sys
from collections.abc import Sequence
from pathlib import Path

from . import build as build_mod
from .registry import collect, discover


def find_repo_root() -> Path:
    """The Loft repo root: nearest ancestor of this package (or of the CWD)
    holding ``pnpm-workspace.yaml`` and ``packages/art``."""
    for start in (Path(__file__).resolve(), Path.cwd().resolve()):
        for d in (start, *start.parents):
            if (d / "pnpm-workspace.yaml").is_file() and (d / "packages" / "art").is_dir():
                return d
    raise SystemExit("loft-art: cannot find the repo root (pnpm-workspace.yaml)")


_RENUMBERED = (
    "loft-art: tile ids reordered/removed in a tileset; maps reference tiles by id, "
    "so only append new tiles."
)


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="loft-art", description="Loft pixel art pipeline")
    sub = parser.add_subparsers(dest="command", required=True)
    b = sub.add_parser("build", help="generate art into the repo")
    b.add_argument("--check", action="store_true", help="write nothing; fail if out of date")
    b.add_argument("--root", type=Path, help="output root (default: the repo root)")
    return parser


def _cmd_build(args: argparse.Namespace) -> int:
    root = (args.root or find_repo_root()).resolve()
    outputs = collect(discover())
    if args.check:
        report = build_mod.check(root, outputs)
        for kind in ("missing", "different", "stale", "renumbered"):
            for path in getattr(report, kind):
                print(f"{kind}: {path}")
        if report.ok:
            print(f"loft-art: {len(outputs)} files up to date")
            return 0
        if report.renumbered:
            print(_RENUMBERED)
        problems = len(report.missing) + len(report.different) + len(report.stale)
        print(f"loft-art: {problems} files out of date; run `uv run loft-art build`")
        return 1
    report = build_mod.build(root, outputs)
    if report.renumbered:
        for path in report.renumbered:
            print(f"renumbered: {path}")
        print(_RENUMBERED + " Nothing was written.")
        return 1
    for path in report.written:
        print(f"wrote: {path}")
    for path in report.removed:
        print(f"removed: {path}")
    print(
        f"loft-art: {len(outputs)} files, {len(report.written)} written, "
        f"{len(report.removed)} removed"
    )
    return 0


def main(argv: Sequence[str] | None = None) -> int:
    args = _parser().parse_args(argv)
    if args.command == "build":
        return _cmd_build(args)
    raise AssertionError(args.command)  # pragma: no cover


if __name__ == "__main__":  # pragma: no cover
    sys.exit(main())
