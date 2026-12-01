// @vitest-environment jsdom
import { QueryObserver } from "@tanstack/react-query";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";

import { viewerQueryKey, viewerQueryOptions } from "@/entities/viewer";
import { http } from "@/shared/api/http";
import { mockErrorResponse, mockViewers } from "@/shared/api/mocks";

import { createQueryClient } from "./query-client";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

describe("createQueryClient", () => {
  it("cross-tab logout clears private queries and focus revalidates the viewer", () => {
    const client = createQueryClient();
    client.setQueryData(viewerQueryKey, mockViewers.onboarded()); client.setQueryData(["private"], "data");
    const invalidate = vi.spyOn(client, "invalidateQueries");
    window.dispatchEvent(new Event("focus"));
    expect(invalidate).toHaveBeenCalledWith({ queryKey: viewerQueryKey });
    window.dispatchEvent(new Event("loft-auth-logout"));
    expect(client.getQueryData(viewerQueryKey)).toBeNull(); expect(client.getQueryData(["private"])).toBeUndefined();
    client.clear();
  });

  it("notifies the mounted route guard when cross-tab logout clears private data", async () => {
    const client = createQueryClient();
    client.setQueryData(viewerQueryKey, mockViewers.onboarded());
    client.setQueryData(["private"], "data");
    const observer = new QueryObserver(client, viewerQueryOptions());
    const seen = vi.fn();
    const off = observer.subscribe(result => seen(result.data));
    window.dispatchEvent(new Event("loft-auth-logout"));
    await vi.waitFor(() => expect(seen).toHaveBeenCalledWith(null));
    expect(client.getQueryData(["private"])).toBeUndefined();
    off();
    client.clear();
  });

  it("clears the viewer when any query gets a 401", async () => {
    server.use(mockErrorResponse("get", "/api/things", 401, "COM-401"));
    const client = createQueryClient();
    client.setQueryData(viewerQueryKey, mockViewers.onboarded());

    await client.fetchQuery({ queryKey: ["things"], queryFn: () => http.get("/api/things") }).catch(() => {});

    expect(client.getQueryData(viewerQueryKey)).toBeNull();
  });

  it("clears the viewer when a mutation gets a 401", async () => {
    server.use(mockErrorResponse("post", "/api/things", 401, "COM-401"));
    const client = createQueryClient();
    client.setQueryData(viewerQueryKey, mockViewers.onboarded());

    const mutation = client.getMutationCache().build(client, { mutationFn: () => http.post("/api/things") });
    await mutation.execute(undefined).catch(() => {});

    expect(client.getQueryData(viewerQueryKey)).toBeNull();
  });

  it("keeps the viewer on other errors", async () => {
    server.use(mockErrorResponse("get", "/api/things", 403, "IDN-004"));
    const client = createQueryClient();
    const viewer = mockViewers.onboarded();
    client.setQueryData(viewerQueryKey, viewer);

    await client.fetchQuery({ queryKey: ["things"], queryFn: () => http.get("/api/things") }).catch(() => {});

    expect(client.getQueryData(viewerQueryKey)).toEqual(viewer);
    expect(client.getQueryState(viewerQueryKey)?.isInvalidated).toBe(false);
  });

  it("re-checks the viewer when a request fails CSRF (COM-403), e.g. after another tab logged out", async () => {
    server.use(
      mockErrorResponse("post", "/api/logout", 403, "COM-403"),
      mockErrorResponse("get", "/api/me", 401, "COM-401"),
    );
    const client = createQueryClient();
    client.setQueryData(viewerQueryKey, mockViewers.onboarded());
    const unsubscribe = new QueryObserver(client, viewerQueryOptions()).subscribe(() => {});

    const mutation = client.getMutationCache().build(client, { mutationFn: () => http.post("/api/logout") });
    await mutation.execute(undefined).catch(() => {});

    await vi.waitFor(() => expect(client.getQueryData(viewerQueryKey)).toBeNull());
    unsubscribe();
  });
});
