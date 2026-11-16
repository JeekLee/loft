import type { ServerMessage } from "@loft/protocol";
import { http, HttpResponse } from "msw";
import { setupWorker } from "msw/browser";

import { loadAvatarManifest } from "@/entities/avatar";
import {
  createIdentityMock,
  createMessageSettingsMock,
  createNotificationMock,
  createFriendsMock,
  createLibraryMock,
  createStudioPlaylistMock,
  createStudioAnnouncementMock,
  createStudioAnnouncementVisitorMock,
  createAdminNoticeMock,
  createBulletinMock,
  createModerationMock,
  createPlaybackMock,
  createStudioMock,
  createUploadMock,
  createVoiceTokenMock,
  mockViewers,
  worldWsHandler,
  worldMessages,
} from "@/shared/api/mocks";

/** Walkable hall-1f cells (maps/conformance/hall-1f.walk.json) where extra bots start. */
const HALL_START_CELLS = [
  ...[1, 2, 3, 4, 5].map((x) => [x, 3] as const),
  ...[1, 2, 3, 4, 5, 6, 7].map((x) => [x, 4] as const),
  ...[7, 8, 9, 10, 11, 12].map((x) => [x, 5] as const),
];

/**
 * `?bots=N` (dev only): N bots on floor 1 with random looks from the avatar manifest — the map's frame-time
 * harness (W7: 50 avatars).
 */
async function extraBots(count: number) {
  const manifest = await loadAvatarManifest();
  const pick = <T,>(list: readonly T[]) => list[Math.floor(Math.random() * list.length)]!;
  return Array.from({ length: count }, (_, i) => {
    const [cx, cy] = pick(HALL_START_CELLS);
    const appearance = Object.fromEntries(manifest.axes.map((axis) => [axis.id, pick(axis.options).id]));
    return {
      userId: `bot-${i}`,
      displayName: `봇${i}`,
      tag: String(1000 + i),
      floorId: "1",
      x: cx * 32 + 16,
      y: cy * 32 + 16,
      appearance,
    };
  });
}

/**
 * `pnpm dev` without the Spring server (`VITE_LOFT_MOCKS=true corepack pnpm --filter @loft/web dev`):
 * MSW in the browser answers the identity REST API with an onboarded viewer and `/ws` with the mock
 * world (a few people walking, talking and emoting; the elevator goes to floor 2) and the studio REST API
 * (M4 S3 contract, two pending applications; `?admin=1` signs in as an ADMIN to try `/admin`, approving
 * your own application gives you a studio and a notice) and `POST /api/voice/token` with 404 (voice
 * unavailable: there is no LiveKit to connect to) and the block list / reports (M3 V3, in memory). Loaded only through
 * the `__LOFT_DEV_MOCKS__` branch in `main.tsx`, which a build removes; the service worker
 * script is served by the dev server only (vite.config.ts), never from `public/`.
 */
export async function startDevMocks(): Promise<void> {
  const params = new URLSearchParams(window.location.search);
  const viewer = params.has("admin") ? mockViewers.admin() : mockViewers.onboarded();
  const identity = createIdentityMock({ viewer });
  const nickname = viewer.nickname;
  const botCount = Number(params.get("bots") ?? 0);
  const studio = createStudioMock({
    self: { userId: viewer.id, name: nickname?.name ?? "", tag: nickname?.tag ?? "" },
    pendingApplications: 2,
    isAdmin: () => identity.viewer?.role === "ADMIN",
  });
  // M5 (P5 contract): queue, skip, D, media URLs, the hall playlist. `?music=1` seeds the hall and public studio 1
  // with a song each (the push reaches the browser once P1's playback_state case exists).
  // M5 P9: my library (upload, edit, delete); deleting an upload takes its queue and hall items too.
  const uploads = createUploadMock({
    uploads: [
      { id: "demo-upload-1", title: "데모 mp3", durationMs: 95_000 },
      { id: "demo-upload-2", title: "두 번째 데모", durationMs: 140_000 },
    ],
    onDeleted: (id) => playback.removeUpload(id),
  });
  const playback = createPlaybackMock({
    self: { userId: viewer.id, name: nickname?.name ?? "" },
    isAdmin: () => identity.viewer?.role === "ADMIN",
    upload: (id) => uploads.items().find((u) => u.id === id),
  });
  if (params.has("music")) {
    playback.seed("hall", [{ source: "UPLOAD", sourceRef: "hall-demo", title: "홀 데모", durationMs: 30_000 }]);
    playback.seed("studio:public-1", [{ source: "SOUNDCLOUD", sourceRef: "293", sourceUrl: "https://soundcloud.com/forss/flickermood", title: "Forss - Flickermood", durationMs: 213_000 }]);
  }
  const library = createLibraryMock({ uploads: uploads.items });
  const playlist = createStudioPlaylistMock({ libraryItems: () => library.state.items });
  const friends = createFriendsMock();
  const personalConnections = new Set<(message: ServerMessage) => void>();
  const notifications = createNotificationMock({ onChanged: message => personalConnections.forEach(send => send(message)) });
  const worker = setupWorker(
    ...identity.handlers,
    ...friends.handlers,
    ...createBulletinMock().handlers,
    ...studio.handlers,
    ...createAdminNoticeMock({ isAdmin: () => identity.viewer?.role === "ADMIN" }).handlers,
    // No LiveKit behind the mocks: the token endpoint answers 404, so voice stays "unavailable" (M3 V6).
    ...notifications.handlers,
    ...createMessageSettingsMock().handlers,
    ...createVoiceTokenMock({ unavailable: true }).handlers,
    ...createModerationMock({ selfUserId: viewer.id, onBlocked: friends.removeUser }).handlers,
    ...playback.handlers,
    ...uploads.handlers,
    ...library.handlers,
    ...playlist.handlers,
    ...createStudioAnnouncementVisitorMock().handlers,
    worldWsHandler({
      onConnected: send => { personalConnections.add(send); return () => { personalConnections.delete(send); }; },
      self: { userId: viewer.id, displayName: nickname?.name ?? "", tag: nickname?.tag ?? "" },
      ...(botCount > 0 ? { bots: await extraBots(Math.min(botCount, 200)) } : {}),
      playback,
    }),
  );
  await worker.start({ onUnhandledRequest: "bypass", quiet: true });
}

/** Dedicated hermetic bag fixture: same stateful handlers as component tests, no backend. */
export async function startLibraryFixtureMocks() {
  const folders = [
    { id: "work", parentId: null, name: "작업용", createdAt: "2026-11-07T00:00:00Z" },
    { id: "lofi", parentId: "work", name: "로파이", createdAt: "2026-11-07T00:00:00Z" },
    { id: "rain", parentId: "lofi", name: "비 오는 날", createdAt: "2026-11-07T00:00:00Z" },
    { id: "night", parentId: null, name: "밤 산책", createdAt: "2026-11-07T00:00:00Z" },
  ];
  const uploads = createUploadMock({ uploads: [{ id: "my-mp3", title: "느린 오후", durationMs: 180000 }] });
  const library = createLibraryMock({ folders, uploads: uploads.items, items: [
    { id: "track", source: "SOUNDCLOUD", uploadId: null, trackId: "1", url: "https://soundcloud.com/forss/flickermood", title: "Flickermood", artist: "Forss", durationMs: 252000, artworkUrl: null, hasCover: false, playable: true, folderIds: ["lofi", "night"], folderAddedAt: { lofi: "2026-11-07T01:00:00Z", night: "2026-11-07T01:00:00Z" }, addedAt: "2026-11-07T01:00:00Z" },
    { id: "unplayable", source: "SOUNDCLOUD", uploadId: null, trackId: "2", url: "https://soundcloud.com/forss/old-demo", title: "old demo", artist: "Forss", durationMs: 180000, artworkUrl: null, hasCover: false, playable: false, folderIds: ["lofi"], folderAddedAt: { lofi: "2026-11-06T00:00:00Z" }, addedAt: "2026-11-06T00:00:00Z" },
  ] });
  const playlist = createStudioPlaylistMock({ libraryItems: () => library.state.items });
  const worker = setupWorker(...playlist.handlers, http.get("/mock-media/covers/:file", () => fetch("/apple-touch-icon.png")), ...uploads.handlers, ...library.handlers, ...createIdentityMock({ viewer: mockViewers.onboarded() }).handlers);
  await worker.start({ onUnhandledRequest: "bypass", serviceWorker: { url: "/mockServiceWorker.js" }, quiet: true });
  return { ...library, playlist };
}

/** Dedicated M16 hermetic fixture uses the same stateful REST handlers as component tests. */
export async function startFriendsFixtureMocks() {
  const friends = createFriendsMock();
  const worker = setupWorker(...friends.handlers, ...createIdentityMock({ viewer: mockViewers.onboarded() }).handlers, ...createModerationMock().handlers, ...createPlaybackMock().handlers);
  await worker.start({ onUnhandledRequest: "bypass", quiet: true });
  return friends;
}


/** Dev-only screen fixture helpers; isolated from production entrypoints. */
export const studioPlaylistFixtureMocks = { createStudioPlaylistMock, createStudioMock, createPlaybackMock, createIdentityMock, mockViewers, worldMessages };
export const startStudioPlaylistFixtureWorker = (...handlers: Parameters<typeof setupWorker>) => setupWorker(...handlers).start({ quiet: true, onUnhandledRequest: "bypass" });

export const studioAnnouncementFixtureMocks = { createStudioAnnouncementMock, createStudioMock, createPlaybackMock, createIdentityMock, mockViewers, worldMessages };

export const announcementAdminListFixtureHandler = (studios: () => unknown[]) => http.get("/api/admin/studios", () => HttpResponse.json(studios()));
