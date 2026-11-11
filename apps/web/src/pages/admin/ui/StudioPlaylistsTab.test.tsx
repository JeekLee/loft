// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { createStudioPlaylistMock } from "@/shared/api/mocks";
import { StudioPlaylistsTab } from "./StudioPlaylistsTab";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterAll(() => server.close());
afterEach(() => { cleanup(); server.resetHandlers(); });
it("flags an empty public studio and selects its editor", async () => {
  server.use(...createStudioPlaylistMock({ publicStudios: [{ studioId: "p", name: "Public" }] }).handlers);
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><StudioPlaylistsTab /></QueryClientProvider>);
  expect(await screen.findByText("0곡 · 비어 있음")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: /Public/ }));
  expect(await screen.findByRole("heading", { name: "Public" })).toBeTruthy();
  expect(await screen.findByRole("button", { name: "+ 곡 추가" })).toBeTruthy();
});
