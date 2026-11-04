// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { renderHook, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import type { ReactNode } from "react";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { createUploadMock } from "@/shared/api/mocks";

import { useMyUploads } from "./uploads.queries";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

describe("useMyUploads", () => {
  it("reads GET /api/me/uploads", async () => {
    server.use(...createUploadMock({ uploads: [{ id: "u1", title: "첫 곡", durationMs: 61_000 }] }).handlers);
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>;
    const { result } = renderHook(() => useMyUploads(), { wrapper });
    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(result.current.data?.items).toMatchObject([{ id: "u1", title: "첫 곡", durationMs: 61_000, lyricsKind: "NONE" }]);
  });
});
