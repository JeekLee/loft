"""Export the M18 review deliverable: python -m loft_art.maps.studio_concept OUT."""

import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageEnhance

from ..cli import find_repo_root
from .render import _debug_overlay, render_map, write_png
from .studio_designs import DESIGNS
from .tmj import load_map
from .validate import WalkGrid

LOOKS = {
    "default": "original wood floor / grey wall",
    "listening": "woven sand carpet / warm cream wallpaper and oak wainscot",
    "recording": "charcoal studio carpet / dark acoustic foam",
    "vinyl": "dark walnut planks / walnut wall panels and brass trim",
    "live": "concrete slabs / exposed grey masonry",
}


def concept_glow(m, image):
    """Approximate map light objects for review only; never used by build assets."""
    glow = Image.new("RGB", image.size)
    pixels = glow.load()
    for light in m.of_type("light"):
        color = light.prop("color")
        rgb = [int(color[i : i + 2], 16) for i in (3, 5, 7)]
        radius, strength = light.prop("radius"), light.prop("intensity")
        for y in range(max(0, int(light.y - radius)), min(image.height, int(light.y + radius) + 1)):
            for x in range(
                max(0, int(light.x - radius)), min(image.width, int(light.x + radius) + 1)
            ):
                distance = ((x - light.x) ** 2 + (y - light.y) ** 2) ** 0.5
                power = max(0, 1 - distance / radius) ** 1.5 * strength * 0.65
                old = pixels[x, y]
                pixels[x, y] = tuple(min(255, int(old[i] + rgb[i] * power)) for i in range(3))
    base = ImageEnhance.Brightness(image.convert("RGB")).enhance(0.8)
    result = ImageChops.add(base, glow).convert("RGBA")
    result.putalpha(image.getchannel("A"))
    return result


def export(out: Path):
    out.mkdir(parents=True, exist_ok=True)
    root = find_repo_root()
    images, notes = (
        [],
        [
            "# M18 studio concepts",
            "",
            "Native 32px tiles; 1x and nearest-neighbour enlargements. "
            "Concept-only glow approximates map light objects; "
            "shipped sprites/cards do not bake light.",
            "",
        ],
    )
    for design, stem in DESIGNS.items():
        m = load_map(root / "maps" / f"{stem}.tmj")
        im = concept_glow(m, render_map(m))
        write_png(im, out / f"{design}.png")
        write_png(
            im.resize((im.width * 3, im.height * 3), Image.Resampling.NEAREST),
            out / f"{design}@3x.png",
        )
        debug = im.resize((im.width * 3, im.height * 3), Image.Resampling.NEAREST)
        debug.alpha_composite(_debug_overlay(m, debug.size, 3))
        draw = ImageDraw.Draw(debug)
        for i, seat in enumerate(m.of_type("seat"), 1):
            draw.text(
                (seat.x * 3 + 10, seat.y * 3),
                str(i),
                fill="white",
                stroke_width=2,
                stroke_fill="black",
            )
        for computer in m.of_type("computer"):
            x0, y0, x1, y1 = computer.rect()
            draw.rectangle((x0 * 3, y0 * 3, x1 * 3, y1 * 3), outline="cyan", width=3)
            draw.text(
                (x0 * 3, y0 * 3), "computer", fill="cyan", stroke_width=1, stroke_fill="black"
            )
        write_png(debug, out / f"{design}-overlay@3x.png")
        images.append((design, im.resize((im.width * 2, im.height * 2), Image.Resampling.NEAREST)))
        grid = WalkGrid.from_map(m)
        count = sum(grid.walkable((x, y)) for y in range(m.height) for x in range(m.width))
        notes += [
            f"## {design}",
            f"- Floor / wall: {LOOKS[design]}",
            "- Computer object: "
            + (m.of_type("computer")[0].raw.get("name") or "original desk laptop"),
            f"- Size: {m.width}x{m.height} tiles / {im.width}x{im.height}px; "
            f"{count} walkable cells.",
            f"- Seats ({len(m.of_type('seat'))}): "
            + ", ".join(
                f"{i}: ({s.x:g},{s.y:g}) {s.prop('facing')} / {s.prop('group')}"
                for i, s in enumerate(m.of_type("seat"), 1)
            ),
        ]
        for kind in ("computer", "booth", "door", "spawn"):
            notes.append(
                f"- {kind}: "
                + ", ".join(str((o.x, o.y, o.width, o.height)) for o in m.of_type(kind))
            )
        from ..props.studio_designs import TILES

        new = {tile.name for tile in TILES}
        used = sorted(
            {m.tile(o.gid).name for o in m.objects if o.gid and m.tile(o.gid).name in new}
        )
        notes += ["- New props: " + (", ".join(used) or "none"), ""]
    sheet = Image.new(
        "RGBA",
        (sum(im.width + 24 for _, im in images) + 24, max(im.height for _, im in images) + 80),
        (21, 18, 29, 255),
    )
    draw = ImageDraw.Draw(sheet)
    x = 24
    for name, im in images:
        draw.text((x, 16), name, fill="white", font_size=24)
        sheet.alpha_composite(im, (x, 56))
        x += im.width + 24
    write_png(sheet, out / "sheet.png")
    (out / "notes.md").write_text("\n".join(notes) + "\n")


if __name__ == "__main__":
    export(Path(sys.argv[1]))
