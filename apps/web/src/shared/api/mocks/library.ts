import { http, HttpResponse, type HttpHandler } from "msw";
import type { Library, LibraryFolder, LibraryItem } from "../library";
import { soundCloudUrl } from "../../lib/soundcloud/soundcloud-url";
import type { UploadItemDto } from "./uploads";
import { errorBody } from "./identity";
export type LibraryMockOptions = { folders?: LibraryFolder[]; items?: LibraryItem[]; uploads?: () => UploadItemDto[]; now?: () => number };
/** Stateful contract fake shared by Vitest, dev MSW and the hermetic browser fixture. */
export function createLibraryMock(options: LibraryMockOptions = {}) {
  const state: Library = { folders: structuredClone(options.folders ?? []), items: structuredClone(options.items ?? []), limits: { maxItems: 1000, maxFolders: 200, maxDepth: 10, folderNameMax: 40 } };
  const now = options.now ?? (() => Date.now());
  const stamp = () => new Date(now()).toISOString();
  const fail = (code: string, status = code === "LIB-001" ? 404 : ["LIB-003", "LIB-004", "LIB-005", "LIB-006", "LIB-007", "LIB-008", "LIB-009"].includes(code) ? 409 : 400) => HttpResponse.json(errorBody(code), { status });
  let failure: { code: string; status: number } | null = null;
  const takeFailure = () => { const next = failure; failure = null; return next ? fail(next.code, next.status) : null; };
  const syncUploads = () => {
    if (!options.uploads) return;
    const uploads = options.uploads();
    state.items = state.items.filter(i => i.source !== "UPLOAD" || uploads.some(u => u.id === i.uploadId));
    for (const u of uploads) {
      let item = state.items.find(i => i.uploadId === u.id);
      if (!item) { item = { id: crypto.randomUUID(), source: "UPLOAD", uploadId: u.id, trackId: null, url: null, title: u.title, artist: null, durationMs: u.durationMs, artworkUrl: u.coverUrl, hasCover: u.hasCover, lyricsKind: u.lyricsKind, playable: true, folderIds: [], folderAddedAt: {}, addedAt: u.createdAt }; state.items.push(item); }
      Object.assign(item, { title: u.title, durationMs: u.durationMs, artworkUrl: u.coverUrl, hasCover: u.hasCover, lyricsKind: u.lyricsKind });
    }
  };
  const descendants = (id: string) => { const ids = new Set([id]); for (let change = true; change;) { change = false; for (const f of state.folders) if (f.parentId && ids.has(f.parentId) && !ids.has(f.id)) { ids.add(f.id); change = true; } } return ids; };
  const depth = (id: string | null): number => id ? 1 + depth(state.folders.find(f => f.id === id)?.parentId ?? null) : 0;
  const folderProblem = (name: string, parentId: string | null, except?: string) => {
    if (!name || [...name].length > 40 || /[\r\n]/u.test(name)) return fail("LIB-002");
    if (parentId && !state.folders.some(f => f.id === parentId)) return fail("LIB-001", 404);
    if (state.folders.some(f => f.id !== except && f.parentId === parentId && f.name === name)) return fail("LIB-003", 409);
    return null;
  };
  const memberships = (item: LibraryItem, ids: string[], replace = false) => {
    if (replace) { item.folderIds = item.folderIds.filter(id => ids.includes(id)); for (const id of Object.keys(item.folderAddedAt)) if (!ids.includes(id)) delete item.folderAddedAt[id]; }
    for (const id of ids) if (!item.folderIds.includes(id)) { item.folderIds.push(id); item.folderAddedAt[id] = stamp(); }
  };
  const badIds = (ids: string[]) => ids.some(id => !state.folders.some(f => f.id === id));
  const resolve = (input: string) => {
    const parsed = soundCloudUrl(input);
    if (!parsed || parsed.includes("unavailable")) return null;
    const url = parsed.startsWith("https://on.soundcloud.com/") ? "https://soundcloud.com/forss/flickermood" : parsed;
    return { url, trackId: url === "https://soundcloud.com/forss/flickermood" ? "1" : String([...url].reduce((n, c) => n * 31 + c.charCodeAt(0) >>> 0, 0)), title: "Flickermood", artist: "Forss", artworkUrl: null };
  };
  const handlers: HttpHandler[] = [
    http.get("/api/library", () => { syncUploads(); return takeFailure() ?? HttpResponse.json(state); }),
    http.post("/api/library/folders", async ({ request }) => {
      const body = await request.json() as { name: string; parentId: string | null }; const name = body.name.trim();
      const problem = takeFailure() ?? folderProblem(name, body.parentId); if (problem) return problem;
      if (state.folders.length >= 200) return fail("LIB-006");
      if (depth(body.parentId) >= 10) return fail("LIB-004");
      const folder = { id: crypto.randomUUID(), name, parentId: body.parentId, createdAt: stamp() }; state.folders.push(folder); return HttpResponse.json(folder, { status: 201 });
    }),
    http.patch("/api/library/folders/:id", async ({ request, params }) => {
      const folder = state.folders.find(f => f.id === params.id); if (!folder) return fail("LIB-001", 404);
      const { name: raw } = await request.json() as { name: string }; const name = raw.trim();
      const problem = takeFailure() ?? folderProblem(name, folder.parentId, folder.id); if (problem) return problem;
      folder.name = name; return HttpResponse.json(folder);
    }),
    http.post("/api/library/folders/:id/move", async ({ request, params }) => {
      const folder = state.folders.find(f => f.id === params.id); if (!folder) return fail("LIB-001", 404);
      const { parentId } = await request.json() as { parentId: string | null }; const ids = descendants(folder.id);
      const problem = takeFailure() ?? folderProblem(folder.name, parentId, folder.id); if (problem) return problem;
      if (parentId && ids.has(parentId)) return fail("LIB-005");
      const height = Math.max(...state.folders.filter(f => ids.has(f.id)).map(f => depth(f.id) - depth(folder.id)));
      if (depth(parentId) + 1 + height > 10) return fail("LIB-004");
      folder.parentId = parentId; return HttpResponse.json(folder);
    }),
    http.delete("/api/library/folders/:id", ({ params }) => {
      const problem = takeFailure(); if (problem) return problem;
      if (!state.folders.some(f => f.id === params.id)) return fail("LIB-001");
      const ids = descendants(String(params.id)); state.folders = state.folders.filter(f => !ids.has(f.id));
      for (const item of state.items) memberships(item, item.folderIds.filter(id => !ids.has(id)), true);
      return new HttpResponse(null, { status: 204 });
    }),
    http.post("/api/library/soundcloud/resolve", async ({ request }) => { const { input } = await request.json() as { input: string }; const track = resolve(input); return takeFailure() ?? (track ? HttpResponse.json(track) : fail("PLY-014")); }),
    http.post("/api/library/items/soundcloud", async ({ request }) => {
      syncUploads(); const body = await request.json() as { url: string; durationMs: number; folderIds: string[] }; const track = resolve(body.url);
      const problem = takeFailure(); if (problem) return problem;
      if (!track) return fail("PLY-014"); if (body.durationMs < 1000 || body.durationMs > 1200000) return fail("LIB-010"); if (badIds(body.folderIds)) return fail("LIB-001", 404);
      let item = state.items.find(i => i.trackId === track.trackId); const exists = !!item;
      if (!item && state.items.length >= 1000) return fail("LIB-007");
      if (!item) { item = { ...track, id: crypto.randomUUID(), source: "SOUNDCLOUD", uploadId: null, durationMs: body.durationMs, hasCover: false, lyricsKind: "NONE", playable: true, folderIds: [], folderAddedAt: {}, addedAt: stamp() }; state.items.push(item); }
      Object.assign(item, track, { durationMs: body.durationMs, playable: true }); memberships(item, body.folderIds); return HttpResponse.json(item, { status: exists ? 200 : 201 });
    }),
    http.post("/api/library/items/upload", async ({ request }) => {
      syncUploads(); const body = await request.json() as { uploadId: string; folderIds: string[] }; const item = state.items.find(i => i.uploadId === body.uploadId);
      const problem = takeFailure(); if (problem) return problem; if (!item) return fail("LIB-001", 404); if (badIds(body.folderIds)) return fail("LIB-001", 404);
      memberships(item, body.folderIds); return HttpResponse.json(item);
    }),
    http.put("/api/library/items/:id/folders", async ({ request, params }) => {
      const body = await request.json() as { folderIds: string[] }; const item = state.items.find(i => i.id === params.id);
      const problem = takeFailure(); if (problem) return problem; if (!item) return fail("LIB-001", 404); if (badIds(body.folderIds)) return fail("LIB-001", 404);
      memberships(item, body.folderIds, true); return HttpResponse.json(item);
    }),
    http.delete("/api/library/items/:id/folders/:folderId", ({ params }) => {
      const problem = takeFailure(); if (problem) return problem; const item = state.items.find(i => i.id === params.id); if (!item) return fail("LIB-001", 404);
      memberships(item, item.folderIds.filter(id => id !== params.folderId), true); return new HttpResponse(null, { status: 204 });
    }),
    http.delete("/api/library/items/:id", ({ params }) => {
      const problem = takeFailure(); if (problem) return problem; const item = state.items.find(i => i.id === params.id); if (!item) return fail("LIB-001", 404); if (item.source === "UPLOAD") return fail("LIB-008");
      state.items = state.items.filter(i => i.id !== params.id); return new HttpResponse(null, { status: 204 });
    }),
    http.post("/api/library/items/:id/enqueue", async ({ request, params }) => {
      const item = state.items.find(i => i.id === params.id);
      if (failure?.code === "PLY-014" && item) item.playable = false;
      const problem = takeFailure(); if (problem) return problem; if (!item) return fail("LIB-001", 404); if (!item.playable) return fail("LIB-009");
      const body = await request.json() as { studioId: string; perform?: boolean }; if (!body.studioId) return fail("PLY-006");
      return HttpResponse.json({ id: crypto.randomUUID(), source: item.source, sourceRef: item.uploadId ?? item.trackId, sourceUrl: item.url, title: item.title, durationMs: item.durationMs, thumbnailUrl: item.artworkUrl, addedBy: { id: "me", name: "나" }, perform: body.perform ?? false, lyricsKind: item.lyricsKind, hasCover: item.hasCover }, { status: 201 });
    }),
  ];
  return { handlers, state, failNext(status: number, code: string) { failure = { status, code }; } };
}
