// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { viewerQueryKey } from "@/entities/viewer";
import { http } from "@/shared/api/http";
import { mockErrorResponse, mockViewers } from "@/shared/api/mocks";

import { createQueryClient } from "./query-client";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

describe("createQueryClient", () => {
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
  });
});
