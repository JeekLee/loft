"""``loft-art`` command line.

loft-art build            write every generator output into the repo
loft-art build --check    write nothing; exit 1 on missing/different/stale
                          or renumbered tilesets

loft-art validate-maps [--maps-dir DIR]
                          check every maps/*.tmj (rules: loft_art.maps.validate)
loft-art render-map MAP OUT [--scale N] [--debug]
                          compose a map into a PNG at OUT (scratch output)
loft-art preview [--out DIR] [--docs]
                          static review page (default packages/art/preview/out/,
                          git-ignored); --docs also writes the map composites in
                          docs/superpowers/specs/assets/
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
    vm = sub.add_parser("validate-maps", help="validate every maps/*.tmj")
    vm.add_argument("--maps-dir", type=Path, help="maps directory (default: <repo>/maps)")
    rm = sub.add_parser("render-map", help="compose a map into a PNG")
    rm.add_argument("map", type=Path, help="the .tmj to render")
    rm.add_argument("out", type=Path, help="PNG to write (only this file is written)")
    rm.add_argument("--scale", type=int, default=1, help="integer scale (default 1)")
    rm.add_argument("--debug", action="store_true", help="overlay collision/spawn/door/seat/light")
    pv = sub.add_parser("preview", help="write the static preview page")
    pv.add_argument("--out", type=Path, help="output dir (default: packages/art/preview/out)")
    pv.add_argument("--docs", action="store_true", help="also write docs map composites")
    return parser


def _cmd_preview(args: argparse.Namespace) -> int:
    from . import preview

    root = find_repo_root()
    out = (args.out or root / preview.DEFAULT_OUT).resolve()
    written = preview.write(out, preview.preview_outputs(root, out))
    print(f"loft-art: {len(written)} preview files in {out}")
    print(f"open: {out / 'index.html'}")
    if args.docs:
        for path in preview.write(root, preview.docs_outputs(root)):
            print(f"wrote: {path.relative_to(root).as_posix()}")
    return 0


def _cmd_validate_maps(args: argparse.Namespace) -> int:
    from .maps.validate import validate_dir

    maps_dir = (args.maps_dir or find_repo_root() / "maps").resolve()
    results = validate_dir(maps_dir)
    if not results:
        print(f"loft-art: no .tmj maps in {maps_dir}")
        return 1
    failed = 0
    for name, findings in results.items():
        for f in findings:
            print(f)
        if findings:
            failed += 1
        else:
            print(f"ok: {name}")
    print(f"loft-art: {len(results)} maps, {failed} failed")
    return 1 if failed else 0


def _cmd_render_map(args: argparse.Namespace) -> int:
    from .maps.render import render_map, write_png
    from .maps.tmj import MapError, load_map

    if args.scale < 1:
        print("loft-art: --scale must be >= 1")
        return 2
    try:
        m = load_map(args.map)
    except MapError as e:
        print(f"loft-art: {e}")
        return 1
    write_png(render_map(m, scale=args.scale, debug=args.debug), args.out)
    print(f"wrote: {args.out}")
    return 0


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
    if args.command == "validate-maps":
        return _cmd_validate_maps(args)
    if args.command == "render-map":
        return _cmd_render_map(args)
    if args.command == "preview":
        return _cmd_preview(args)
    raise AssertionError(args.command)  # pragma: no cover


if __name__ == "__main__":  # pragma: no cover
    sys.exit(main())
