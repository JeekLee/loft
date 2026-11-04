/**
 * The art track's `avatar-manifest.json` (M2a A2, packages/art/README.md "Avatar"): the only source of
 * avatar ids, layer order, sheet layout and the default look. Nothing here is hand-copied from it.
 *
 * An appearance is one option id per axis (`skin`, `hairStyle`, `hairColor`, `outfit`, `accessory`).
 * Resolving: a missing or unknown id becomes that axis's `default` (ruling R11); each layer in `layerOrder`
 * draws the option whose `select` equals the appearance restricted to that layer's axes, skipping `sheet: null`.
 */

export type AvatarDirection = "down" | "left" | "right" | "up";
export type AvatarFrameName = "walk0" | "walk1" | "walk2" | "sit" | "sing";
export type FrameRect = { x: number; y: number; w: number; h: number };
export type AvatarLook = Readonly<Record<string, string>>;

type LayerOption = { id: string; select: Record<string, string>; sheet: string | null };
type Layer = { id: string; axes: string[]; options: LayerOption[] };
/** An editor axis; `nameKey`s are i18n keys (ko.json `avatar.*`). */
export type AvatarAxis = { id: string; nameKey: string; options: { id: string; nameKey: string }[] };
type Axis = AvatarAxis;

export type AvatarManifest = {
  readonly frameWidth: number;
  readonly frameHeight: number;
  readonly sheetWidth: number;
  readonly sheetHeight: number;
  readonly directions: readonly AvatarDirection[];
  readonly frameNames: readonly AvatarFrameName[];
  readonly walkCycle: readonly AvatarFrameName[];
  readonly layerOrder: readonly string[];
  readonly default: AvatarLook;
  readonly axes: readonly Axis[];
  readonly layers: readonly Layer[];
  frame(direction: AvatarDirection, frame: AvatarFrameName): FrameRect;
  /** Frame-pixel anchors (`head` top of the skull, `feet` the floor or seat contact point). */
  anchor(direction: AvatarDirection, frame: AvatarFrameName): { head: { x: number; y: number }; feet: { x: number; y: number } };
};

type RawManifest = {
  version: number;
  frameWidth: number;
  frameHeight: number;
  sheetWidth: number;
  sheetHeight: number;
  directions: AvatarDirection[];
  frameNames: AvatarFrameName[];
  walkCycle: AvatarFrameName[];
  layerOrder: string[];
  frames: Record<string, Record<string, FrameRect>>;
  anchors: Record<string, Record<string, { head: { x: number; y: number }; feet: { x: number; y: number } }>>;
  axes: Axis[];
  layers: Layer[];
  default: Record<string, string>;
};

export function parseAvatarManifest(json: unknown): AvatarManifest {
  const m = json as Partial<RawManifest>;
  if (
    m.version !== 1 ||
    !Array.isArray(m.layerOrder) ||
    !Array.isArray(m.layers) ||
    !Array.isArray(m.axes) ||
    !m.frames ||
    !m.anchors ||
    !m.default
  ) {
    throw new Error("Unsupported avatar manifest");
  }
  const raw = m as RawManifest;
  const layersById = new Map(raw.layers.map((l) => [l.id, l]));
  return {
    frameWidth: raw.frameWidth,
    frameHeight: raw.frameHeight,
    sheetWidth: raw.sheetWidth,
    sheetHeight: raw.sheetHeight,
    directions: raw.directions,
    frameNames: raw.frameNames,
    walkCycle: raw.walkCycle,
    layerOrder: raw.layerOrder,
    default: raw.default,
    axes: raw.axes,
    layers: raw.layerOrder.map((id) => {
      const layer = layersById.get(id);
      if (!layer) throw new Error(`Avatar manifest layer ${id} missing`);
      return layer;
    }),
    frame(direction, frame) {
      const rect = raw.frames[direction]?.[frame];
      if (!rect) throw new Error(`No avatar frame ${direction}/${frame}`);
      return rect;
    },
    anchor(direction, frame) {
      const anchor = raw.anchors[direction]?.[frame];
      if (!anchor) throw new Error(`No avatar anchor ${direction}/${frame}`);
      return anchor;
    },
  };
}

/** One valid id per axis: unknown or missing ids become the manifest default (R11). */
export function resolveAppearance(manifest: AvatarManifest, look: Partial<AvatarLook>): Record<string, string> {
  const resolved: Record<string, string> = {};
  for (const axis of manifest.axes) {
    const wanted = look[axis.id];
    const valid = wanted !== undefined && axis.options.some((o) => o.id === wanted);
    resolved[axis.id] = valid ? wanted : (manifest.default[axis.id] ?? axis.options[0]?.id ?? "");
  }
  return resolved;
}

/** Sheet paths (relative to `assets/art/`) to draw, bottom layer first. */
export function sheetsFor(manifest: AvatarManifest, look: Partial<AvatarLook>): string[] {
  const resolved = resolveAppearance(manifest, look);
  const sheets: string[] = [];
  for (const layer of manifest.layers) {
    const option = layer.options.find((o) => layer.axes.every((axis) => o.select[axis] === resolved[axis]));
    if (option?.sheet) sheets.push(option.sheet);
  }
  return sheets;
}

/** Cache key of the resolved look (equal looks after fallback share one composited texture). */
export function appearanceKey(manifest: AvatarManifest, look: Partial<AvatarLook>): string {
  const resolved = resolveAppearance(manifest, look);
  return manifest.axes.map((axis) => resolved[axis.id]).join("|");
}
