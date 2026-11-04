// @vitest-environment jsdom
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
