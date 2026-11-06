import { setupWorker } from "msw/browser";

import { loadAvatarManifest } from "@/entities/avatar";
import {
  createIdentityMock,
  createAdminNoticeMock,
  createBulletinMock,
  createModerationMock,
  createPlaybackMock,
  createStudioMock,
  createUploadMock,
  createVoiceTokenMock,
  mockViewers,
  worldWsHandler,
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
      { id: "demo-upload-1", title: "데모 mp3", durationMs: 95_000, lyricsKind: "LRC" },
      { id: "demo-upload-2", title: "가사 없는 데모", durationMs: 140_000 },
    ],
    lyrics: { "demo-upload-1": "[00:00.00]데모 첫 줄\n[00:05.00]데모 둘째 줄" },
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
  const worker = setupWorker(
    ...identity.handlers,
    ...createBulletinMock().handlers,
    ...studio.handlers,
    ...createAdminNoticeMock({ isAdmin: () => identity.viewer?.role === "ADMIN" }).handlers,
    // No LiveKit behind the mocks: the token endpoint answers 404, so voice stays "unavailable" (M3 V6).
    ...createVoiceTokenMock({ unavailable: true }).handlers,
    ...createModerationMock({ selfUserId: viewer.id }).handlers,
    ...playback.handlers,
    ...uploads.handlers,
    worldWsHandler({
      self: { userId: viewer.id, displayName: nickname?.name ?? "", tag: nickname?.tag ?? "" },
      ...(botCount > 0 ? { bots: await extraBots(Math.min(botCount, 200)) } : {}),
      playback,
    }),
  );
  await worker.start({ onUnhandledRequest: "bypass", quiet: true });
}
