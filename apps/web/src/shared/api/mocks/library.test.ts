// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { libraryApi } from "../library";
import { createLibraryMock } from "./library";
import { createUploadMock } from "./uploads";
const server = setupServer(); beforeAll(() => server.listen({ onUnhandledRequest: "error" })); afterEach(() => server.resetHandlers()); afterAll(() => server.close());
it("covers nested folder creation, rename, move exclusion and cascade deletion retaining songs", async () => {
  const mock = createLibraryMock(); server.use(...mock.handlers);
  const top = await libraryApi.createFolder({ name: "작업", parentId: null });
  const child = await libraryApi.createFolder({ name: "로파이", parentId: top.id });
  await expect(libraryApi.moveFolder(top.id, child.id)).rejects.toMatchObject({ code: "LIB-005" });
  await libraryApi.renameFolder(child.id, "집중");
  await libraryApi.moveFolder(child.id, null);
  const track = await libraryApi.resolveSoundCloud("Listen https://on.soundcloud.com/abc123");
  const item = await libraryApi.saveSoundCloud({ url: track.url, durationMs: 250000, folderIds: [top.id, child.id] });
  await libraryApi.deleteFolder(top.id);
  const state = await libraryApi.get(); expect(state.folders.map(f => f.name)).toEqual(["집중"]); expect(state.items[0]?.folderIds).toEqual([child.id]);
  await libraryApi.removeFromFolder(item.id, child.id); expect((await libraryApi.get()).items).toHaveLength(1);
  await libraryApi.deleteItem(item.id); expect((await libraryApi.get()).items).toHaveLength(0);
});
it("deduplicates canonical links and preserves membership times while adding new memberships", async () => {
  let now = 10000; const mock = createLibraryMock({ now: () => now }); server.use(...mock.handlers);
  const a = await libraryApi.createFolder({ name: "a", parentId: null }), b = await libraryApi.createFolder({ name: "b", parentId: null });
  const first = await libraryApi.saveSoundCloud({ url: "https://soundcloud.com/forss/flickermood", durationMs: 250000, folderIds: [a.id] });
  now = 20000;
  const second = await libraryApi.saveSoundCloud({ url: "https://on.soundcloud.com/abc123", durationMs: 252000, folderIds: [a.id, b.id] });
  expect(second.id).toBe(first.id); expect(second.folderAddedAt[a.id]).toBe(first.folderAddedAt[a.id]); expect(second.folderAddedAt[b.id]).not.toBe(first.folderAddedAt[a.id]);
  expect((await libraryApi.get()).items).toHaveLength(1);
  await libraryApi.setFolders(second.id, [b.id]); expect((await libraryApi.get()).items[0]?.folderIds).toEqual([b.id]);
  expect((await libraryApi.enqueue(second.id, { studioId: "studio" })).sourceUrl).toBe(second.url);
});
it("automatically includes uploads, organizes them, and leaves upload deletion to the upload API", async () => {
  const uploads = createUploadMock({ uploads: [{ id: "mp3" }] }); const mock = createLibraryMock({ uploads: uploads.items }); server.use(...uploads.handlers, ...mock.handlers);
  const folder = await libraryApi.createFolder({ name: "mp3", parentId: null }); const item = (await libraryApi.get()).items[0]!;
  expect(item.uploadId).toBe("mp3");
  await libraryApi.addUpload({ uploadId: "mp3", folderIds: [folder.id] });
  await expect(libraryApi.deleteItem(item.id)).rejects.toMatchObject({ code: "LIB-008" });
  uploads.items().splice(0); expect((await libraryApi.get()).items).toHaveLength(0);
});
it("enforces names, sibling uniqueness, limits and max depth", async () => {
  const mock = createLibraryMock(); server.use(...mock.handlers);
  await expect(libraryApi.createFolder({ name: "\n", parentId: null })).rejects.toMatchObject({ code: "LIB-002" });
  const root = await libraryApi.createFolder({ name: "root", parentId: null });
  await expect(libraryApi.createFolder({ name: " root ", parentId: null })).rejects.toMatchObject({ code: "LIB-003" });
  let parentId = root.id;
  for (let i = 2; i <= 10; i++) parentId = (await libraryApi.createFolder({ name: `level${i}`, parentId })).id;
  await expect(libraryApi.createFolder({ name: "too deep", parentId })).rejects.toMatchObject({ code: "LIB-004" });
});
it("marks PLY-014 unplayable on enqueue, preserves it for transient failures, and restores it on save", async () => {
  const mock = createLibraryMock(); server.use(...mock.handlers);
  const body = { url: "https://soundcloud.com/forss/flickermood", durationMs: 252000, folderIds: [] };
  const item = await libraryApi.saveSoundCloud(body);
  mock.failNext(400, "PLY-014");
  await expect(libraryApi.enqueue(item.id, { studioId: "studio" })).rejects.toMatchObject({ code: "PLY-014" });
  expect((await libraryApi.get()).items[0]?.playable).toBe(false);
  expect((await libraryApi.saveSoundCloud(body)).playable).toBe(true);
  mock.failNext(503, "PLY-015");
  await expect(libraryApi.enqueue(item.id, { studioId: "studio" })).rejects.toMatchObject({ code: "PLY-015" });
  expect((await libraryApi.get()).items[0]?.playable).toBe(true);
});

it("uses B1 LIB codes for missing resources and duration, and the generated enqueue identity shape", async () => {
  const mock = createLibraryMock(); server.use(...mock.handlers);
  await expect(libraryApi.renameFolder("missing", "name")).rejects.toMatchObject({ code: "LIB-001" });
  await expect(libraryApi.saveSoundCloud({ url: "https://soundcloud.com/forss/flickermood", durationMs: 0, folderIds: [] })).rejects.toMatchObject({ code: "LIB-010" });
  const item = await libraryApi.saveSoundCloud({ url: "https://soundcloud.com/forss/flickermood", durationMs: 1000, folderIds: [] });
  expect((await libraryApi.enqueue(item.id, { studioId: "public-1" })).addedBy).toEqual({ id: "me", name: "나" });
});
