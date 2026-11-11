import { http, HttpResponse } from "msw";
import type { EnqueueBatchRequest, EnqueueBatchResult, LibraryItem } from "../library";
import type { AddToPlaylistRequest, StudioPlaylist } from "../playback";
import type { components } from "../http";
type QueueItemDto = components["schemas"]["PlaybackItem"];
import { soundCloudUrl } from "../../lib/soundcloud/soundcloud-url";
import { errorBody } from "./identity";

/** Stateful M17 REST contract fake shared by dev, component tests and hermetic fixtures. */
export function createStudioPlaylistMock(options: { libraryItems?: () => LibraryItem[]; queueLimit?: number; publicStudios?: { studioId: string; name: string }[] } = {}) {
  const playlists = new Map<string, StudioPlaylist>();
  const queues = new Map<string, QueueItemDto[]>();
  const requests: EnqueueBatchRequest[] = [];
  const get = (studioId: string) => {
    if (!playlists.has(studioId)) playlists.set(studioId, { studioId, items: [], max: 50, nowPlayingItemId: null });
    return playlists.get(studioId)!;
  };
  const fail = (code: string, status = 409) => HttpResponse.json(errorBody(code), { status });
  const toQueued = (item: LibraryItem): QueueItemDto => ({ id: crypto.randomUUID(), source: item.source, sourceRef: (item.source === "UPLOAD" ? item.uploadId : item.trackId) ?? item.id, sourceUrl: item.url, title: item.title, durationMs: item.durationMs, thumbnailUrl: item.artworkUrl, addedBy: { userId: "me", name: "나" }, perform: false, hasCover: item.hasCover });
  const handlers = [
    http.get("/api/admin/studio-playlists", () => HttpResponse.json((options.publicStudios ?? []).map(studio => ({ ...studio, count: get(studio.studioId).items.length })).sort((a, b) => a.name.localeCompare(b.name)))),
    http.get("/api/studios/:studioId/playlist/soundcloud/resolve", ({ request }) => {
      const raw = new URL(request.url).searchParams.get("url") ?? "";
      const url = soundCloudUrl(raw);
      return url ? HttpResponse.json({ url, title: "Flickermood", artworkUrl: null }) : fail("PLY-014", 400);
    }),
    http.get("/api/studios/:studioId/playlist", ({ params }) => HttpResponse.json(get(String(params.studioId)))),
    http.post("/api/studios/:studioId/playlist", async ({ params, request }) => {
      const body = await request.json() as AddToPlaylistRequest & { perform?: boolean };
      if (body.perform) return fail("PLY-017", 400);
      const playlist = get(String(params.studioId));
      const library = options.libraryItems?.() ?? [];
      const item = body.source === "UPLOAD" ? library.find(item => item.uploadId === body.uploadId) : library.find(item => item.url === body.url);
      const queued = item ? toQueued(item) : body.source === "SOUNDCLOUD" ? { id: crypto.randomUUID(), source: body.source, sourceRef: body.url, sourceUrl: body.url, title: "Flickermood", durationMs: body.durationMs, thumbnailUrl: null, addedBy: { userId: "me", name: "나" }, perform: false, hasCover: false } : null;
      if (!queued) return fail("PLY-013", 404);
      if (playlist.items.some(item => item.source === queued.source && item.sourceRef === queued.sourceRef)) return fail("PLY-016");
      if (playlist.items.length >= 50) return fail("PLY-004");
      playlist.items.push(queued); return HttpResponse.json(queued, { status: 201 });
    }),
    http.delete("/api/studios/:studioId/playlist/:itemId", ({ params }) => { const playlist = get(String(params.studioId)); playlist.items = playlist.items.filter(item => item.id !== params.itemId); return new HttpResponse(null, { status: 204 }); }),
    http.put("/api/studios/:studioId/playlist/:itemId/position", async ({ params, request }) => { const playlist = get(String(params.studioId)); const { index } = await request.json() as { index: number }; const current = playlist.items.findIndex(item => item.id === params.itemId); if (current < 0) return fail("PLY-007", 404); const [item] = playlist.items.splice(current, 1); playlist.items.splice(Math.max(0, Math.min(index, playlist.items.length)), 0, item!); return new HttpResponse(null, { status: 204 }); }),
    http.post("/api/library/items/enqueue-batch", async ({ request }) => {
      const body = await request.json() as EnqueueBatchRequest;
      requests.push(body);
      if (!body.itemIds?.length || body.itemIds.length > 50) return fail("LIB-011", 400);
      const lane = body.target === "PLAYLIST" ? get(body.studioId).items : queues.get(body.studioId) ?? [];
      if (body.target === "QUEUE") queues.set(body.studioId, lane);
      const result: EnqueueBatchResult = { added: [], skipped: [] };
      for (const itemId of new Set(body.itemIds)) {
        const item = options.libraryItems?.().find(item => item.id === itemId);
        if (!item) { result.skipped.push({ itemId, reason: "NOT_FOUND", code: "LIB-001" }); continue; }
        if (!item.playable) { result.skipped.push({ itemId, reason: "UNPLAYABLE", code: "LIB-009" }); continue; }
        const queued = toQueued(item);
        if (lane.some(item => item.source === queued.source && item.sourceRef === queued.sourceRef)) { result.skipped.push({ itemId, reason: "DUPLICATE", code: "PLY-016" }); continue; }
        if (lane.length >= (body.target === "PLAYLIST" ? 50 : options.queueLimit ?? 5)) { result.skipped.push({ itemId, reason: "QUEUE_FULL", code: "PLY-004" }); continue; }
        lane.push(queued); result.added.push({ itemId, queued: { ...queued, addedBy: { id: queued.addedBy.userId, name: queued.addedBy.name } } });
      }
      return HttpResponse.json(result);
    }),
  ];
  return { handlers, get, queues, requests };
}
