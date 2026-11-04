// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { cleanup, render, screen } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { createIdentityMock, type MockViewer, mockViewers } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { Providers } from "./providers";
import { routes } from "./router";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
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
  it("serves the login placeholder at /login", async () => {
    renderApp("/login", null);

    expect(await screen.findByRole("heading", { name: t("login.title") })).toBeTruthy();
  });

  it("serves the onboarding placeholder at /onboarding", async () => {
    renderApp("/onboarding", mockViewers.pendingOnboarding());

    expect(await screen.findByRole("heading", { name: t("onboarding.title") })).toBeTruthy();
  });

  it("keeps the M0 home at /", async () => {
    renderApp("/", mockViewers.onboarded());

    expect(await screen.findByRole("heading", { level: 1, name: t("app.shortName") })).toBeTruthy();
  });

  it("serves the settings placeholder at /settings", async () => {
    renderApp("/settings", mockViewers.onboarded());

    expect(await screen.findByRole("heading", { name: t("settings.title") })).toBeTruthy();
  });

  it("sends unknown paths home", async () => {
    const router = renderApp("/nope", mockViewers.onboarded());

    expect(await screen.findByRole("heading", { level: 1, name: t("app.shortName") })).toBeTruthy();
    expect(router.state.location.pathname).toBe("/");
  });
});
