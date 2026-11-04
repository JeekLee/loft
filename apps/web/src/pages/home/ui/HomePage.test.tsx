// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, describe, expect, it } from "vitest";

import { setViewer } from "@/entities/viewer";
import { mockViewers } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { HomePage } from "./HomePage";

afterEach(cleanup);

const page = (name: string) => <p>{name}</p>;

function renderHome() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } });
  setViewer(queryClient, mockViewers.onboarded({ name: "루나", tag: "0427" }));
  const router = createMemoryRouter(
    [
      { path: "/", element: <HomePage /> },
      { path: "/settings", element: page("settings") },
    ],
    { initialEntries: ["/"] },
  );
  render(
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  );
  return router;
}

describe("HomePage", () => {
  it("shows the viewer's name#tag top right, with the tag in primary", () => {
    renderHome();

    const link = screen.getByRole("link", { name: t("home.openSettings", { display: "루나#0427" }) });
    expect(link.textContent).toBe("루나#0427");
    expect(screen.getByText("#0427").className).toContain("text-primary");
  });

  it("opens /settings from the name", () => {
    const router = renderHome();
    const link = screen.getByRole("link", { name: t("home.openSettings", { display: "루나#0427" }) });
    expect(link.getAttribute("href")).toBe("/settings");

    fireEvent.click(link);
    expect(router.state.location.pathname).toBe("/settings");
  });
});
