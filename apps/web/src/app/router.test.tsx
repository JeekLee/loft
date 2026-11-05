// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { openInventory, closeInventory, closeSettings } from "@/features/game-shell";
import { createIdentityMock, type MockViewer, mockViewers } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { Providers } from "./providers";
import { routes } from "./router";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  closeInventory();
  closeSettings();
  server.resetHandlers();
});
afterAll(() => server.close());

function renderApp(path: string, viewer: MockViewer | null) {
  server.use(...createIdentityMock({ viewer }).handlers);
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <Providers queryClient={queryClient} createRealtimeClient={null}>
      <RouterProvider router={router} />
    </Providers>,
  );
  return router;
}

describe("app routes", () => {
  it("serves the login page at /login", async () => {
    renderApp("/login", null);

    expect(await screen.findByRole("heading", { level: 1, name: t("app.name") })).toBeTruthy();
  });

  it("serves the onboarding page at /onboarding", async () => {
    renderApp("/onboarding", mockViewers.pendingOnboarding());

    expect(await screen.findByRole("heading", { name: t("onboarding.title") })).toBeTruthy();
  });

  it("keeps the home at /", async () => {
    renderApp("/", mockViewers.onboarded());

    expect(await screen.findByRole("region", { name: t("world.map.region") })).toBeTruthy();
  });

  it("opens the settings window at /settings", async () => {
    renderApp("/settings", mockViewers.onboarded());

    expect(await screen.findByRole("heading", { name: t("settingsWindow.title") })).toBeTruthy();
  });

  it("sends unknown paths home", async () => {
    const router = renderApp("/nope", mockViewers.onboarded());

    expect(await screen.findByRole("region", { name: t("world.map.region") })).toBeTruthy();
    expect(router.state.location.pathname).toBe("/");
  });
});


it("hands settings to inventory, leaves its route, and lets the gear reopen settings", async () => {
  const router = renderApp("/", mockViewers.onboarded());
  const gear = await screen.findByRole("link", { name: t("settingsWindow.title") });
  fireEvent.click(gear);
  expect(await screen.findByRole("dialog", { name: t("settingsWindow.title") })).toBeTruthy();
  act(() => openInventory("avatar"));
  await waitFor(() => expect(router.state.location.pathname).toBe("/"));
  expect(screen.queryByRole("dialog", { name: t("settingsWindow.title") })).toBeNull();
  expect(screen.getAllByRole("dialog")).toHaveLength(1);
  act(() => closeInventory());
  fireEvent.click(gear);
  expect(await screen.findByRole("dialog", { name: t("settingsWindow.title") })).toBeTruthy();
  expect(router.state.location.pathname).toBe("/settings");
});

it.each(["/#my-uploads", "/settings#my-uploads"])("opens inventory instead of settings at %s", async (path) => {
  const router = renderApp(path, mockViewers.onboarded());
  const inventory = await screen.findByRole("dialog", { name: t("inventory.title") });
  expect(inventory).toBeTruthy();
  await waitFor(() => expect(router.state.location.pathname).toBe("/"));
  expect(screen.queryByRole("dialog", { name: t("settingsWindow.title") })).toBeNull();
});
