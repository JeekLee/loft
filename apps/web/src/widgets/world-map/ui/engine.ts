import { Facing } from "@loft/protocol";
import Phaser from "phaser";

import {
  appearanceKey,
  type AvatarDirection,
  type AvatarFrameName,
  type AvatarManifest,
  composeAvatarSheet,
  loadAvatarManifest,
  loadBrowserImage,
} from "@/entities/avatar";
import { emoteEmoji, type World, type WorldPerson } from "@/entities/world";
import { color } from "@/shared/ui/tokens";

import { avatarDepth, DEPTH, labelDepth, propDepth, seatedDepth } from "../model/depth";
import type { Interaction } from "../model/interaction";
import { createKeyboard } from "../model/keyboard";
import { createMapController, type MapController } from "../model/map-controller";
import type { MapModel, TileImage } from "../model/map-format";
import { loadMap } from "../model/map-source";

/**
 * The Phaser side of the world map (the only module that imports Phaser, lazily loaded as its own chunk).
 * It draws what `MapController` and the world store say; all behaviour lives in `../model` (tested without
 * Phaser). Positions, bubbles and emotes are read from the store every frame, never through React.
 */

export type MapEngineOptions = {
  parent: HTMLElement;
  world: World;
  onDoor: (target: string) => void;
  onHint: (hint: Interaction | null) => void;
};

export type MapEngine = {
  /** Same as the E key (the on-map hint button). */
  interact(): void;
  /** Rolling frame-time numbers (dev/e2e: `window.__LOFT_E2E__.mapStats()`). */
  stats(): MapStats;
  destroy(): void;
};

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
const LIGHT_TEXTURE = "loft:light";
const NIGHT_ALPHA = 0.42;
const hex = (value: string) => Number.parseInt(value.replace("#", ""), 16);

type AvatarObjects = {
  sprite: Phaser.GameObjects.Image;
  shadow: Phaser.GameObjects.Ellipse;
  label: Phaser.GameObjects.Text;
  bubble: Phaser.GameObjects.Text;
  bubbleId: number;
  emote: Phaser.GameObjects.Text;
  emoteId: number;
  phase: number;
};

const tileKey = (image: TileImage) => `tile:${image.url}`;

class WorldScene extends Phaser.Scene {
  private readonly options: MapEngineOptions;
  private manifest: AvatarManifest | null = null;
  private map: MapModel | null = null;
  private controller: MapController | null = null;
  private loadingMapId: string | null = null;
  private mapObjects: Phaser.GameObjects.GameObject[] = [];
  private readonly avatars = new Map<string, AvatarObjects>();
  private readonly lookTextures = new Map<string, Promise<void>>();
  private readonly follow = { x: 0, y: 0 };
  private keyboard: ReturnType<typeof createKeyboard> | null = null;
  private unsubscribe: (() => void) | null = null;
  private lastHint = "";
  /** Camera zoom: texts are sized in screen pixels (scale 1 / zoom), so tags stay 10 px at any zoom. */
  private zoom = 1;
  readonly frameTimes: number[] = [];
  readonly workTimes: number[] = [];

  constructor(options: MapEngineOptions) {
    super("world");
    this.options = options;
  }

  create() {
    this.makeLightTexture();
    this.keyboard = createKeyboard(window, { onInteract: () => this.controller?.interact() });
    this.input.on("pointerup", (pointer: Phaser.Input.Pointer) => {
      if (!this.controller || pointer.getDistance() > 8) return;
      const p = this.cameras.main.getWorldPoint(pointer.x, pointer.y);
      this.controller.clickAt({ x: p.x, y: p.y });
    });
    this.scale.on("resize", () => this.fitCamera());
    const store = this.options.world.store;
    this.unsubscribe = store.subscribe((state, previous) => {
      if (state.floor?.mapId !== previous.floor?.mapId) void this.showMap(state.floor?.mapId ?? null);
    });
    void loadAvatarManifest().then((manifest) => {
      this.manifest = manifest;
      void this.ensureLook(manifest.default);
    });
    void this.showMap(store.getState().floor?.mapId ?? null);
    this.events.once(Phaser.Scenes.Events.SHUTDOWN, () => this.teardown());
  }

  interact() {
    this.controller?.interact();
  }

  private teardown() {
    this.unsubscribe?.();
    this.keyboard?.dispose();
    this.controller?.dispose();
    this.controller = null;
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

  private async showMap(mapId: string | null) {
    this.loadingMapId = mapId;
    this.clearMap();
    if (mapId === null) return;
    const map = await loadMap(mapId);
    await this.loadTileTextures(map);
    if (this.loadingMapId !== mapId || !this.sys.isActive()) return;
    this.map = map;
    this.buildMap(map);
    this.controller = createMapController({
      world: this.options.world,
      map,
      now: () => this.options.world.now(),
      onDoor: (target) => this.options.onDoor(target),
    });
    const self = this.controller.selfView();
    this.follow.x = self.x;
    this.follow.y = self.y;
    this.fitCamera();
    this.cameras.main.startFollow(this.follow, true, 0.2, 0.2);
  }

  private clearMap() {
    this.controller?.dispose();
    this.controller = null;
    this.map = null;
    for (const object of this.mapObjects) object.destroy();
    this.mapObjects = [];
    for (const avatar of this.avatars.values()) this.destroyAvatar(avatar);
    this.avatars.clear();
    this.setHint(null);
  }

  private loadTileTextures(map: MapModel): Promise<void> {
    let queued = 0;
    for (const image of map.tiles.values()) {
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
    return new Promise((resolve) => {
      this.load.once(Phaser.Loader.Events.COMPLETE, () => resolve());
      this.load.start();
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

  private buildMap(map: MapModel) {
    map.layers.forEach((layer, index) => {
      const depth = index === 0 ? DEPTH.floor : DEPTH.walls;
      layer.gids.forEach((gid, i) => {
        if (gid === 0) return;
        this.addTile(gid, (i % layer.width) * map.tile, Math.floor(i / layer.width) * map.tile, depth, map);
      });
    });
    for (const prop of map.props) {
      const object = this.addTile(prop.gid, prop.x, prop.y, propDepth(prop), map);
      object?.setDisplaySize(prop.width, prop.height);
    }
    // Floor number on the floor template's sign plate (art ships it blank, R7).
    const floor = this.options.world.store.getState().floor;
    for (const plate of map.floorLabels) {
      if (!floor) break;
      const label = this.makeText(10, { color: color.text.DEFAULT })
        .setText(String(floor.number))
        .setOrigin(0.5, 0.5)
        .setPosition(plate.x + plate.width / 2, plate.y + plate.height / 2)
        .setDepth(DEPTH.wall + 0.5);
      this.mapObjects.push(label);
    }
    // Lamps' glow (additive, no light is baked into the art), then the night tint over the floor (M2a order).
    const night = this.add
      .rectangle(0, 0, map.widthPx, map.heightPx, hex(color.bg), NIGHT_ALPHA)
      .setOrigin(0, 0)
      .setDepth(DEPTH.night);
    this.mapObjects.push(night);
    for (const light of map.lights) {
      const glow = this.add
        .image(light.x, light.y, LIGHT_TEXTURE)
        .setDisplaySize(light.radius * 2, light.radius * 2)
        .setTint(light.rgb)
        .setAlpha(light.intensity)
        .setBlendMode(Phaser.BlendModes.ADD)
        .setDepth(DEPTH.light);
      this.mapObjects.push(glow);
    }
  }

  /** Integer zoom so the floor's height fills the view (pixel art stays crisp); the camera follows the viewer. */
  private fitCamera() {
    const camera = this.cameras.main;
    const map = this.map;
    if (!map) return;
    const zoom = Math.min(4, Math.max(1, Math.floor(this.scale.height / map.heightPx)));
    camera.setZoom(zoom);
    camera.setBounds(0, 0, map.widthPx, map.heightPx);
    camera.setRoundPixels(true);
    if (zoom !== this.zoom) {
      this.zoom = zoom;
      for (const avatar of this.avatars.values()) {
        for (const text of [avatar.label, avatar.bubble, avatar.emote]) text.setScale(1 / zoom);
      }
      for (const object of this.mapObjects) if (object instanceof Phaser.GameObjects.Text) object.setScale(1 / zoom);
    }
  }

  private lookKeyOf(person: WorldPerson) {
    return this.manifest ? `avatar:${appearanceKey(this.manifest, person.appearance)}` : null;
  }

  /** Composites a look once (shared by everyone wearing it) and registers its 4×5 frames. */
  private ensureLook(look: Partial<Record<string, string>>): Promise<void> {
    const manifest = this.manifest;
    if (!manifest) return Promise.resolve();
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

  /** A text sized in screen pixels (`fontSize` px whatever the zoom). */
  private makeText(fontSize: number, style: Phaser.Types.GameObjects.Text.TextStyle = {}) {
    return this.add
      .text(0, 0, "", {
        fontFamily: "Galmuri9, Pretendard Variable, sans-serif",
        fontSize: `${fontSize}px`,
        color: color.text.DEFAULT,
        resolution: window.devicePixelRatio || 1,
        ...style,
      })
      .setOrigin(0.5, 1)
      .setScale(1 / this.zoom);
  }

  private createAvatar(userId: string): AvatarObjects {
    const shadow = this.add.ellipse(0, 0, 18, 6, 0x000000, 0.35).setDepth(DEPTH.shadow);
    const sprite = this.add.image(0, 0, "__MISSING").setVisible(false);
    const label = this.makeText(10, { stroke: color.bg, strokeThickness: 3 });
    const bubble = this.makeText(12, {
      fontFamily: "Pretendard Variable, sans-serif",
      backgroundColor: color.surface.raised,
      padding: { x: 6, y: 3 },
      wordWrap: { width: 180, useAdvancedWrap: true },
      align: "center",
    }).setVisible(false);
    const emote = this.makeText(20).setVisible(false);
    let phase = 0;
    for (const ch of userId) phase = (phase * 31 + ch.charCodeAt(0)) % 997;
    return { sprite, shadow, label, bubble, bubbleId: 0, emote, emoteId: 0, phase };
  }

  private destroyAvatar(a: AvatarObjects) {
    for (const object of [a.sprite, a.shadow, a.label, a.bubble, a.emote]) object.destroy();
  }

  private setHint(hint: Interaction | null) {
    const key = JSON.stringify(hint);
    if (key === this.lastHint) return;
    this.lastHint = key;
    this.options.onHint(hint);
  }

  override update(time: number, delta: number) {
    this.frameTimes.push(delta);
    if (this.frameTimes.length > 600) this.frameTimes.shift();
    const started = performance.now();
    this.updateScene(time, delta);
    this.workTimes.push(performance.now() - started);
    if (this.workTimes.length > 600) this.workTimes.shift();
  }

  private updateScene(time: number, delta: number) {
    const controller = this.controller;
    const map = this.map;
    const manifest = this.manifest;
    if (!controller || !map) return;
    controller.frame(delta, this.keyboard?.direction() ?? { dx: 0, dy: 0 });
    this.setHint(controller.hint());

    const state = this.options.world.store.getState();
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
        continue;
      }
      if (isSelf) {
        this.follow.x = view.x;
        this.follow.y = view.y;
      }
      const seat = view.seatId ? map.seats.find((s) => s.id === view.seatId) : undefined;
      const direction = DIRECTIONS[view.facing];
      const frame: AvatarFrameName = seat
        ? "sit"
        : view.moving
          ? (manifest.walkCycle[Math.floor((time + avatar.phase) / WALK_FRAME_MS) % manifest.walkCycle.length] ?? "walk0")
          : "walk0";
      const lookKey = this.lookKeyOf(person)!;
      void this.ensureLook(person.appearance);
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
          .setVisible(true);
      } else {
        avatar.sprite.setVisible(false);
      }
      avatar.shadow.setPosition(x, y - 1).setVisible(!seat).setDepth(depth - 0.01);

      // Name tag (name only, no #tag), then the bubble and the emote above the head.
      let top = y - (anchor.feet.y - anchor.head.y) - 4;
      avatar.label.setText(person.name).setPosition(x, top).setDepth(labelDepth(y));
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
    interact: () => scene.interact(),
    stats: () => scene.stats(),
    destroy: () => game.destroy(true),
  };
}
