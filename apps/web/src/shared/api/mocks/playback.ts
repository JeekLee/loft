import {
  create,
  LyricsKind,
  type PlaybackItem,
  PlaybackItemSchema,
  PlaybackSource,
  type PlaybackState,
  PlaybackStateSchema,
  type ServerMessage,
  ServerMessageSchema,
} from "@loft/protocol";
import { http, type HttpHandler, HttpResponse } from "msw";

import { errorBody } from "./identity";

/**
 * Fake of the P5 playback HTTP contract (plan P5) for tests and the dev mocks, and the source of the mock
 * `PlaybackState` push (P1 `ServerMessage.playback_state`). In memory, one timeline per channel: a song starts 1.5 s
 * after it is due, D is fixed per song at its start, a queue drops played songs, the hall playlist loops. Permission
 * rules are the server's (P4); the mock checks only what the web must show (PLY-014/005/007/009, admin 403).
 * The HTTP DTOs are hand-written until P5's OpenAPI entries land in `schema.d.ts`; the push is the generated
 * `loft.v1.PlaybackState`.
 */
export type PlaybackItemDto = {
  id: string;
  source: "UPLOAD" | "SOUNDCLOUD";
  sourceRef: string;
  sourceUrl?: string | null;
  title: string;
  durationMs: number;
  thumbnailUrl: string | null;
  addedBy: { userId: string; name: string };
  perform: boolean;
  lyricsKind: "NONE" | "TEXT" | "LRC";
  hasCover: boolean;
};

export type PlaybackDto = {
  channelId: string;
  version: number;
  nowPlaying: { item: PlaybackItemDto; startedAtServerMs: number; delayMs: number } | null;
  upcoming: PlaybackItemDto[];
  listenerDelayMs: number;
  queuePolicy: "ANYONE" | "OWNER_AND_REGULARS";
};

export type PlaybackMockOptions = {
  now?: () => number;
  /** The caller (added-by on new items). */
  self?: { userId: string; name: string };
  isAdmin?: () => boolean;
  /** Whether the caller is inside that studio (else PLY-005 on add). Default: inside every studio. */
  inside?: (studioId: string) => boolean;
  /** Read URL for an upload item (default `/mock-media/<uploadId>.mp3`). */
  mediaUrl?: (item: PlaybackItemDto) => string;
  /** Media URL lifetime (default 1 h). */
  mediaTtlMs?: number;
  /**
   * Whether the caller may read a studio's state and change its D over REST (P5: inside, the owner of an allocated
   * studio (ruling R29), admins for public ones; else 403 PLY-006). Default: yes.
   */
  canManage?: (studioId: string) => boolean;
  /** Allocated studio owner only, matching queue-policy endpoint. */
  isOwner?: (studioId: string) => boolean;
  /** The caller's upload by id (title, length, lyrics, cover of new upload items); unknown → 404 PLY-013 (R26). */
  upload?: (uploadId: string) =>
    | { title: string; durationMs: number; lyricsKind: PlaybackItemDto["lyricsKind"]; hasCover: boolean }
    | undefined;
};

export type PlaybackMock = {
  handlers: HttpHandler[];
  /** The channel's state now (advancing finished songs first). */
  dto(channelId: string): PlaybackDto;
  wire(channelId: string): PlaybackState;
  /** Adds items as if someone queued them (starts the first when idle). */
  seed(channelId: string, items: Partial<PlaybackItemDto>[]): PlaybackItemDto[];
  /** Called with the channel id whenever its state changed (the push trigger). */
  onChange(listener: (channelId: string) => void): () => void;
  /** An upload was deleted: its items leave every channel (the playing one = a skip), plan P2/P4. */
  removeUpload(uploadId: string): void;
};

type Channel = {
  kind: "QUEUE" | "PLAYLIST";
  now: { item: PlaybackItemDto; startedAtServerMs: number; delayMs: number } | null;
  upcoming: PlaybackItemDto[];
  listenerDelayMs: number;
  queuePolicy: "ANYONE" | "OWNER_AND_REGULARS";
  version: number;
};

const START_LEAD_MS = 1500;

const SOURCES = { SOUNDCLOUD: PlaybackSource.SOUNDCLOUD, UPLOAD: PlaybackSource.UPLOAD } as const;
const LYRICS = { NONE: LyricsKind.NONE, TEXT: LyricsKind.TEXT, LRC: LyricsKind.LRC } as const;

const toWireItem = (item: PlaybackItemDto): PlaybackItem =>
  create(PlaybackItemSchema, {
  itemId: item.id,
  source: SOURCES[item.source],
  sourceRef: item.sourceRef,
  sourceUrl: item.sourceUrl ?? "",
  title: item.title,
  durationMs: item.durationMs,
  thumbnailUrl: item.thumbnailUrl ?? "",
  addedByUserId: item.addedBy.userId,
  addedByName: item.addedBy.name,
  perform: item.perform,
  lyrics: LYRICS[item.lyricsKind],
  hasCover: item.hasCover,
  });

/** The EMPTY state (Ruling R19): the answer to a RequestPlayback where no music plays. */
export const emptyPlaybackState = (): PlaybackState => create(PlaybackStateSchema, {});

/**
 * A `ServerMessage` carrying the state: direct (seq 0), scope = the channel's room (world + studio) or the hall
 * (world + floor "1"); the EMPTY state has no scope (`playback.proto`).
 */
export function playbackStateMessage(state: PlaybackState, worldId: string): ServerMessage {
  const channel = state.channelId;
  const scope =
    channel === ""
      ? undefined
      : channel === "hall"
        ? { worldId, floorId: "1", studioId: "" }
        : { worldId, floorId: "", studioId: channel.replace(/^studio:/u, "") };
  return create(ServerMessageSchema, { seq: 0n, ...(scope ? { scope } : {}), body: { case: "playbackState", value: state } });
}

export function createPlaybackMock(options: PlaybackMockOptions = {}): PlaybackMock {
  const now = options.now ?? (() => Date.now());
  const self = options.self ?? { userId: "mock-self", name: "나" };
  const isAdmin = options.isAdmin ?? (() => false);
  const inside = options.inside ?? (() => true);
  const mediaUrl = options.mediaUrl ?? ((item: PlaybackItemDto) => `/mock-media/${item.sourceRef}.mp3`);
  const mediaTtlMs = options.mediaTtlMs ?? 60 * 60_000;
  const canManage = options.canManage ?? (() => true);
  const channels = new Map<string, Channel>();
  const listeners = new Set<(channelId: string) => void>();
  let nextId = 1;

  const channel = (id: string): Channel => {
    let c = channels.get(id);
    if (!c) {
      c = { kind: id === "hall" ? "PLAYLIST" : "QUEUE", now: null, upcoming: [], listenerDelayMs: 500, queuePolicy: "ANYONE", version: 0 };
      channels.set(id, c);
    }
    return c;
  };
  const changed = (id: string) => {
    channel(id).version += 1;
    listeners.forEach((l) => l(id));
  };
  /**
   * The plan's timeline: the next song starts at `max(at + 1500, prevEnd + max(0, Dprev − Dnext))`, where `at` is
   * when the server moves on. A playlist puts the finished song back at the end, unless it was removed.
   */
  const startNext = (c: Channel, at: number, requeue = true) => {
    const prev = c.now;
    if (c.kind === "PLAYLIST" && prev && requeue) c.upcoming.push(prev.item);
    const item = c.upcoming.shift();
    const delayMs = c.listenerDelayMs;
    const startedAtServerMs = prev
      ? Math.max(at + START_LEAD_MS, Math.min(at, prev.startedAtServerMs + prev.item.durationMs) + Math.max(0, prev.delayMs - delayMs))
      : at + START_LEAD_MS;
    c.now = item ? { item, startedAtServerMs, delayMs } : null;
  };
  /** Finished songs give way to the next one at `startedAt + duration` (the server's end; lazily, on read). */
  const advance = (id: string) => {
    const c = channel(id);
    let moved = false;
    while (c.now && now() >= c.now.startedAtServerMs + c.now.item.durationMs) {
        startNext(c, c.now.startedAtServerMs + c.now.item.durationMs);
      moved = true;
    }
    if (moved) changed(id);
    return c;
  };
  const dto = (id: string): PlaybackDto => {
    const c = advance(id);
    return {
      channelId: id,
      version: c.version,
      nowPlaying: c.now,
      upcoming: [...c.upcoming],
      listenerDelayMs: c.listenerDelayMs,
      queuePolicy: c.queuePolicy,
    };
  };
  const wire = (id: string): PlaybackState => {
    const d = dto(id);
    return create(PlaybackStateSchema, {
      channelId: id,
      version: BigInt(d.version),
      ...(d.nowPlaying
        ? {
            nowPlaying: {
              item: toWireItem(d.nowPlaying.item),
              startedAtServerMs: BigInt(d.nowPlaying.startedAtServerMs),
              delayMs: d.nowPlaying.delayMs,
            },
          }
        : {}),
      upcoming: d.upcoming.map(toWireItem),
      listenerDelayMs: d.listenerDelayMs,
      queuePolicy: d.queuePolicy,
    });
  };
  const newItem = (over: Partial<PlaybackItemDto>): PlaybackItemDto => ({
    id: `item-${nextId++}`,
    source: "UPLOAD",
    sourceRef: `upload-${nextId}`,
    title: "목 곡",
    durationMs: 180_000,
    thumbnailUrl: null,
    addedBy: { ...self },
    perform: false,
    lyricsKind: "NONE",
    hasCover: false,
    ...over,
  });
  const add = (id: string, item: PlaybackItemDto) => {
    const c = advance(id);
    c.upcoming.push(item);
    if (c.now === null) startNext(c, now());
    changed(id);
    return item;
  };
  const findItem = (c: Channel, itemId: string) =>
    c.now?.item.id === itemId ? c.now.item : c.upcoming.find((i) => i.id === itemId);
  const fail = (status: number, code: string) => HttpResponse.json(errorBody(code), { status });

  const studioChannel = (studioId: string) => `studio:${studioId}`;
  /** A new upload item's fields, `null` for an unknown upload (only when `options.upload` is given). */
  const uploadItem = (uploadId: string): Partial<PlaybackItemDto> | null => {
    const base = { source: "UPLOAD" as const, sourceRef: uploadId };
    if (!options.upload) return base;
    const found = options.upload(uploadId);
    return found
      ? { ...base, title: found.title, durationMs: found.durationMs, lyricsKind: found.lyricsKind, hasCover: found.hasCover }
      : null;
  };
  const removeIn = (id: string, itemId: string) => {
    const c = advance(id);
    // Removing the playing item: the playlist must not put it back (review M2).
    if (c.now?.item.id === itemId) startNext(c, now(), false);
    else if (c.upcoming.some((i) => i.id === itemId)) c.upcoming = c.upcoming.filter((i) => i.id !== itemId);
    else return fail(404, "PLY-007");
    changed(id);
    return new HttpResponse(null, { status: 204 });
  };
  const moveIn = async (id: string, itemId: string, request: Request) => {
    const { index } = (await request.json()) as { index: number };
    const c = advance(id);
    const from = c.upcoming.findIndex((i) => i.id === itemId);
    if (from < 0) return fail(404, "PLY-007");
    const [item] = c.upcoming.splice(from, 1);
    c.upcoming.splice(Math.max(0, Math.min(index, c.upcoming.length)), 0, item!);
    changed(id);
    return new HttpResponse(null, { status: 204 });
  };
  const delayIn = async (id: string, request: Request) => {
    const { delayMs } = (await request.json()) as { delayMs: number };
    if (!Number.isInteger(delayMs) || delayMs < 400 || delayMs > 1500 || delayMs % 50 !== 0) return fail(400, "PLY-009");
    channel(id).listenerDelayMs = delayMs;
    changed(id);
    return new HttpResponse(null, { status: 204 });
  };

  const addSoundCloud = (channelId: string, url: string, durationMs?: number) => {
    if (!/^https:\/\/(?:www\.|m\.)?soundcloud\.com\/[^/]+\/[^/?#]+(?:[?#].*)?$/u.test(url)) return fail(400, "PLY-014");
    if (durationMs === undefined || durationMs < 1000 || durationMs > 1200000) return fail(400, "PLY-003");
    return HttpResponse.json(add(channelId, newItem({ source: "SOUNDCLOUD", sourceRef: "293", sourceUrl: url,
      title: "SoundCloud 데모", durationMs, thumbnailUrl: null })), { status: 201 });
  };

  const resolveSoundCloud = (request: Request) => {
    const input = new URL(request.url).searchParams.get("input") ?? "";
    const url = input.startsWith("https://on.soundcloud.com/") ? "https://soundcloud.com/artist/track" : input.replace(/^https:\/\/(?:www\.|m\.)?soundcloud\.com/u, "https://soundcloud.com").split(/[?#]/u)[0]!;
    if (!/^https:\/\/soundcloud\.com\/[\w-]+\/[\w-]+$/u.test(url)) return fail(400, "PLY-014");
    return HttpResponse.json({ url, title: "SoundCloud 데모", artworkUrl: null });
  };
  const handlers: HttpHandler[] = [
    http.get("*/api/studios/:studioId/queue/soundcloud/resolve", ({ params, request }) =>
      inside(String(params.studioId)) ? resolveSoundCloud(request) : fail(403, "PLY-005")),
    http.get("*/api/admin/hall-playlist/soundcloud/resolve", ({ request }) =>
      isAdmin() ? resolveSoundCloud(request) : fail(403, "COM-403")),
    http.get("*/api/studios/:studioId/playback", ({ params }) =>
      canManage(String(params.studioId)) ? HttpResponse.json(dto(studioChannel(String(params.studioId)))) : fail(403, "PLY-006"),
    ),
    http.post("*/api/studios/:studioId/queue", async ({ params, request }) => {
      const studioId = String(params.studioId);
      if (!inside(studioId) && !isAdmin()) return fail(403, "PLY-005");
      const body = (await request.json()) as
        | { source: "SOUNDCLOUD"; url: string; durationMs: number }
        | { source: "UPLOAD"; uploadId: string; perform?: boolean };
      if (body.source === "SOUNDCLOUD") return addSoundCloud(studioChannel(studioId), body.url, body.durationMs);
      const known = uploadItem(body.uploadId);
      if (known === null) return fail(404, "PLY-013");
      const item = newItem({ ...known, perform: body.perform ?? false });
      return HttpResponse.json(add(studioChannel(studioId), item), { status: 201 });
    }),
    http.delete("*/api/studios/:studioId/queue/:itemId", ({ params }) =>
      removeIn(studioChannel(String(params.studioId)), String(params.itemId)),
    ),
    http.put("*/api/studios/:studioId/queue/:itemId/position", ({ params, request }) =>
      moveIn(studioChannel(String(params.studioId)), String(params.itemId), request),
    ),
    http.post("*/api/studios/:studioId/playback/skip", async ({ params, request }) => {
      const id = studioChannel(String(params.studioId));
      const { itemId } = (await request.json()) as { itemId: string };
      const c = advance(id);
      if (c.now?.item.id !== itemId) return fail(404, "PLY-007");
      startNext(c, now());
      changed(id);
      return new HttpResponse(null, { status: 204 });
    }),
    http.put("*/api/studios/:studioId/playback/queue-policy", async ({ params, request }) => {
      const studioId = String(params.studioId);
      if (!(options.isOwner?.(studioId) ?? false)) return fail(403, "PLY-006");
      const { policy } = await request.json() as { policy: string };
      if (policy !== "ANYONE" && policy !== "OWNER_AND_REGULARS") return fail(400, "COM-400");
      const id = studioChannel(studioId);
      channel(id).queuePolicy = policy;
      changed(id);
      return new HttpResponse(null, { status: 204 });
    }),
    http.put("*/api/studios/:studioId/playback/delay", ({ params, request }) =>
      canManage(String(params.studioId)) ? delayIn(studioChannel(String(params.studioId)), request) : fail(403, "PLY-006"),
    ),
    http.get("*/api/playback/items/:itemId/media", ({ params }) => {
      const itemId = String(params.itemId);
      for (const id of channels.keys()) {
        const item = findItem(advance(id), itemId);
        if (!item) continue;
        if (item.source !== "UPLOAD") return fail(404, "PLY-007");
        return HttpResponse.json({
          audioUrl: mediaUrl(item),
          encoderDelaySamples: null,
          encoderPaddingSamples: null,
          coverUrl: null,
          lyrics: null,
          lyricsKind: item.lyricsKind,
          expiresAt: new Date(now() + mediaTtlMs).toISOString(),
        });
      }
      return fail(404, "PLY-007");
    }),
    http.get("*/api/admin/hall-playlist", () => (isAdmin() ? HttpResponse.json(dto("hall")) : fail(403, "COM-403"))),
    http.post("*/api/admin/hall-playlist", async ({ request }) => {
      if (!isAdmin()) return fail(403, "COM-403");
      const { uploadId, source, url, durationMs } = (await request.json()) as { uploadId?: string; source?: string; url?: string; durationMs?: number };
      if (source === "SOUNDCLOUD") return addSoundCloud("hall", url ?? "", durationMs);
      if (typeof uploadId !== "string") return fail(400, "COM-400");
      const known = uploadItem(uploadId);
      if (known === null) return fail(404, "PLY-013");
      return HttpResponse.json(add("hall", newItem(known)), { status: 201 });
    }),
    http.put("*/api/admin/hall-playlist/delay", ({ request }) => (isAdmin() ? delayIn("hall", request) : fail(403, "COM-403"))),
    http.delete("*/api/admin/hall-playlist/:itemId", ({ params }) =>
      isAdmin() ? removeIn("hall", String(params.itemId)) : fail(403, "COM-403"),
    ),
    http.put("*/api/admin/hall-playlist/:itemId/position", ({ params, request }) =>
      isAdmin() ? moveIn("hall", String(params.itemId), request) : fail(403, "COM-403"),
    ),
  ];

  return {
    handlers,
    dto,
    wire,
    seed: (id, items) => items.map((over) => add(id, newItem(over))),
    removeUpload(uploadId) {
      for (const id of channels.keys()) {
        const c = advance(id);
        const uses = (item: PlaybackItemDto) => item.source === "UPLOAD" && item.sourceRef === uploadId;
        const playing = c.now !== null && uses(c.now.item);
        const before = c.upcoming.length;
        c.upcoming = c.upcoming.filter((item) => !uses(item));
        if (playing) startNext(c, now(), false);
        if (playing || c.upcoming.length !== before) changed(id);
      }
    },
    onChange(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
  };
}
