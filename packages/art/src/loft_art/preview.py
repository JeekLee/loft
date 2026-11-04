"""``loft-art preview``: a static review page for the committed art and maps.

Reads the committed outputs (run ``loft-art build`` first) and writes into one
output directory (default ``packages/art/preview/out/``, git-ignored):

- ``index.html``: open it from disk (``file://``); no server, no network.
- ``maps/<map>.png`` and ``maps/<map>-debug.png``: ``render-map`` composites
  at 3x (the debug overlay uses Pillow's default font, so it is byte-stable
  only on the same Pillow build; see README).
- ``avatar/*.png``: one strip per axis (others at ``default``), the hair
  style x color grid, and full composited sheets for a few appearances.

The page links the committed sprites (avatar layer sheets, tilesets, props) by
relative path, so it shows what the engine will load. Output is deterministic:
same repo state, same bytes. Nothing outside the output directory is written,
except ``--docs``, which writes the map composites for the design doc
(``docs/superpowers/specs/assets/map-<map>.png``).
"""

from __future__ import annotations

import html
import io
import json
import os
from collections.abc import Mapping
from pathlib import Path

from PIL import Image

from .maps.render import render_map
from .maps.tmj import load_map
from .paths import ART, MAPS, TILESETS
from .sheet import PNG_OPTIONS
from .swatch import swatch_png

MANIFEST = f"{ART}/avatar/avatar-manifest.json"
DEFAULT_OUT = "packages/art/preview/out"
DOCS_ASSETS = "docs/superpowers/specs/assets"
MAP_SCALE = 3
DOCS_SCALE = 3
AVATAR_SCALE = 4
SHEET_SCALE = 2
SIZE_BUDGET = 1_000_000  # Review Focus 5: art + maps <= 1 MB

# Appearances shown as full composited sheets (besides `default`).
SAMPLE_APPEARANCES: tuple[dict[str, str], ...] = (
    {"skin": "tone-1", "hairStyle": "long", "hairColor": "black", "outfit": "sweater",
     "accessory": "glasses"},
    {"skin": "tone-4", "hairStyle": "curly", "hairColor": "rose", "outfit": "hoodie",
     "accessory": "headphones"},
    {"skin": "tone-5", "hairStyle": "ponytail", "hairColor": "mint", "outfit": "overalls",
     "accessory": "cap"},
    {"skin": "tone-3", "hairStyle": "bob", "hairColor": "silver", "outfit": "puffer",
     "accessory": "beanie"},
)  # fmt: skip


def png(im: Image.Image) -> bytes:
    """Deterministic PNG bytes for a preview image (any colors allowed)."""
    clean = Image.frombytes("RGBA", im.size, im.convert("RGBA").tobytes())
    buf = io.BytesIO()
    clean.save(buf, **PNG_OPTIONS)
    return buf.getvalue()


# --------------------------------------------------------------------------- maps


def map_paths(root: Path) -> list[Path]:
    return sorted((root / MAPS).glob("*.tmj"))


def docs_outputs(root: Path) -> dict[str, bytes]:
    """Map composites for the design doc, ``{repo-relative path: bytes}``."""
    return {
        f"{DOCS_ASSETS}/map-{p.stem}.png": png(render_map(load_map(p), scale=DOCS_SCALE))
        for p in map_paths(root)
    }


# ------------------------------------------------------------------------- avatar


def load_manifest(root: Path) -> dict:
    return json.loads((root / MANIFEST).read_text(encoding="utf-8"))


def layer_sheets(manifest: Mapping, appearance: Mapping[str, str]) -> list[str]:
    """Sheet paths (relative to ``assets/art``) for an appearance, in
    ``layerOrder``; the manifest's resolve rule (README "Resolve sheets")."""
    by_id = {layer["id"]: layer for layer in manifest["layers"]}
    sheets = []
    for lid in manifest["layerOrder"]:
        layer = by_id[lid]
        want = {a: appearance[a] for a in layer["axes"]}
        matches = [o for o in layer["options"] if o["select"] == want]
        if len(matches) != 1:
            raise ValueError(f"layer {lid}: {len(matches)} options match {want}")
        if matches[0]["sheet"] is not None:
            sheets.append(matches[0]["sheet"])
    return sheets


def composite_sheet(root: Path, manifest: Mapping, appearance: Mapping[str, str]) -> Image.Image:
    size = (manifest["sheetWidth"], manifest["sheetHeight"])
    out = Image.new("RGBA", size, (0, 0, 0, 0))
    for sheet in layer_sheets(manifest, appearance):
        with Image.open(root / ART / sheet) as im:
            out.alpha_composite(im.convert("RGBA"))
    return out


def _frame(sheet: Image.Image, manifest: Mapping, direction: str, frame: str) -> Image.Image:
    f = manifest["frames"][direction][frame]
    return sheet.crop((f["x"], f["y"], f["x"] + f["w"], f["y"] + f["h"]))


def _grid(cells: list[list[Image.Image]], cell: tuple[int, int], scale: int) -> Image.Image:
    """Cells on a dark backdrop, 1 cell gap, then scaled (nearest)."""
    w, h = cell
    gap = 4
    cols = max(len(r) for r in cells)
    im = Image.new(
        "RGBA", (cols * (w + gap) + gap, len(cells) * (h + gap) + gap), (34, 29, 46, 255)
    )
    for r, row in enumerate(cells):
        for c, frame in enumerate(row):
            im.alpha_composite(frame, (gap + c * (w + gap), gap + r * (h + gap)))
    return im.resize((im.width * scale, im.height * scale), Image.Resampling.NEAREST)


def _axis(manifest: Mapping, aid: str) -> dict:
    return next(a for a in manifest["axes"] if a["id"] == aid)


def avatar_outputs(root: Path, manifest: Mapping) -> dict[str, bytes]:
    default = manifest["default"]
    cell = (manifest["frameWidth"], manifest["frameHeight"])
    dirs = manifest["directions"]

    def front_row(appearances: list[dict]) -> list[Image.Image]:
        return [
            _frame(composite_sheet(root, manifest, a), manifest, "down", "walk0")
            for a in appearances
        ]

    out: dict[str, bytes] = {}
    for aid in ("skin", "outfit", "accessory"):
        opts = [o["id"] for o in _axis(manifest, aid)["options"]]
        row = front_row([{**default, aid: o} for o in opts])
        out[f"avatar/axis-{aid}.png"] = png(_grid([row], cell, AVATAR_SCALE))
    styles = [o["id"] for o in _axis(manifest, "hairStyle")["options"]]
    colors = [o["id"] for o in _axis(manifest, "hairColor")["options"]]
    rows = [
        front_row([{**default, "hairStyle": s, "hairColor": c} for c in colors]) for s in styles
    ]
    out["avatar/hair-grid.png"] = png(_grid(rows, cell, AVATAR_SCALE))
    for i, appearance in enumerate((default, *SAMPLE_APPEARANCES)):
        sheet = composite_sheet(root, manifest, appearance)
        grid = [[_frame(sheet, manifest, d, f) for f in manifest["frameNames"]] for d in dirs]
        out[f"avatar/sheet-{i}.png"] = png(_grid(grid, cell, SHEET_SCALE))
    return out


# ------------------------------------------------------------------------ helpers


def _rel(target: Path, out: Path) -> str:
    return Path(os.path.relpath(target, out)).as_posix()


def _e(text: object) -> str:
    return html.escape(str(text), quote=True)


def _props(tile: Mapping) -> dict:
    return {p["name"]: p["value"] for p in tile.get("properties", [])}


def size_report(root: Path) -> list[tuple[str, int, int]]:
    """``(dir, files, bytes)`` for each top-level art/map directory, sorted."""
    rows = []
    for base in (root / ART, root / MAPS):
        groups: dict[str, tuple[int, int]] = {}
        for p in sorted(base.rglob("*")):
            if not p.is_file():
                continue
            rel = p.relative_to(root).as_posix()
            parts = p.relative_to(base).parts
            key = (base / parts[0]).relative_to(root).as_posix() if len(parts) > 1 else rel
            n, b = groups.get(key, (0, 0))
            groups[key] = (n + 1, b + p.stat().st_size)
        rows.extend((k, n, b) for k, (n, b) in sorted(groups.items()))
    return rows


# --------------------------------------------------------------------------- html

_CSS = """
:root { color-scheme: dark; --bg:#15121d; --surface:#221d2e; --raised:#2f2840;
  --border:#3a3250; --text:#ece6f5; --muted:#a99fbb; --primary:#b46cff; --accent:#ff5c8a; }
* { box-sizing: border-box; }
body { margin: 0; background: var(--bg); color: var(--text);
  font: 14px/1.5 system-ui, sans-serif; }
header, section { max-width: 1280px; margin: 0 auto; padding: 16px; }
h1 { font-size: 22px; margin: 8px 0; } h2 { font-size: 18px; color: var(--primary);
  border-bottom: 1px solid var(--border); padding-bottom: 4px; margin-top: 32px; }
h3 { font-size: 15px; margin: 16px 0 6px; } p, li { color: var(--muted); }
nav a { color: var(--accent); margin-right: 12px; }
img { image-rendering: pixelated; max-width: 100%; }
.maps figure { margin: 0 0 16px; } figcaption { color: var(--muted); font-size: 12px; }
.pair { display: flex; gap: 12px; flex-wrap: wrap; align-items: flex-start; }
.labels { display: flex; padding-left: 16px; font-size: 11px; color: var(--muted); }
.labels span { flex: 0 0 144px; text-align: center; overflow: hidden; }
.sheet { display: grid; gap: 12px; }
.contact { display: flex; flex-wrap: wrap; gap: 10px; }
.contact figure { margin: 0; background: var(--surface); border: 1px solid var(--border);
  border-radius: 4px; padding: 6px; display: flex; flex-direction: column;
  align-items: center; min-width: 96px; }
.contact .sprite { display: flex; align-items: flex-end; justify-content: center;
  min-height: 64px; background: repeating-conic-gradient(#2a2438 0 25%, #1f1a2a 0 50%)
  0 0 / 16px 16px; padding: 4px; }
.contact code { font-size: 11px; color: var(--text); }
.contact small { font-size: 10px; color: var(--muted); text-align: center; }
.tile { width: 64px; height: 64px; background-size: 512px 256px;
  image-rendering: pixelated; }
table { border-collapse: collapse; } td, th { border: 1px solid var(--border);
  padding: 2px 8px; text-align: left; } td.num { text-align: right; }
.picker { display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 12px; }
.picker label { display: flex; flex-direction: column; font-size: 12px; color: var(--muted); }
select { background: var(--raised); color: var(--text); border: 1px solid var(--border);
  padding: 4px; }
.stage { display: grid; grid-template-columns: repeat(3, max-content); gap: 16px; }
.stage .cell { text-align: center; font-size: 11px; color: var(--muted); }
.av { position: relative; width: 96px; height: 96px; background: var(--surface);
  border: 1px solid var(--border); }
.av div { position: absolute; inset: 0; background-repeat: no-repeat;
  image-rendering: pixelated; }
"""

_JS = """
const ART = %(art)s;
const M = %(manifest)s;
const SCALE = 3;
const sel = {};
const picker = document.getElementById('picker');
for (const axis of M.axes) {
  const label = document.createElement('label');
  label.textContent = axis.id;
  const s = document.createElement('select');
  for (const o of axis.options) {
    const opt = document.createElement('option');
    opt.value = o.id; opt.textContent = o.id;
    if (o.id === M.default[axis.id]) opt.selected = true;
    s.appendChild(opt);
  }
  s.addEventListener('change', render);
  sel[axis.id] = s;
  label.appendChild(s);
  picker.appendChild(label);
}
function sheets() {
  const out = [];
  for (const lid of M.layerOrder) {
    const layer = M.layers.find(l => l.id === lid);
    const opt = layer.options.find(o => layer.axes.every(a => o.select[a] === sel[a].value));
    if (opt && opt.sheet) out.push(ART + opt.sheet);
  }
  return out;
}
const views = [];
for (const d of M.directions) for (const f of ['walk', 'sit', 'sing']) views.push([d, f]);
const stage = document.getElementById('stage');
const cells = views.map(([d, f]) => {
  const cell = document.createElement('div'); cell.className = 'cell';
  const av = document.createElement('div'); av.className = 'av';
  cell.appendChild(av); cell.appendChild(document.createTextNode(d + ' ' + f));
  stage.appendChild(cell);
  return { d, f, av };
});
function render() {
  const list = sheets();
  for (const c of cells) {
    c.av.replaceChildren(...list.map(src => {
      const layer = document.createElement('div');
      layer.style.backgroundImage = 'url("' + src + '")';
      layer.style.backgroundSize = (M.sheetWidth * SCALE) + 'px ' + (M.sheetHeight * SCALE) + 'px';
      return layer;
    }));
  }
  tick();
}
let step = 0;
function tick() {
  for (const c of cells) {
    const name = c.f === 'walk' ? M.walkCycle[step %% M.walkCycle.length] : c.f;
    const fr = M.frames[c.d][name];
    for (const layer of c.av.children)
      layer.style.backgroundPosition = (-fr.x * SCALE) + 'px ' + (-fr.y * SCALE) + 'px';
  }
}
render();
setInterval(() => { step++; tick(); }, 180);
"""


def _labels(ids: list[str]) -> str:
    return '<div class="labels">' + "".join(f"<span>{_e(i)}</span>" for i in ids) + "</div>"


def _tileset_html(root: Path, out: Path) -> str:
    parts = []
    for path in sorted((root / TILESETS).glob("*.tsj")):
        ts = json.loads(path.read_text(encoding="utf-8"))
        tiles = ts.get("tiles", [])
        rel = path.relative_to(root).as_posix()
        parts.append(
            f"<h3>{_e(path.stem)} <small>({len(tiles)} tiles, <code>{_e(rel)}</code>)</small></h3>"
        )
        parts.append('<div class="contact">')
        if "image" in ts:  # grid tileset
            src = _rel((path.parent / ts["image"]).resolve(), out)
            cols, tw, th = ts["columns"], ts["tilewidth"], ts["tileheight"]
            size = f"{ts['imagewidth'] * 2}px {ts['imageheight'] * 2}px"
            for t in tiles:
                p = _props(t)
                x, y = (t["id"] % cols) * tw * 2, (t["id"] // cols) * th * 2
                style = f"background-image:url('{src}');background-size:{size};"
                style += f"background-position:-{x}px -{y}px"
                parts.append(
                    f'<figure><div class="sprite"><div class="tile" style="{_e(style)}"></div>'
                    f"</div><code>{t['id']} {_e(p.get('name'))}</code>"
                    f"<small>{_e(p.get('kind'))}{' · collides' if p.get('collides') else ''}"
                    "</small></figure>"
                )
        else:  # image collection
            for t in tiles:
                p = _props(t)
                src = _rel((path.parent / t["image"]).resolve(), out)
                w, h = t["imagewidth"], t["imageheight"]
                flags = [k for k in ("collides", "wallMounted", "seat", "underlay", "ceiling")
                         if p.get(k)]  # fmt: skip
                extra = [f"{p.get('footprintW')}\u00d7{p.get('footprintH')}"]
                if p.get("seatFacing"):
                    extra.append(f"faces {p['seatFacing']}")
                if p.get("doorState"):
                    extra.append(str(p["doorState"]))
                parts.append(
                    f'<figure><div class="sprite"><img src="{_e(src)}" width="{w * 2}" '
                    f'height="{h * 2}" alt="{_e(p.get("name"))}"></div>'
                    f"<code>{t['id']} {_e(p.get('name'))}</code>"
                    f"<small>{_e(p.get('kind'))} · {w}&times;{h} · {_e(' · '.join(extra + flags))}"
                    "</small></figure>"
                )
        parts.append("</div>")
    return "\n".join(parts)


def _page(root: Path, out: Path, manifest: Mapping) -> str:
    art = _rel(root / ART, out) + "/"
    maps = map_paths(root)
    axis_ids = {a["id"]: [o["id"] for o in a["options"]] for a in manifest["axes"]}
    sizes = size_report(root)
    total = sum(b for _, _, b in sizes)
    body = [
        "<!doctype html>",
        '<html lang="en"><head><meta charset="utf-8">',
        '<meta name="viewport" content="width=device-width, initial-scale=1">',
        f"<title>Loft art preview</title><style>{_CSS}</style></head><body>",
        "<header><h1>Loft art preview</h1>",
        "<p>Generated by <code>uv run loft-art preview</code> from the committed outputs "
        "(run <code>uv run loft-art build</code> first). Sprites are linked from "
        f"<code>{_e(ART)}</code>; nothing here is committed.</p>",
        '<nav><a href="#maps">Maps</a><a href="#avatar">Avatar</a>'
        '<a href="#tilesets">Tilesets</a><a href="#size">Size</a></nav></header>',
        '<section id="maps" class="maps"><h2>Maps</h2>',
        f"<p>render-map at {MAP_SCALE}&times;. Lights are engine glow and appear only in the debug "
        "overlay (circles), with collision (red), spawn (green), door (blue, target), seats "
        "(yellow, facing arrow) and blocked cells (&times;).</p>",
    ]
    for p in maps:
        body.append(
            f'<h3>{_e(p.stem)}</h3><div class="pair">'
            f'<figure><img src="maps/{_e(p.stem)}.png" alt="{_e(p.stem)}">'
            "<figcaption>plain</figcaption></figure>"
            f'<figure><img src="maps/{_e(p.stem)}-debug.png" alt="{_e(p.stem)} debug">'
            "<figcaption>--debug</figcaption></figure></div>"
        )
    body += [
        "</section>",
        '<section id="avatar"><h2>Avatar</h2>',
        "<h3>Picker (all 9 600 combinations, animated)</h3>",
        "<p>Stacks the committed layer sheets in <code>layerOrder</code> exactly as the "
        "manifest's resolve rule says. Walk loops <code>walkCycle</code>.</p>",
        '<div id="picker" class="picker"></div><div id="stage" class="stage"></div>',
        f"<p>default: <code>{_e(json.dumps(manifest['default'], sort_keys=True))}</code></p>",
    ]
    for aid in ("skin", "outfit", "accessory"):
        body.append(f"<h3>{_e(aid)} (others at default)</h3>")
        body.append(f'<img src="avatar/axis-{aid}.png" alt="{_e(aid)}">')
        body.append(_labels(axis_ids[aid]))
    body.append(
        "<h3>hairStyle (rows: "
        + _e(", ".join(axis_ids["hairStyle"]))
        + ") &times; hairColor (columns)</h3>"
    )
    body.append(_labels(axis_ids["hairColor"]))
    body.append('<img src="avatar/hair-grid.png" alt="hair grid">')
    body.append(
        "<h3>Composited sheets</h3><p>Rows: "
        + _e(", ".join(manifest["directions"]))
        + ". Columns: "
        + _e(", ".join(manifest["frameNames"]))
        + '.</p><div class="pair">'
    )
    for i, a in enumerate((manifest["default"], *SAMPLE_APPEARANCES)):
        caption = " · ".join(a[k] for k in sorted(a))
        body.append(
            f'<figure><img src="avatar/sheet-{i}.png" alt="sheet {i}">'
            f"<figcaption>{'default: ' if i == 0 else ''}{_e(caption)}</figcaption></figure>"
        )
    body += [
        "</div></section>",
        '<section id="tilesets"><h2>Tilesets and props</h2>',
        "<p>Shown at 2&times;, labelled with tile id, <code>name</code>, kind, size, footprint "
        "and flags (tileset properties).</p>",
        _tileset_html(root, out),
        '<img src="palette.png" alt="palette" width="384">',
        "<figcaption>palette.png</figcaption></section>",
        '<section id="size"><h2>Size</h2><table><tr><th>path</th><th>files</th><th>bytes</th></tr>',
    ]
    body += [
        f'<tr><td><code>{_e(k)}</code></td><td class="num">{n}</td><td class="num">{b:,}</td></tr>'
        for k, n, b in sizes
    ]
    body += [
        f'<tr><th>total</th><td class="num">{sum(n for _, n, _ in sizes)}</td>'
        f'<th class="num">{total:,}</th></tr></table>',
        f"<p>Budget {SIZE_BUDGET:,} bytes (≤ 1 MB): "
        f"{'within' if total <= SIZE_BUDGET else 'OVER'}.</p></section>",
        "<script>"
        + _JS % {"art": json.dumps(art), "manifest": json.dumps(manifest, sort_keys=True)}
        + "</script>",
        "</body></html>",
    ]
    return "\n".join(body) + "\n"


def preview_outputs(root: Path, out: Path) -> dict[str, bytes]:
    """Every preview file, ``{path relative to out: bytes}``."""
    manifest = load_manifest(root)
    files: dict[str, bytes] = {}
    for p in map_paths(root):
        m = load_map(p)
        files[f"maps/{p.stem}.png"] = png(render_map(m, scale=MAP_SCALE))
        files[f"maps/{p.stem}-debug.png"] = png(render_map(m, scale=MAP_SCALE, debug=True))
    files.update(avatar_outputs(root, manifest))
    files["palette.png"] = swatch_png()
    files["index.html"] = _page(root, out.resolve(), manifest).encode("utf-8")
    return dict(sorted(files.items()))


def write(base: Path, files: Mapping[str, bytes]) -> list[Path]:
    written = []
    for rel, data in files.items():
        target = base / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        if not target.is_file() or target.read_bytes() != data:
            target.write_bytes(data)
        written.append(target)
    return written
