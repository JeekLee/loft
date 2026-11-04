import { setupWorker } from "msw/browser";

import { createIdentityMock, mockViewers, worldWsHandler } from "@/shared/api/mocks";

/**
 * `pnpm dev` without the Spring server (`VITE_LOFT_MOCKS=true corepack pnpm --filter @loft/web dev`):
 * MSW in the browser answers the identity REST API with an onboarded viewer and `/ws` with the mock
 * world (a few people walking, talking and emoting; the elevator goes to floor 2). Loaded only through
 * the `__LOFT_DEV_MOCKS__` branch in `main.tsx`, which a build removes; the service worker
 * script is served by the dev server only (vite.config.ts), never from `public/`.
 */
export async function startDevMocks(): Promise<void> {
  const viewer = mockViewers.onboarded();
  const identity = createIdentityMock({ viewer });
  const nickname = viewer.nickname;
  const worker = setupWorker(
    ...identity.handlers,
    worldWsHandler({
      self: { userId: viewer.id, displayName: nickname?.name ?? "", tag: nickname?.tag ?? "" },
    }),
  );
  await worker.start({ onUnhandledRequest: "bypass", quiet: true });
}
