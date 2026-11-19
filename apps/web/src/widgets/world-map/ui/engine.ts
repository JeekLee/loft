import { EASEL_IMAGE, easelPlacements } from "../model/easels";
import { isLegacyDoorPhoto } from "@/shared/lib/door-photo";
import { type Insets } from "@/shared/lib/geometry";
import { Facing, StudioSlotState } from "@loft/protocol";
import Phaser from "phaser";

import {
  appearanceKey,
  type AvatarDirection,
  type AvatarFrameName,
  type AvatarManifest,
  composeAvatarSheet,
  loadBrowserImage,
} from "@/entities/avatar";
import { boardUnreadStore } from "@/entities/bulletin";
import { emoteEmoji, worldNoticeKey, type World, type WorldFloor, type WorldPerson, type WorldState } from "@/entities/world";
import { features } from "@/shared/config/features";
import { t } from "@/shared/lib/i18n";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { color, font, presenceOpacity } from "@/shared/ui/tokens";

import { createNeonFlicker, neonLayout } from "../model/studio-neon";

import { routePersonClick } from "../model/person-hit";

import { createDoorIntroDisclosure } from "../model/door-intro-disclosure";
import { createDoorPhotos, layoutDoorIntro, visibleDoorIntro } from "../model/door-photo";
import { attachNotificationBadge } from "../model/notification-badge";

import { frameCamera, horizontalFollowOffset, pixelAlignedScroll } from "../model/camera-frame";
import { avoidPromptOverlays, layoutPrompt, promptTextStyle } from "../model/prompt-layout";
import { layoutNameTag } from "../model/name-tag";
import { avatarDepth, DEPTH, labelDepth, propDepth, seatedDepth } from "../model/depth";
import { litMapRegions, NIGHT_ALPHA, plateLightCutouts } from "../model/lighting";
import { type DoorSprite, doorPresentation, doorSprites, fitText } from "../model/doors";
import type { Interaction } from "../model/interaction";
import type { MapModel, Rect, TileImage } from "../model/map-format";
import { createMapSession, type MapRenderer, type MapSession, type MapStatus } from "../model/map-session";
import { createSpeakingRings, type SpeakingRings, type SpeakingSource } from "../model/speaking-rings";
import { BUBBLE_FONT, CANVAS_FONTS, createCanvasGlyphs, PHASER_METRICS_TEXT, PIXEL_TAG_FAMILY, PIXEL_TAG_FONT } from "../model/pixel-glyphs";
import { startLoading } from "../model/texture-load";

/**
 * The Phaser side of the world map (the only module that imports Phaser, lazily loaded as its own chunk).
 * The scene is only the renderer of a `MapSession` (keyboard, store subscription, loading, controller: all in
 * `../model`, tested without Phaser). Positions, bubbles and emotes are read from the store every frame,
 * never through React. `destroy()` disposes the session before the game, so no listener outlives the map.
 */

export type MapEngineOptions = {
  parent: HTMLElement;
  /** Injected for deterministic sign flicker; clock defaults to world.now. */
  random?: () => number;
  safeInsets?: Insets;
  world: World;
  onDoor: (target: string) => void;
  /** K5 owns the report form; absent callback leaves the action unconnected. */
  onReportDoorPhoto?: (studioId: string, photoVersion: number) => void;
  onHint: (hint: Interaction | null) => void;
  onStatus: (status: MapStatus) => void;
  /** Translated labels for the shared in-world interaction prompt. */
  openPrompt: string;
  boardPrompt?: string;
  computerPrompt?: string;
  onEasel?: (slot: number) => void;
  onWindow?: (kind: "board" | "computer") => void;
  seatPrompt?: string;
  standPrompt?: string;
  onPersonClicked?: (userId: string, anchor: { x: number; y: number }) => void;
  /** M3 V7: the voice store, for the `live` speaking ring (me and people I hear); null/absent = voice off. */
  voice?: SpeakingSource | null;
};

export type MapEngine = {
  setSafeInsets(insets: Insets): void;
  setWindowPrompts(board: string, computer: string): void;
  /** Same as the E key. */
  interact(): void;
  /** Loads the floor again after a failure. */
  retry(): void;
  /** Rolling frame-time numbers (dev/e2e: `window.__LOFT_E2E__.mapStats()`). */
  stats(): MapStats;
  /** What the scene draws right now (e2e: `window.__LOFT_E2E__.mapView()`). */
  inspect(): MapView;
  /** Changes the "E or tap to open" prompt text (language change) without restarting the game. */
  setOpenPrompt(text: string, seat?: string, stand?: string): void;
  /** A map pixel → page (client) coordinates, for e2e clicks; null before the floor is drawn. */
  toClient(point: { x: number; y: number }): { x: number; y: number } | null;
  destroy(): void;
};

/** The drawn scene, read by the live e2e: avatars as rendered (bubble/emote text only while visible). */
export type MapView = {
  mapId: string | null;
  neons: { studioId: string; text: string; alpha: number; x: number; y: number; bounds: ScreenBounds; color: string }[];
  boardUnreadDot: boolean;
  boardPromptDot: boolean;
  boardMarker: { alpha: number; pulsing: boolean; x: number; y: number } | null;
  /** How the map sits in the canvas (M2b R4): zoom, map scroll and the viewport in canvas pixels; null before a floor. */
  camera: { zoom: number; scrollX: number; scrollY: number; viewport: { x: number; y: number; width: number; height: number } } | null;
  /** Unified prompt position (map pixels), rendered text and screen bounds; null while hidden. */
  prompt: { x: number; y: number; text: string; bounds: { x: number; y: number; width: number; height: number } } | null;
  /** `speaking`: the `live` ring is drawn around the avatar (M3 V7). */
  avatars: { userId: string; frame: string; name: string; awayLabel: string | null; alpha: number; x: number; y: number; bubble: string | null; emote: string | null; speaking: boolean; labelBounds: ScreenBounds; bubbleBounds: ScreenBounds | null; emoteBounds: ScreenBounds | null }[];
  elevators: { x: number; y: number; width: number; height: number }[];
  easels: { slot: number; x: number; y: number; depth: number }[];
  doors: { target: string; slot: number | null; x: number; y: number; width: number; height: number }[];
  /** M4: each slotted studio door as drawn: sprite name and the name plate text (empty when none). */
  doorIntro: { studioId: string; text: string; fullText: string; photoVersion: number; bounds: ScreenBounds } | null;
  slots: { slot: number; sprite: string; nameplate: string; photoKey: string | null; photoFilter: "nearest" | "linear" | null; photoRect: ScreenBounds | null; depths: { image: number; plate: number | null; photo: number | null; fill: number | null } }[];
};

type ScreenBounds = { x: number; y: number; width: number; height: number };

type DoorObjects = { plateFill: Phaser.GameObjects.Graphics | null; sprite: DoorSprite; image: Phaser.GameObjects.Image; plate: Phaser.GameObjects.Text | null; name: string; spriteName: string; photo: Phaser.GameObjects.Image | null };

/** Frame interval numbers, plus `workMs*` = time spent in the scene's own update per frame. */
export type MapStats = {
  frames: number;
  avgMs: number;
  p95Ms: number;
  maxMs: number;
  fps: number;
  workAvgMs: number;
  workP95Ms: number;
  avatars: number;
};

const DIRECTIONS: Record<Facing, AvatarDirection> = {
  [Facing.UNSPECIFIED]: "down",
  [Facing.DOWN]: "down",
  [Facing.UP]: "up",
  [Facing.LEFT]: "left",
  [Facing.RIGHT]: "right",
};
/** One walk-cycle frame lasts this long (4 frames ≈ one step pair at 4 tiles/s). */
const WALK_FRAME_MS = 140;

/** The texts a canvas font is drawn in, and the loader that redraws them once missing faces arrive (TD-003). */
type CanvasGlyphs = { texts: Set<Phaser.GameObjects.Text>; request(text: string): void; flush(): void };

/** A text that asks its font for the glyphs of every string it is given, so they can arrive and be redrawn. */
class GlyphText extends Phaser.GameObjects.Text {
  private readonly glyphs: CanvasGlyphs;

  constructor(scene: Phaser.Scene, style: Phaser.Types.GameObjects.Text.TextStyle, glyphs: CanvasGlyphs) {
    super(scene, 0, 0, "", style);
    this.glyphs = glyphs;
    glyphs.texts.add(this);
    this.once(Phaser.GameObjects.Events.DESTROY, () => glyphs.texts.delete(this));
  }

  override setText(value: string | string[]) {
    // The base constructor calls setText("") before `glyphs` is assigned.
    this.glyphs?.request(Array.isArray(value) ? value.join("\n") : value);
    return super.setText(value);
  }
}
const LIGHT_TEXTURE = "loft:light";
/** Edge shading inside the map frame ("outside the building" reads darker towards the edge). */
const VIGNETTE_X_TEXTURE = "loft:vignette-x";
const VIGNETTE_Y_TEXTURE = "loft:vignette-y";
/** Width of the edge shading, in map pixels (half a tile). */
const VIGNETTE_PX = 16;
const VIGNETTE_ALPHA = 0.55;
const hex = (value: string) => Number.parseInt(value.replace("#", ""), 16);

type AvatarObjects = {
  sprite: Phaser.GameObjects.Image;
  shadow: Phaser.GameObjects.Ellipse;
  /** The `live` speaking ring at the feet (M3 V7), scaled by the level. */
  ring: Phaser.GameObjects.Ellipse;
  label: Phaser.GameObjects.Text;
  away: Phaser.GameObjects.Text;
  bubble: Phaser.GameObjects.Text;
  bubbleId: number;
  emote: Phaser.GameObjects.Text;
  emoteId: number;
  phase: number;
};

const tileKey = (image: TileImage) => `tile:${image.url}`;

/** R-HF-DOOR-2 fix 2: no masks on ADD images. Preserve the original texture,
 * alpha and draw transform; clip only its output. Canvas clips before batchSprite
 * sets its own blend/alpha. WebGL uses disjoint screen scissors and flushes at edges.
 * Uncut maps take the exact original renderer path without any clipping work.
 */
export function clipLampLight(image: Phaser.GameObjects.Image, regions: () => readonly Rect[] | null) {
  type Camera = Phaser.Cameras.Scene2D.Camera;
  type Matrix = Phaser.GameObjects.Components.TransformMatrix;
  const lamp = image as Phaser.GameObjects.Image & {
    renderCanvas(r: Phaser.Renderer.Canvas.CanvasRenderer, src: Phaser.GameObjects.Image, c: Camera, p?: Matrix): void;
    renderWebGL(r: Phaser.Renderer.WebGL.WebGLRenderer, src: Phaser.GameObjects.Image, c: Camera, p?: Matrix): void;
  };
  const canvas = lamp.renderCanvas, webgl = lamp.renderWebGL;
  const screenRegions = (rects: readonly Rect[], camera: Camera): Rect[] => {
    const bounds = image.getBounds();
    const matrix = (camera as Camera & { matrix: Matrix }).matrix;
    return rects.filter(r => Phaser.Geom.Intersects.RectangleToRectangle(bounds, new Phaser.Geom.Rectangle(r.x, r.y, r.width, r.height))).map(r => {
      const a = matrix.transformPoint(r.x - camera.scrollX, r.y - camera.scrollY);
      const b = matrix.transformPoint(r.x + r.width - camera.scrollX, r.y + r.height - camera.scrollY);
      return { x: Math.round(a.x), y: Math.round(a.y), width: Math.round(b.x) - Math.round(a.x), height: Math.round(b.y) - Math.round(a.y) };
    });
  };
  lamp.renderCanvas = function(renderer, src, camera, parent) {
    const rects = regions();
    if (!rects) return canvas.call(this, renderer, src, camera, parent);
    const ctx = renderer.currentContext;
    ctx.save();
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.beginPath();
    for (const r of screenRegions(rects, camera)) ctx.rect(r.x, r.y, r.width, r.height);
    ctx.clip();
    canvas.call(this, renderer, src, camera, parent);
    ctx.restore();
  };
  lamp.renderWebGL = function(renderer, src, camera, parent) {
    const rects = regions();
    if (!rects) return webgl.call(this, renderer, src, camera, parent);
    const viewport = renderer.currentScissor;
    for (const r of screenRegions(rects, camera)) {
      const x = Math.max(r.x, viewport[0]!), y = Math.max(r.y, viewport[1]!);
      const right = Math.min(r.x + r.width, viewport[0]! + viewport[2]!);
      const bottom = Math.min(r.y + r.height, viewport[1]! + viewport[3]!);
      if (right <= x || bottom <= y) continue;
      renderer.pushScissor(x, y, right - x, bottom - y);
      webgl.call(this, renderer, src, camera, parent);
      renderer.flush();
      renderer.popScissor();
    }
  };
}

/** Mask-free night layer: the same colour/alpha over every non-emissive pixel. */
export function paintNight(night: Phaser.GameObjects.Graphics, width: number, height: number, regions: readonly Rect[] | null) {
  night.clear().fillStyle(hex(color.bg), NIGHT_ALPHA);
  for (const r of regions ?? [{ x: 0, y: 0, width, height }]) night.fillRect(r.x, r.y, r.width, r.height);
}

class WorldScene extends Phaser.Scene implements MapRenderer {
  private readonly options: MapEngineOptions;
  private session: MapSession | null = null;
  private rings: SpeakingRings | null = null;
  private map: MapModel | null = null;
  private plateLighting: { night: Phaser.GameObjects.Graphics; regions: Rect[] | null } | null = null;
  private mapObjects: Phaser.GameObjects.GameObject[] = [];
  private readonly avatars = new Map<string, AvatarObjects>();
  /** M4: the floor's slotted doors and plates; refreshed when `state.slots` changes. */
  private easelObjects: { slot: number; image: Phaser.GameObjects.Image }[] = [];
  private readonly doorObjects = new Map<number, DoorObjects>();
  private readonly photos = createDoorPhotos({
    load: (key, url, signal) => this.loadDoorPhoto(key, url, signal),
    release: key => { if (this.textures?.exists(key)) this.textures.remove(key); },
    show: (slot, key) => this.showDoorPhoto(slot, key),
  });
  private intro: { background: Phaser.GameObjects.Graphics; text: Phaser.GameObjects.Text; report: Phaser.GameObjects.Text; button: HTMLButtonElement; description: HTMLParagraphElement; disclosure: ReturnType<typeof createDoorIntroDisclosure>; fullRect: Rect | null; data: ReturnType<typeof visibleDoorIntro>; slot: number; layoutKey: string; width: number; height: number; x: number; y: number } | null = null;
  private readonly neonObjects = new Map<string, Phaser.GameObjects.Text>();
  private neonFlicker: ReturnType<typeof createNeonFlicker> | null = null;
  private appliedSlots: WorldState["slots"] | null = null;
  /** Door sprite names already reported missing (once each, review S6 M3). */
  private readonly missingSprites = new Set<string>();
  private readonly lookTextures = new Map<string, Promise<void>>();
  private readonly follow = { x: 0, y: 0 };
  /** Under the avatar for the nearest interaction (doors never open by walking onto them, only E / tap). */
  private prompt: Phaser.GameObjects.Text | null = null;
  private boardDot: Phaser.GameObjects.Container | null = null;
  private boardBadge: ReturnType<typeof attachNotificationBadge> | null = null;
  private readonly motion = window.matchMedia("(prefers-reduced-motion: reduce)");
  /** Pixel-font texts (tags, plates, intros) and Pretendard bubbles: each redrawn when its missing faces arrive. */
  private readonly pixelGlyphs = this.canvasGlyphs(PIXEL_TAG_FONT);
  private readonly bubbleGlyphs = this.canvasGlyphs(BUBBLE_FONT);

  /** Camera zoom: texts are sized in screen pixels (scale 1 / zoom), so tags stay 10 px at any zoom. */
  private zoom = 1;
  readonly frameTimes: number[] = [];
  readonly workTimes: number[] = [];

  constructor(options: MapEngineOptions) {
    super("world");
    this.options = options;
  }

  create() {
    this.cameras.main.on(Phaser.Cameras.Scene2D.Events.FOLLOW_UPDATE, () => {
      // Bounds clamp can reintroduce fractional scroll after Phaser rounds it.
      // Snap the final transform to avoid cracks between adjacent tile quads.
      const camera = this.cameras.main;
      const aligned = pixelAlignedScroll(camera.getWorldPoint(0, 0),
        { x: camera.scrollX, y: camera.scrollY }, camera.zoom);
      camera.setScroll(aligned.x, aligned.y);
      this.updateDoorIntro();
      this.positionPrompt();
    });
    this.makeLightTexture();
    this.makeVignetteTextures();
    this.input.on("pointerup", (pointer: Phaser.Input.Pointer) => {
      if (pointer.getDistance() > 8) return;
      this.intro?.disclosure.hide();
      const p = this.cameras.main.getWorldPoint(pointer.x, pointer.y);
      // A click in the dark around a centred map is not a walk target.
      if (!this.map || p.x < 0 || p.y < 0 || p.x >= this.map.widthPx || p.y >= this.map.heightPx) return;
      // Phaser retains prior depth-sort order for ties; Map insertion order cannot represent it.
      const renderedAvatars = [];
      {
        this.children.depthSort();
        const identities = new Map<Phaser.GameObjects.GameObject, string>([...this.avatars].map(([id, avatar]) => [avatar.sprite, id]));
        for (const object of this.children.list) {
          const userId = identities.get(object);
          const sprite = userId ? this.avatars.get(userId)?.sprite : undefined;
          if (userId && sprite?.visible) renderedAvatars.push({ userId, bounds: sprite.getBounds() });
        }
      }
      routePersonClick({
        controller: this.session?.controller() ?? null,
        selfUserId: this.options.world.store.getState().selfUserId,
        avatars: renderedAvatars,
        point: p,
        onPerson: userId => {
          const rect = this.options.parent.getBoundingClientRect();
          this.options.onPersonClicked?.(userId, { x: rect.left + pointer.x, y: rect.top + pointer.y });
        },
        walk: point => this.session?.clickAt(point),
      });
    });
    this.scale.on("resize", () => this.fitCamera());
    // Game.destroy emits DESTROY (not SHUTDOWN); listen to both, and startMapEngine().destroy disposes first.
    this.events.once(Phaser.Scenes.Events.SHUTDOWN, () => this.dispose());
    this.events.once(Phaser.Scenes.Events.DESTROY, () => this.dispose());
    this.rings = createSpeakingRings(this.options.voice ?? null, () => this.options.world.store.getState().selfUserId);
    this.session = createMapSession({
      world: this.options.world,
      renderer: this,
      target: window,
      onStatus: this.options.onStatus,
      onDoor: this.options.onDoor,
      onWindow: this.options.onWindow,
      onEasel: this.options.onEasel,

      onHint: this.options.onHint,
    });
  }

  interact() {
    this.session?.interact();
  }

  retry() {
    this.session?.retry();
  }

  dispose() {
    this.photos.clear();
    for (const text of this.neonObjects.values()) text.destroy();
    this.neonObjects.clear();
    this.neonFlicker = null;
    this.destroyIntro();
    this.boardBadge?.destroy();
    this.boardBadge = null;
    this.session?.dispose();
    this.session = null;
    this.rings?.dispose();
    this.rings = null;
  }

  // MapRenderer
  async prepare(map: MapModel, manifest: AvatarManifest): Promise<void> {
    // Canvas text does not redraw when a web font arrives later, and Phaser caches a text's metrics when it is made:
    // load the faces of the metrics string first (M3; the pixel font's primary file, TD-003). Texts with glyphs in
    // the secondary file load it through `glyphs` and redraw.
    await Promise.all(CANVAS_FONTS.map(font => document.fonts?.load(font, PHASER_METRICS_TEXT).catch(() => undefined)));
    await this.loadTileTextures(map, this.doorStateImages(map));
    await this.ensureLook(manifest, manifest.default);
  }

  show(map: MapModel, floor: WorldFloor) {
    this.clear();
    this.map = map;
    this.buildMap(map, floor);
    // Construct after prepare() loads the pixel font: Phaser caches font metrics at construction.
    this.prompt ??= this.makeText(10, { backgroundColor: color.surface.raised })
      .setOrigin(0, 0).setDepth(DEPTH.prompt).setVisible(false);
    this.fitCamera();
    this.cameras.main.startFollow(this.follow, true, 1, 0.2);
  }

  clear() {
    this.photos.clear();
    for (const text of this.neonObjects.values()) text.destroy();
    this.neonObjects.clear();
    this.neonFlicker = null;
    this.destroyIntro();
    this.map = null;
    this.prompt?.setVisible(false);
    this.boardBadge?.destroy();
    this.boardBadge = null;
    this.boardDot = null;
    for (const object of this.mapObjects) object.destroy();
    this.mapObjects = [];
    this.plateLighting = null;
    this.doorObjects.clear();
    this.easelObjects = [];
    this.appliedSlots = null;
    for (const avatar of this.avatars.values()) this.destroyAvatar(avatar);
    this.avatars.clear();
  }

  /** Radial white-to-transparent gradient, tinted per `light` object and blended additively. */
  private makeLightTexture() {
    const size = 128;
    const texture = this.textures.createCanvas(LIGHT_TEXTURE, size, size);
    if (!texture) return;
    const ctx = texture.getContext();
    const gradient = ctx.createRadialGradient(size / 2, size / 2, 0, size / 2, size / 2, size / 2);
    gradient.addColorStop(0, "rgba(255,255,255,1)");
    gradient.addColorStop(0.45, "rgba(255,255,255,0.45)");
    gradient.addColorStop(1, "rgba(255,255,255,0)");
    ctx.fillStyle = gradient;
    ctx.fillRect(0, 0, size, size);
    texture.refresh();
    texture.setFilter(Phaser.Textures.FilterMode.LINEAR);
  }

  /** Bg-coloured gradients, opaque-ish at the edge and clear inward: one horizontal, one vertical. */
  private makeVignetteTextures() {
    const shade = hex(color.bg);
    const rgb = `${(shade >> 16) & 255},${(shade >> 8) & 255},${shade & 255}`;
    for (const [key, w, h] of [
      [VIGNETTE_X_TEXTURE, 32, 1],
      [VIGNETTE_Y_TEXTURE, 1, 32],
    ] as const) {
      const texture = this.textures.createCanvas(key, w, h);
      if (!texture) continue;
      const ctx = texture.getContext();
      const gradient = ctx.createLinearGradient(0, 0, w > 1 ? w : 0, h > 1 ? h : 0);
      gradient.addColorStop(0, `rgba(${rgb},1)`);
      gradient.addColorStop(1, `rgba(${rgb},0)`);
      ctx.fillStyle = gradient;
      ctx.fillRect(0, 0, w, h);
      texture.refresh();
      texture.setFilter(Phaser.Textures.FilterMode.LINEAR);
    }
  }

  /** Every state sprite of the map's slotted doors (only the empty one is placed on the map). */
  private doorStateImages(map: MapModel): TileImage[] {
    if (!map.props.some(prop => prop.slot !== null)) return [];
    return [...map.tileGids].flatMap(([name, gid]) => {
      const image = name.startsWith("fixtures/studio-door-") ? map.tileImages.get(gid) : undefined;
      return image ? [image] : [];
    });
  }

  private loadTileTextures(map: MapModel, extra: TileImage[] = []): Promise<void> {
    let queued = 0;
    for (const image of [...map.tiles.values(), ...extra, ...(features.studioEvents && map.doors.some(d => d.target.startsWith("studio:")) ? [EASEL_IMAGE] : [])]) {
      const key = tileKey(image);
      if (this.textures.exists(key)) continue;
      if (image.kind === "frame") {
        this.load.spritesheet(key, image.url, { frameWidth: image.tileWidth, frameHeight: image.tileHeight });
      } else {
        this.load.image(key, image.url);
      }
      queued++;
    }
    if (queued === 0) return Promise.resolve();
    // A tileset/prop 404 rejects → the session's map-load failure path (notice, retry, record; KI-010).
    return startLoading(this.load, {
      complete: Phaser.Loader.Events.COMPLETE,
      fileError: Phaser.Loader.Events.FILE_LOAD_ERROR,
    });
  }

  private addTile(gid: number, x: number, y: number, depth: number, map: MapModel) {
    const image = map.tiles.get(gid);
    if (!image) return null;
    const object =
      image.kind === "frame"
        ? this.add.image(x, y, tileKey(image), image.frame)
        : this.add.image(x, y, tileKey(image));
    object.setOrigin(0, 0).setDepth(depth);
    this.mapObjects.push(object);
    return object;
  }

  /** Trim transparent texture margins once, then follow the image's rendered bounds on every update. */
  private visibleSpriteBounds(object: Phaser.GameObjects.Image) {
    const width = object.width;
    const height = object.height;
    let left = width, top = height, right = 0, bottom = 0;
    for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) {
      if (!this.textures.getPixelAlpha(x, y, object.texture.key, object.frame.name)) continue;
      left = Math.min(left, x); top = Math.min(top, y);
      right = Math.max(right, x + 1); bottom = Math.max(bottom, y + 1);
    }
    if (right <= left || bottom <= top) return () => object.getBounds();
    return () => {
      const bounds = object.getBounds();
      return { x: bounds.x + left / width * bounds.width, y: bounds.y + top / height * bounds.height,
        width: (right - left) / width * bounds.width, height: (bottom - top) / height * bounds.height };
    };
  }

  /** Compact screen-sized notification visual; attachment/visibility/lifecycle live in the reusable helper. */
  private makeNotificationBadge() {
    const halo = this.add.circle(0, 0, 12, hex(color.warm), 0.2);
    const badge = this.add.graphics();
    badge.fillStyle(hex(color.warm)).lineStyle(2, hex(color.bg));
    badge.fillRoundedRect(-8, -10, 16, 20, 3).strokeRoundedRect(-8, -10, 16, 20, 3);
    const glyph = this.add.text(0, 0, "!", {
      fontFamily: font.family.mono.join(", "), fontSize: font.size.base[0], fontStyle: "bold", color: color.bg,
      resolution: window.devicePixelRatio || 1,
    }).setOrigin(0.5);
    return this.add.container(0, 0, [halo, badge, glyph]);
  }

  private buildMap(map: MapModel, floor: WorldFloor) {
    map.layers.forEach((layer, index) => {
      const depth = index === 0 ? DEPTH.floor : DEPTH.walls;
      layer.gids.forEach((gid, i) => {
        if (gid === 0) return;
        this.addTile(gid, (i % layer.width) * map.tile, Math.floor(i / layer.width) * map.tile, depth, map);
      });
    });
    for (const p of easelPlacements(map, floor.number, features.studioEvents)) {
      const image = this.add.image(p.x, p.y, tileKey(EASEL_IMAGE)).setOrigin(0.5, 1).setDepth(DEPTH.sorted + p.y);
      this.mapObjects.push(image);
      this.easelObjects.push({ slot: p.slot, image });
    }
    const doors = doorSprites(map);
    for (const prop of map.props) {
      const object = this.addTile(prop.gid, prop.x, prop.y, propDepth(prop), map);
      object?.setDisplaySize(prop.width, prop.height);
      if (object && prop.name === "bulletin-board" && map.boards.length > 0) {
        this.boardDot = this.makeNotificationBadge();
        const bounds = this.visibleSpriteBounds(object);
        const visual = this.boardDot;
        this.boardBadge = attachNotificationBadge(object, {
          visual,
          bounds,
          visible: () => boardUnreadStore.getState().boardUnread,
          startPulse: pulse => this.tweens.add({ targets: visual, ...pulse, yoyo: true, repeat: -1, ease: "Sine.easeInOut" }),
        });
      }
      const door = doors.find((d) => d.prop === prop);
      if (door && object) {
        // Studio name plates (R7: art ships them blank); the text is set from the slots.
        const plate = door.plate
          ? this.makeText(10, { color: color.text.DEFAULT })
              .setOrigin(0.5, 0.5)
              .setPosition(door.plate.x + door.plate.width / 2, door.plate.y + door.plate.height / 2)
              .setDepth(DEPTH.wall + 0.5)
          : null;
        if (plate) this.mapObjects.push(plate);
        const plateFill = door.plate ? this.add.graphics().setPosition(door.plate.x, door.plate.y).setDepth(DEPTH.wall + 0.2) : null;
        if (plateFill) this.mapObjects.push(plateFill);
        this.doorObjects.set(door.slot, { plateFill, sprite: door, image: object, plate, name: "", spriteName: prop.name, photo: null });
      }
    }
    // Floor number on the floor template's sign plate (art ships it blank, R7).
    for (const plate of map.floorLabels) {
      const label = this.makeText(10, { color: color.text.DEFAULT })
        .setText(String(floor.number))
        .setOrigin(0.5, 0.5)
        .setPosition(plate.x + plate.width / 2, plate.y + plate.height / 2)
        .setDepth(DEPTH.wall + 0.5);
      this.mapObjects.push(label);
    }
    // Lamps' glow (additive, no light is baked into the art), then the night tint over the floor (M2a order).
    const night = this.add.graphics().setDepth(DEPTH.night);
    this.plateLighting = { night, regions: null };
    this.mapObjects.push(night);
    this.updatePlateLighting(map, []);
    for (const light of map.lights) {
      const glow = this.add
        .image(light.x, light.y, LIGHT_TEXTURE)
        .setDisplaySize(light.radius * 2, light.radius * 2)
        .setTint(light.rgb)
        .setAlpha(light.intensity)
        .setBlendMode(Phaser.BlendModes.ADD)
        .setDepth(DEPTH.light);
      clipLampLight(glow, () => this.plateLighting?.regions ?? null);
      this.mapObjects.push(glow);
    }
    // A soft shade along the frame, inside the map (the camera viewport clips everything to the map).
    const { widthPx: w, heightPx: h } = map;
    const edges = [
      this.add.image(0, 0, VIGNETTE_X_TEXTURE).setDisplaySize(VIGNETTE_PX, h),
      this.add.image(w - VIGNETTE_PX, 0, VIGNETTE_X_TEXTURE).setDisplaySize(VIGNETTE_PX, h).setFlipX(true),
      this.add.image(0, 0, VIGNETTE_Y_TEXTURE).setDisplaySize(w, VIGNETTE_PX),
      this.add.image(0, h - VIGNETTE_PX, VIGNETTE_Y_TEXTURE).setDisplaySize(w, VIGNETTE_PX).setFlipY(true),
    ];
    for (const edge of edges) {
      edge.setOrigin(0, 0).setAlpha(VIGNETTE_ALPHA).setDepth(DEPTH.vignette);
      this.mapObjects.push(edge);
    }
  }

  /** Full-width framing with vertical shell clearance; horizontal follow offset protects the local avatar. */
  setSafeInsets(insets: Insets) {
    this.options.safeInsets = insets;
    if (this.sys.isActive()) this.fitCamera();
  }

  private fitCamera() {
    const camera = this.cameras.main;
    const map = this.map;
    if (!map) return;
    const { zoom, viewport } = frameCamera(
      { viewW: this.scale.width, viewH: this.scale.height },
      { mapW: map.widthPx, mapH: map.heightPx },
      this.options.safeInsets,
    );
    camera.setViewport(viewport.x, viewport.y, viewport.width, viewport.height);
    camera.setZoom(zoom);
    // Allow horizontal panel avoidance beyond the normal map clamp. Vertical bounds stay unchanged.
    camera.setBounds(-map.widthPx, 0, map.widthPx * 3, map.heightPx);
    camera.setRoundPixels(true);
    if (zoom !== this.zoom) {
      this.zoom = zoom;
      for (const avatar of this.avatars.values()) {
        for (const text of [avatar.label, avatar.away, avatar.bubble, avatar.emote]) text.setScale(1 / zoom);
      }
      this.prompt?.setScale(1 / zoom);
      for (const object of this.mapObjects) if (object instanceof Phaser.GameObjects.Text) object.setScale(1 / zoom);
      for (const door of this.doorObjects.values()) this.writePlate(door);
    }
  }

  private lookKeyOf(manifest: AvatarManifest, person: WorldPerson) {
    return `avatar:${appearanceKey(manifest, person.appearance)}`;
  }

  /** Composites a look once (shared by everyone wearing it) and registers its 4×5 frames. */
  private ensureLook(manifest: AvatarManifest, look: Partial<Record<string, string>>): Promise<void> {
    const key = `avatar:${appearanceKey(manifest, look)}`;
    const existing = this.lookTextures.get(key);
    if (existing) return existing;
    const promise = composeAvatarSheet(manifest, look, {
      createCanvas: (w, h) => Object.assign(document.createElement("canvas"), { width: w, height: h }),
      loadImage: loadBrowserImage,
    }).then((canvas) => {
      if (!this.sys.isActive() || this.textures.exists(key)) return;
      const texture = this.textures.addCanvas(key, canvas);
      if (!texture) return;
      for (const direction of manifest.directions) {
        for (const frame of manifest.frameNames) {
          const r = manifest.frame(direction, frame);
          texture.add(`${direction}-${frame}`, 0, r.x, r.y, r.w, r.h);
        }
      }
    });
    promise.catch(() => this.lookTextures.delete(key));
    this.lookTextures.set(key, promise);
    return promise;
  }

  /** A text sized in screen pixels (`fontSize` px whatever the zoom), in the pixel font unless `glyphs` says. */
  private makeText(fontSize: number, style: Phaser.Types.GameObjects.Text.TextStyle = {}, glyphs = this.pixelGlyphs) {
    return this.add.existing(new GlyphText(this, {
      fontFamily: `${PIXEL_TAG_FAMILY}, Pretendard Variable, sans-serif`,
      fontSize: `${fontSize}px`,
      color: color.text.DEFAULT,
      resolution: window.devicePixelRatio || 1,
      ...style,
    }, glyphs))
      .setOrigin(0.5, 1)
      .setScale(1 / this.zoom);
  }

  /**
   * Canvas text never redraws by itself: once faces that `font`'s texts asked for arrive, redraw those texts and
   * re-fit the measured ones (plates, door intro). Missed while the scene is inactive: `update` flushes it.
   */
  private canvasGlyphs(font: string): CanvasGlyphs {
    const texts = new Set<Phaser.GameObjects.Text>();
    const glyphs = createCanvasGlyphs(document.fonts, font, () => {
      if (!this.sys.isActive()) return false;
      for (const text of texts) text.updateText();
      this.appliedSlots = null;
      if (this.intro) this.intro.layoutKey = "";
      return true;
    });
    return { texts, request: text => glyphs.request(text), flush: () => glyphs.flush() };
  }

  private createAvatar(userId: string): AvatarObjects {
    const shadow = this.add.ellipse(0, 0, 18, 6, 0x000000, 0.35).setDepth(DEPTH.shadow);
    const ring = this.add.ellipse(0, 0, 24, 10).setStrokeStyle(1.5, hex(color.live)).setVisible(false);
    const sprite = this.add.image(0, 0, "__MISSING").setVisible(false);
    const label = this.makeText(10, { stroke: color.bg, strokeThickness: 3 });
    const away = this.makeText(10, { color: color.text.muted, stroke: color.bg, strokeThickness: 3 }).setVisible(false);
    const bubble = this.makeText(12, {
      fontFamily: "Pretendard Variable, sans-serif",
      backgroundColor: color.surface.raised,
      padding: { x: 6, y: 3 },
      wordWrap: { width: 180, useAdvancedWrap: true },
      align: "center",
    }, this.bubbleGlyphs).setVisible(false);
    const emote = this.makeText(20).setVisible(false);
    let phase = 0;
    for (const ch of userId) phase = (phase * 31 + ch.charCodeAt(0)) % 997;
    return { sprite, shadow, ring, label, away, bubble, bubbleId: 0, emote, emoteId: 0, phase };
  }

  private destroyAvatar(a: AvatarObjects) {
    for (const object of [a.sprite, a.shadow, a.ring, a.label, a.away, a.bubble, a.emote]) object.destroy();
  }

  override update(time: number, delta: number) {
    this.frameTimes.push(delta);
    if (this.frameTimes.length > 600) this.frameTimes.shift();
    const started = performance.now();
    this.pixelGlyphs.flush();
    this.bubbleGlyphs.flush();
    this.updateScene(time, delta);
    this.workTimes.push(performance.now() - started);
    if (this.workTimes.length > 600) this.workTimes.shift();
  }

  private updateScene(time: number, delta: number) {
    const session = this.session;
    if (!session) return;
    session.frame(delta);
    const controller = session.controller();
    const manifest = session.manifest();
    const map = this.map;
    if (!controller || !map || controller.map !== map) return;

    this.boardBadge?.update(this.zoom, this.motion.matches);
    const feedback = this.interactionFeedback();
    const anchor = feedback?.anchor ?? controller.prompt();
    if (anchor && this.prompt) {
      const kind = controller.hint()?.kind;
      const text = feedback ? t(worldNoticeKey(feedback.code)) : kind === "seat" ? (this.options.seatPrompt ?? this.options.openPrompt)
        : kind === "stand" ? (this.options.standPrompt ?? this.options.openPrompt)
        : (kind === "board" || kind === "easel") ? (this.options.boardPrompt ?? this.options.openPrompt)
        : kind === "computer" ? (this.options.computerPrompt ?? this.options.openPrompt) : this.options.openPrompt;
      if (this.prompt.text !== text) {
        this.prompt.setText(text);
        const { metrics, padding } = promptTextStyle(this.prompt.context.measureText(text));
        this.prompt.setStyle({ metrics }).setPadding(padding);
      }
      this.prompt.setVisible(true);
    } else this.prompt?.setVisible(false);

    const state = this.options.world.store.getState();
    this.updateNeons(state, map);
    if (this.doorObjects.size > 0 && state.slots !== this.appliedSlots) this.applySlots(state.slots, map);
    for (const [userId, avatar] of this.avatars) {
      if (!(userId in state.people)) {
        this.destroyAvatar(avatar);
        this.avatars.delete(userId);
      }
    }
    for (const person of Object.values(state.people)) {
      const isSelf = person.userId === state.selfUserId;
      const view = isSelf ? controller.selfView() : controller.remoteView(person.userId);
      let avatar = this.avatars.get(person.userId);
      if (!avatar) {
        avatar = this.createAvatar(person.userId);
        this.avatars.set(person.userId, avatar);
      }
      if (!view || !manifest) {
        avatar.sprite.setVisible(false);
        avatar.ring.setVisible(false);
        continue;
      }
      if (isSelf) {
        this.follow.x = view.x;
        this.follow.y = view.y;
        const frame = frameCamera({ viewW: this.scale.width, viewH: this.scale.height }, { mapW: map.widthPx, mapH: map.heightPx }, this.options.safeInsets);
        this.cameras.main.setFollowOffset(horizontalFollowOffset(frame, map.widthPx, view.x, this.scale.width - (this.options.safeInsets?.right ?? 0)), 0);
      }
      const connected = state.status === "joined" || state.status === "joining" || state.status === "resyncing";
      const away = person.away && !(isSelf && connected && document.visibilityState === "visible");
      const seat = view.seatId ? map.seats.find((s) => s.id === view.seatId) : undefined;
      // The seat owns the pose direction for self and remote sitters alike.
      const direction = seat ? seat.facing : DIRECTIONS[view.facing];
      const frame: AvatarFrameName = seat
        ? "sit"
        : view.moving
          ? (manifest.walkCycle[Math.floor((time + avatar.phase) / WALK_FRAME_MS) % manifest.walkCycle.length] ?? "walk0")
          : "walk0";
      const lookKey = this.lookKeyOf(manifest, person);
      void this.ensureLook(manifest, person.appearance).catch(() => undefined);
      const fallback = `avatar:${appearanceKey(manifest, manifest.default)}`;
      const textureKey = this.textures.exists(lookKey) ? lookKey : this.textures.exists(fallback) ? fallback : null;
      const x = Math.round(view.x);
      const y = Math.round(view.y);
      const anchor = manifest.anchor(direction, frame);
      const depth = seat ? seatedDepth(map, seat) : avatarDepth(view.y);
      if (textureKey) {
        avatar.sprite
          .setTexture(textureKey, `${direction}-${frame}`)
          .setOrigin(anchor.feet.x / manifest.frameWidth, anchor.feet.y / manifest.frameHeight)
          .setPosition(x, y)
          .setDepth(depth)
          .setAlpha(away ? presenceOpacity.away : presenceOpacity.active)
          .setVisible(true);
      } else {
        avatar.sprite.setVisible(false);
      }
      avatar.shadow.setPosition(x, y - 1).setVisible(!seat).setDepth(depth - 0.01);
      // Above the night tint like the name tag (a dimmed ring would not read as `live`), under the tag itself.
      const ring = this.rings?.ring(person.userId) ?? null;
      if (ring) avatar.ring.setPosition(x, y - 1).setScale(ring.scale).setAlpha(ring.alpha).setDepth(labelDepth(y) - 0.1).setVisible(true);
      else avatar.ring.setVisible(false);

      // Name tag (name only, no #tag), then the bubble and the emote above the head.
      let top = y - (anchor.feet.y - anchor.head.y) - 4;
      // Reserve a second line under the name while keeping labels above the head and night tint.
      avatar.away.setText(t("world.people.away"));
      const tag = layoutNameTag(y, top, away, avatar.away.displayHeight);
      avatar.away.setPosition(x, tag.awayY ?? top).setDepth(tag.depth).setVisible(tag.awayY !== null);
      top = tag.nameY;
      avatar.label.setText(person.name).setPosition(x, top).setDepth(tag.depth);
      top -= avatar.label.displayHeight + 1;
      const bubble = state.bubbles[person.userId];
      if (bubble) {
        if (avatar.bubbleId !== bubble.id) {
          avatar.bubbleId = bubble.id;
          avatar.bubble.setText(bubble.text);
        }
        avatar.bubble.setPosition(x, top).setDepth(labelDepth(y) + 0.1).setVisible(true);
        top -= avatar.bubble.displayHeight + 1;
      } else {
        avatar.bubble.setVisible(false);
      }
      const emote = state.emotes[person.userId];
      if (emote) {
        if (avatar.emoteId !== emote.id) {
          avatar.emoteId = emote.id;
          avatar.emote.setText(emoteEmoji(emote.kind));
        }
        avatar.emote.setPosition(x, top).setDepth(labelDepth(y) + 0.2).setVisible(true);
      } else {
        avatar.emote.setVisible(false);
      }
    }
    // Names have now moved to their current rendered positions; never use last frame's bounds.
    this.updateDoorIntro();
    this.positionPrompt();
  }

  /** Emissive pixel signs, sized in map pixels above their door props. */
  private updateNeons(state: WorldState, map: MapModel) {
    const signs = features.studioNeon && !state.studio ? neonLayout(map, state.slots, state.neons) : [];
    const ids = signs.map(sign => sign.studioId);
    this.neonFlicker ??= createNeonFlicker({ now: this.options.world.now, random: this.options.random ?? Math.random });
    this.neonFlicker.retain(ids);
    for (const [id, text] of this.neonObjects) {
      if (!ids.includes(id)) { text.destroy(); this.neonObjects.delete(id); }
    }
    for (const sign of signs) {
      let text = this.neonObjects.get(sign.studioId);
      if (!text) {
        text = this.makeText(10, { color: color.neon, padding: { x: 6, y: 6 },
          shadow: { offsetX: 0, offsetY: 0, color: color.neon, blur: 6, fill: true, stroke: false } })
          .setOrigin(0.5, 1).setDepth(DEPTH.night + 0.5);
        this.neonObjects.set(sign.studioId, text);
      }
      if (text.text !== sign.text) text.setText(sign.text);
      // Font metrics are screen-independent: size the glyphs to the mockup's door-local sign area.
      const scaleY = sign.height / 10;
      const scaleX = sign.width * (sign.text === "LIVE" ? 0.7 : 1) / Math.max(1, text.width - 12);
      text.setScale(scaleX, scaleY).setPosition(sign.x, sign.y + 6 * scaleY)
        .setAlpha(this.neonFlicker.alpha(sign.studioId, this.motion.matches));
    }
  }

  /** Door sprite by slot state + plate colour, and the studio name on its plate (M4, Ruling R3). */
  private applySlots(slots: WorldState["slots"], map: MapModel) {
    this.appliedSlots = slots;
    const cutouts: Rect[] = [];
    for (const door of this.doorObjects.values()) {
      const slot = slots[door.sprite.slot];
      const state = slot?.state ?? StudioSlotState.EMPTY;
      const presentation = doorPresentation(door.sprite.slot, state, slot?.plateColor);
      const name = presentation.sprite;
      const gid = door.sprite.gidOf(state, slot?.plateColor);
      const image = gid === null ? undefined : map.tileImages.get(gid);
      const key = image ? tileKey(image) : null;
      if (image?.kind === "image" && key && this.textures.exists(key)) {
        door.image.setTexture(key).setDisplaySize(door.sprite.prop.width, door.sprite.prop.height).setDepth(presentation.depth);
        door.spriteName = name;
      } else if (!this.missingSprites.has(name)) {
        // The door keeps its previous sprite; say so instead of showing a wrong state silently.
        this.missingSprites.add(name);
        recordClientEvent("world_door_sprite_missing", { name, mapId: map.id, reason: gid === null ? "no-tile" : "no-texture" });
      }
      const filled = state === StudioSlotState.OCCUPIED || state === StudioSlotState.LOCKED;
      door.name = filled ? slot?.name ?? "" : "";
      door.plateFill?.clear();
      const rect = door.sprite.plate;
      if (door.plateFill && rect && presentation.plateFill !== null) {
        // Match the sprite's one-pixel chamfer without painting over its frame.
        cutouts.push(...plateLightCutouts(rect));
        const { width: w, height: h } = rect;
        door.plateFill.fillStyle(presentation.plateFill).fillPoints([
          { x: 1, y: 0 }, { x: w - 1, y: 0 }, { x: w, y: 1 }, { x: w, y: h - 1 },
          { x: w - 1, y: h }, { x: 1, y: h }, { x: 0, y: h - 1 }, { x: 0, y: 1 },
        ], true);
      }
      door.plate?.setColor(presentation.textColor).setDepth(presentation.depth + 0.5);
      this.photos.set(door.sprite.slot, slot?.studioId ?? "", presentation.showPhoto ? slot?.photoVersion ?? 0 : 0);
      this.writePlate(door);
    }
    this.updatePlateLighting(map, cutouts);
  }

  private updatePlateLighting(map: MapModel, cutouts: Rect[]) {
    const lighting = this.plateLighting;
    if (!lighting) return;
    lighting.regions = cutouts.length ? litMapRegions(map.widthPx, map.heightPx, cutouts) : null;
    paintNight(lighting.night, map.widthPx, map.heightPx, lighting.regions);
  }

  /** The name, cut with "…" to the plate's width at the current zoom (text is sized in screen pixels). */
  private writePlate(door: DoorObjects) {
    const plate = door.plate;
    const rect = door.sprite.plate;
    if (!plate || !rect) return;
    const measure = (text: string) => {
      plate.setText(text);
      return plate.width;
    };
    plate.setText(fitText(door.name, rect.width * this.zoom, measure));
  }

  /** Fetch ourselves: Phaser's loader logs image failures; a missing photo is an ordinary blank window. */
  private async loadDoorPhoto(key: string, url: string, signal: AbortSignal): Promise<boolean> {
    let objectUrl: string | null = null;
    try {
      const response = await fetch(url, { credentials: "same-origin", signal });
      if (!response.ok) return false;
      objectUrl = URL.createObjectURL(await response.blob());
      const image = new Image();
      image.src = objectUrl;
      await image.decode();
      if (signal.aborted || !this.sys.isActive()) return false;
      const texture = this.textures.addImage(key, image);
      texture?.setFilter(isLegacyDoorPhoto(image)
        ? Phaser.Textures.FilterMode.NEAREST : Phaser.Textures.FilterMode.LINEAR);
      return !!texture;
    } catch { return false; }
    finally { if (objectUrl) URL.revokeObjectURL(objectUrl); }
  }

  private showDoorPhoto(slotNumber: number, key: string | null) {
    const door = this.doorObjects.get(slotNumber);
    if (!door) return;
    door.photo?.destroy();
    door.photo = null;
    const slot = this.options.world.store.getState().slots[slotNumber];
    const rect = slot ? door.sprite.photoRect(slot.state, slot.plateColor) : null;
    if (!key || !rect) return;
    const prop = door.sprite.prop;
    door.photo = this.add.image(prop.x + rect.x, prop.y + rect.y, key).setOrigin(0)
      .setDisplaySize(rect.width, rect.height).setDepth(door.image.depth + 0.1);
  }

  private destroyIntro() {
    if (!this.intro) return;
    this.intro.background.destroy(); this.intro.text.destroy(); this.intro.report.destroy();
    this.intro.button.remove(); this.intro.description.remove(); this.intro.disclosure.destroy(); this.intro = null;
  }

  private updateDoorIntro() {
    if (features.studioEvents) { this.destroyIntro(); return; }
    const hint = this.session?.controller()?.hint() ?? null;
    const slotNumber = hint?.kind === "door" ? Number(hint.target.split(":")[1]) : 0;
    const data = visibleDoorIntro(hint, this.options.world.store.getState().slots[slotNumber]);
    const door = this.doorObjects.get(slotNumber);
    if (!data || !door) { this.destroyIntro(); return; }
    if (!this.intro) {
      const button = document.createElement("button");
      button.type = "button";
      button.dataset.doorPhotoReport = "";
      // Canvas owns the visible pixel text; the native control supplies keyboard and screen-reader access.
      Object.assign(button.style, { position: "absolute", opacity: "0", width: "44px", height: "44px" });
      const description = document.createElement("p");
      description.className = "sr-only";
      description.id = "loft-door-intro";
      button.setAttribute("aria-describedby", description.id);
      this.options.parent.append(button, description);
      button.addEventListener("click", event => {
        event.stopPropagation();
        const current = this.intro?.data;
        if (current && current.photoVersion > 0) this.options.onReportDoorPhoto?.(current.studioId, current.photoVersion);
      });
      this.intro = { background: this.add.graphics().setDepth(DEPTH.prompt - 1),
        text: this.makeText(10).setOrigin(0, 0.5).setDepth(DEPTH.prompt),
        report: this.makeText(10, { color: color.text.muted }).setOrigin(0.5).setDepth(DEPTH.prompt),
        button, description, disclosure: createDoorIntroDisclosure(this.options.parent), fullRect: null, data, slot: slotNumber, layoutKey: "", width: 0, height: 0, x: 0, y: 0 };
    }
    const pill = this.intro;
    pill.data = data; pill.slot = slotNumber;
    const hasPhoto = data.photoVersion > 0;
    const camera = this.cameras.main;
    const maxText = Math.max(0, Math.min(this.scale.width <= 767 ? 250 : 280, camera.width - 32 - 16 - (hasPhoto ? 52 : 0)));
    const reportLabel = t("world.map.reportDoorPhoto");
    const readLabel = t("world.map.readDoorIntro");
    const layoutKey = JSON.stringify([data.intro, hasPhoto, this.zoom, maxText, reportLabel, readLabel]);
    if (pill.layoutKey !== layoutKey) {
      pill.layoutKey = layoutKey;
      pill.description.textContent = data.intro;
      pill.disclosure.update(data.intro, readLabel);
      pill.button.setAttribute("aria-label", reportLabel);
      pill.button.title = data.intro;
      pill.button.hidden = !hasPhoto;
      pill.report.setText(reportLabel).setVisible(hasPhoto).setScale(1 / this.zoom);
      pill.text.setScale(1 / this.zoom);
      pill.text.setText(fitText(data.intro, maxText, text => { pill.text.setText(text); return pill.text.width; }));
      pill.width = 16 + (data.intro ? Math.max(44, pill.text.width) : 0) + (hasPhoto ? (data.intro ? 8 : 0) + 44 : 0);
      pill.height = hasPhoto ? 54 : 25;
    }
    const point = layoutDoorIntro({ x: door.sprite.prop.x + door.sprite.prop.width / 2, y: door.sprite.prop.y }, pill, camera.worldView, this.zoom, this.overlayBlockers());
    pill.x = point.x; pill.y = point.y;
    const { x, y } = point;
    pill.background.clear().fillStyle(hex(color.surface.raised)).lineStyle(1 / this.zoom, hex((document.activeElement === pill.button || document.activeElement === pill.disclosure.button) ? color.primary.DEFAULT : color.border.DEFAULT));
    pill.background.fillRect(x, y, pill.width / this.zoom, pill.height / this.zoom).strokeRect(x, y, pill.width / this.zoom, pill.height / this.zoom);
    pill.text.setPosition(x + 8 / this.zoom, y + pill.height / 2 / this.zoom);
    const buttonX = x + (pill.width - 52) / this.zoom;
    pill.report.setPosition(buttonX + 22 / this.zoom, y + pill.height / 2 / this.zoom);
    if (hasPhoto && data.intro) pill.background.lineStyle(1 / this.zoom, hex(color.text.muted)).lineBetween(buttonX, y + 5 / this.zoom, buttonX, y + (pill.height - 5) / this.zoom);
    const canvas = this.game.canvas.getBoundingClientRect();
    const parent = this.options.parent.getBoundingClientRect();
    Object.assign(pill.button.style, { left: `${canvas.left - parent.left + camera.x + (buttonX - camera.worldView.x) * this.zoom}px`,
      top: `${canvas.top - parent.top + camera.y + (y - camera.worldView.y) * this.zoom + 5}px` });
    const localPoint = (px: number, py: number) => ({
      left: `${canvas.left - parent.left + camera.x + (px - camera.worldView.x) * this.zoom}px`,
      top: `${canvas.top - parent.top + camera.y + (py - camera.worldView.y) * this.zoom}px`,
    });
    Object.assign(pill.disclosure.button.style, localPoint(x + 8 / this.zoom, y + (pill.height - 44) / 2 / this.zoom),
      { width: `${Math.max(0, pill.width - (hasPhoto ? 68 : 16))}px` });
    pill.fullRect = null;
    if (!pill.disclosure.detail.hidden) {
      const detail = pill.disclosure.detail;
      detail.style.width = `${Math.min(320, camera.width - 32)}px`;
      const size = { width: detail.offsetWidth, height: detail.offsetHeight };
      const position = layoutDoorIntro({ x: x + pill.width / 2 / this.zoom, y }, size, camera.worldView, this.zoom,
        [...this.overlayBlockers(), { x, y, width: pill.width / this.zoom, height: pill.height / this.zoom }]);
      Object.assign(detail.style, localPoint(position.x, position.y));
      pill.fullRect = { ...position, width: size.width / this.zoom, height: size.height / this.zoom };
    }
  }

  private interactionFeedback() {
    const notice = this.options.world.store.getState().notice;
    return notice?.anchor && (notice.expiresAt ?? 0) > this.options.world.now() ? notice : null;
  }

  private overlayBlockers() {
    const camera = this.cameras.main;
    const canvas = this.game.canvas.getBoundingClientRect();
    return canvas ? [...document.querySelectorAll<HTMLElement>("[data-shell-notices], [data-shell-controls], [data-shell-hud], [data-shell-location], [data-shell-summary], [data-shell-panel]:not([inert])")].map(element => {
      const rect = element.getBoundingClientRect();
      return {
        x: camera.worldView.x + (rect.left - canvas.left - camera.x) / camera.zoom,
        y: camera.worldView.y + (rect.top - canvas.top - camera.y) / camera.zoom,
        width: rect.width / camera.zoom,
        height: rect.height / camera.zoom,
      };
    }) : [];
  }

  /** Camera follow runs during pre-render, after update: clamp again using its final viewport. */
  private positionPrompt() {
    const anchor = this.interactionFeedback()?.anchor ?? this.session?.controller()?.prompt();
    if (!anchor || !this.prompt?.visible) return;
    const camera = this.cameras.main;
    const blockers = this.overlayBlockers();
    if (this.interactionFeedback()) {
      // Text getBounds() includes inverse zoom scale and is already in map coordinates.
      // Keep the remembered object anchor, moving only the pill around current names.
      for (const avatar of this.avatars.values()) {
        if (avatar.label.visible) blockers.push(avatar.label.getBounds());
      }
    }
    if (this.intro?.fullRect) blockers.push(this.intro.fullRect);
    if (this.intro?.data) blockers.push({ x: this.intro.x, y: this.intro.y, width: this.intro.width / this.zoom, height: this.intro.height / this.zoom });
    const position = blockers.length ? avoidPromptOverlays(anchor, this.prompt, camera.worldView, camera.zoom, blockers) : layoutPrompt(anchor, this.prompt, camera.worldView, camera.zoom);
    this.prompt.setPosition(position.x, position.y);
  }

  /** Actual transformed text bounds, in canvas pixels, for hermetic render checks. */
  private textBounds(text: Phaser.GameObjects.Text): ScreenBounds {
    const bounds = text.getBounds();
    const camera = this.cameras.main;
    return {
      x: camera.x + (bounds.x - camera.worldView.x) * camera.zoom,
      y: camera.y + (bounds.y - camera.worldView.y) * camera.zoom,
      width: bounds.width * camera.zoom, height: bounds.height * camera.zoom,
    };
  }

  inspect(): MapView {
    const map = this.map;
    return {
      mapId: map?.id ?? null,
      boardUnreadDot: this.boardDot?.visible ?? false,
      boardPromptDot: false,
      boardMarker: this.boardDot ? { alpha: this.boardDot.alpha, pulsing: this.boardBadge?.isPulsing() ?? false, x: this.boardDot.x, y: this.boardDot.y } : null,
      camera: map
        ? {
            zoom: this.cameras.main.zoom,
            scrollX: this.cameras.main.scrollX,
            scrollY: this.cameras.main.scrollY,
            viewport: {
              x: this.cameras.main.x,
              y: this.cameras.main.y,
              width: this.cameras.main.width,
              height: this.cameras.main.height,
            },
          }
        : null,
      prompt: this.prompt?.visible ? {
        x: this.prompt.x, y: this.prompt.y, text: this.prompt.text,
        bounds: this.textBounds(this.prompt),
      } : null,
      avatars: [...this.avatars].map(([userId, a]) => ({
        userId,
        frame: String(a.sprite.frame.name),
        name: a.label.text,
        awayLabel: a.away.visible ? a.away.text : null,
        alpha: a.sprite.alpha,
        x: a.sprite.x,
        y: a.sprite.y,
        bubble: a.bubble.visible ? a.bubble.text : null,
        emote: a.emote.visible ? a.emote.text : null,
        speaking: a.ring.visible,
        labelBounds: this.textBounds(a.label),
        bubbleBounds: a.bubble.visible ? this.textBounds(a.bubble) : null,
        emoteBounds: a.emote.visible ? this.textBounds(a.emote) : null,
      })),
      elevators: map ? map.elevators.map((r) => ({ ...r })) : [],
      neons: [...this.neonObjects].map(([studioId, text]) => ({ studioId, text: text.text, alpha: text.alpha, x: text.x, y: text.y, bounds: this.textBounds(text), color: color.neon })),
      easels: this.easelObjects.map(({ slot, image }) => ({ slot, x: image.x, y: image.y, depth: image.depth })),
      doors: map ? map.doors.map((d) => ({ target: d.target, slot: d.slot, ...d.rect })) : [],
      doorIntro: this.intro?.data ? { ...this.intro.data, text: this.intro.text.text, fullText: this.intro.data.intro,
        bounds: { x: this.cameras.main.x + (this.intro.x - this.cameras.main.worldView.x) * this.zoom,
          y: this.cameras.main.y + (this.intro.y - this.cameras.main.worldView.y) * this.zoom,
          width: this.intro.width, height: this.intro.height } } : null,
      slots: [...this.doorObjects.values()].map((d) => ({
        slot: d.sprite.slot,
        sprite: d.spriteName,
        nameplate: d.plate?.text ?? "",
        depths: { image: d.image.depth, plate: d.plate?.depth ?? null, photo: d.photo?.depth ?? null, fill: d.plateFill?.depth ?? null },
        photoKey: d.photo?.texture.key ?? null,
        photoFilter: d.photo ? (d.photo.texture.source[0]?.scaleMode === Phaser.Textures.FilterMode.NEAREST ? "nearest" : "linear") : null,
        photoRect: d.photo ? { x: d.photo.x, y: d.photo.y, width: d.photo.displayWidth, height: d.photo.displayHeight } : null,
      })),
    };
  }

  setWindowPrompts(board: string, computer: string) {
    this.options.boardPrompt = board;
    this.options.computerPrompt = computer;
  }

  setOpenPrompt(text: string, seat?: string, stand?: string) {
    this.options.openPrompt = text;
    this.options.seatPrompt = seat;
    this.options.standPrompt = stand;
  }

  toClient(point: { x: number; y: number }) {
    if (!this.map) return null;
    const camera = this.cameras.main;
    const bounds = this.game.canvas.getBoundingClientRect();
    return {
      x: bounds.left + camera.x + (point.x - camera.worldView.x) * camera.zoom,
      y: bounds.top + camera.y + (point.y - camera.worldView.y) * camera.zoom,
    };
  }

  stats(): MapStats {
    const sorted = (list: number[]) => [...list].sort((a, b) => a - b);
    const mean = (list: number[]) => list.reduce((sum, t) => sum + t, 0) / Math.max(list.length, 1);
    const p95 = (list: number[]) => list[Math.floor(list.length * 0.95)] ?? 0;
    const times = sorted(this.frameTimes);
    const work = sorted(this.workTimes);
    const avg = mean(times);
    return {
      frames: times.length,
      avgMs: avg,
      p95Ms: p95(times),
      maxMs: times.at(-1) ?? 0,
      fps: avg > 0 ? 1000 / avg : 0,
      workAvgMs: mean(work),
      workP95Ms: p95(work),
      avatars: this.avatars.size,
    };
  }
}

export function startMapEngine(options: MapEngineOptions): MapEngine {
  const scene = new WorldScene(options);
  const game = new Phaser.Game({
    type: Phaser.AUTO,
    parent: options.parent,
    backgroundColor: color.bg,
    pixelArt: true,
    roundPixels: true,
    banner: false,
    audio: { noAudio: true },
    input: { keyboard: false },
    fps: { target: 60 },
    scale: { mode: Phaser.Scale.RESIZE, width: "100%", height: "100%" },
    scene,
  });
  return {
    setSafeInsets: (insets) => scene.setSafeInsets(insets),
    interact: () => scene.interact(),
    retry: () => scene.retry(),
    stats: () => scene.stats(),
    inspect: () => scene.inspect(),
    toClient: (point) => scene.toClient(point),
    setWindowPrompts: (board, computer) => scene.setWindowPrompts(board, computer),
    setOpenPrompt: (text, seat, stand) => scene.setOpenPrompt(text, seat, stand),
    destroy: () => {
      scene.dispose();
      game.destroy(true);
    },
  };
}
