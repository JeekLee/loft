// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import type { Viewer } from "@/entities/viewer";
import { createIdentityMock, mockErrorResponse, mockViewers } from "@/shared/api/mocks";

import type { GuardAccess } from "../model/guard";
import { AuthGuard } from "./AuthGuard";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
});
afterAll(() => server.close());

const page = (name: string) => <p>{name}</p>;

function renderAt(path: string) {
  const guarded = (access: GuardAccess, routePath: string) => ({
    element: <AuthGuard access={access} />,
    children: [{ path: routePath, element: page(routePath) }],
  });
  const router = createMemoryRouter(
    [guarded("guest", "/login"), guarded("onboarding", "/onboarding"), guarded("member", "/"), guarded("member", "/settings")],
    { initialEntries: [path] },
  );
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  );
  return router;
}

function given(viewer: Viewer | null) {
  server.use(...createIdentityMock({ viewer }).handlers);
}

describe("AuthGuard", () => {
  it.each(["/", "/settings", "/onboarding"])("sends a logged-out visitor of %s to /login", async (path) => {
    given(null);
    const router = renderAt(path);

    expect(await screen.findByText("/login")).toBeTruthy();
    expect(router.state.location.pathname).toBe("/login");
  });

  it.each(["/", "/settings"])("sends a viewer without a nickname from %s to /onboarding", async (path) => {
    given(mockViewers.pendingOnboarding());
    const router = renderAt(path);

    expect(await screen.findByText("/onboarding")).toBeTruthy();
    expect(router.state.location.pathname).toBe("/onboarding");
  });

  it.each(["/", "/settings"])("lets an onboarded viewer into %s", async (path) => {
    given(mockViewers.onboarded());
    renderAt(path);

    expect(await screen.findByText(path)).toBeTruthy();
  });

  it("sends an onboarded viewer away from /onboarding to /", async () => {
    given(mockViewers.onboarded());
    const router = renderAt("/onboarding");

    expect(await screen.findByText("/")).toBeTruthy();
    expect(router.state.location.pathname).toBe("/");
  });

  it("sends a logged-in viewer away from /login", async () => {
    given(mockViewers.onboarded());
    const router = renderAt("/login");

    expect(await screen.findByText("/")).toBeTruthy();
    expect(router.state.location.pathname).toBe("/");
  });

  it("sends a logged-in viewer without a nickname from /login to /onboarding", async () => {
    given(mockViewers.pendingOnboarding());
    renderAt("/login");

    expect(await screen.findByText("/onboarding")).toBeTruthy();
  });

  it("shows the logged-out visitor /login", async () => {
    given(null);
    renderAt("/login");

    expect(await screen.findByText("/login")).toBeTruthy();
  });

  it("shows an error instead of the page when the viewer cannot be loaded", async () => {
    server.use(mockErrorResponse("get", "/api/me", 500, "COM-500"));
    renderAt("/");

    expect(await screen.findByRole("alert")).toBeTruthy();
    expect(screen.queryByText("/")).toBeNull();
  });
});
