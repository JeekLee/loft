// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { createFriendsMock } from "@/shared/api/mocks";
import { FriendSettingsSection } from "./FriendSettingsSection";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); });
afterAll(() => server.close());
it("optimistically changes the toggle then rolls back a failed PUT with inline error", async () => {
  let reject!: () => void;
  const pending = new Promise<void>((resolve) => { reject = resolve; });
  server.use(http.put("*/api/me/friend-settings", async () => { await pending; return HttpResponse.json({ code: "COM-500" }, { status: 500 }); }), ...createFriendsMock().handlers);
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><FriendSettingsSection /></QueryClientProvider>);
  const toggle = await screen.findByRole("switch");
  await waitFor(() => expect((toggle as HTMLInputElement).disabled).toBe(false));
  expect((toggle as HTMLInputElement).checked).toBe(true);
  fireEvent.click(toggle);
  await waitFor(() => expect((toggle as HTMLInputElement).checked).toBe(false));
  reject();
  expect(await screen.findByRole("alert")).toBeTruthy();
  await waitFor(() => expect((toggle as HTMLInputElement).checked).toBe(true));
});
