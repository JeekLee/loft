// @vitest-environment jsdom
import { http as mswHttp, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, expectTypeOf, it } from "vitest";

import { createIdentityMock, mockErrorResponse, type MockViewer, mockViewers } from "@/shared/api/mocks";

import type { Viewer } from "../model/viewer";
import { fetchViewer } from "./viewer.queries";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

describe("fetchViewer", () => {
  it("TEMP plus COMPLETE resaves the stored avatar before returning the viewer", async () => {
    const viewer = mockViewers.onboarded(); let puts = 0;
    server.use(mswHttp.get("*/api/me", () => HttpResponse.json(viewer, { headers: { "X-Loft-Token-Kind": "TEMP" } })),
      mswHttp.put("*/api/me/avatar", async ({ request }) => {
        expect(await request.json()).toEqual(viewer.avatar); puts++; return HttpResponse.json(viewer);
      }));
    await expect(fetchViewer()).resolves.toEqual(viewer); expect(puts).toBe(1);
  });

  it("TEMP completion issuance failure remains an error and never becomes a logged-out viewer", async () => {
    server.use(mswHttp.get("*/api/me", () => HttpResponse.json(mockViewers.onboarded(), { headers: { "X-Loft-Token-Kind": "TEMP" } })),
      mswHttp.put("*/api/me/avatar", () => HttpResponse.json({ code: "IDN-905" }, { status: 503 })));
    await expect(fetchViewer()).rejects.toMatchObject({ status: 503, code: "IDN-905" });
  });

  it("returns the viewer", async () => {
    const viewer = mockViewers.onboarded();
    server.use(...createIdentityMock({ viewer }).handlers);

    await expect(fetchViewer()).resolves.toEqual(viewer);
  });

  it("returns null when logged out (401)", async () => {
    server.use(...createIdentityMock({ viewer: null }).handlers);

    await expect(fetchViewer()).resolves.toBeNull();
  });

  it("throws other errors", async () => {
    server.use(mockErrorResponse("get", "/api/me", 500, "COM-500"));

    await expect(fetchViewer()).rejects.toMatchObject({ status: 500, code: "COM-500" });
  });

  it("mock viewers match the hand-written Viewer contract", () => {
    expectTypeOf<MockViewer>().toEqualTypeOf<Viewer>();
  });
});
