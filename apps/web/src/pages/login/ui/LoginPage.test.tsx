// @vitest-environment jsdom
import { cleanup, render, screen, within } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, describe, expect, it } from "vitest";

import { googleSignInPath } from "@/shared/config/routes";
import { t } from "@/shared/lib/i18n";

import { LoginPage } from "./LoginPage";

afterEach(cleanup);

function renderAt(url: string) {
  const router = createMemoryRouter([{ path: "/login", element: <LoginPage /> }], { initialEntries: [url] });
  render(<RouterProvider router={router} />);
}

describe("LoginPage", () => {
  it("shows the wordmark as the page title, with the product name as its accessible name", () => {
    renderAt("/login");

    const heading = screen.getByRole("heading", { level: 1 });
    expect(heading.textContent).toContain(t("app.name"));
    expect(screen.getByRole("heading", { level: 1, name: t("app.name") })).toBeTruthy();
    // The drawn wordmark is the owner line over "Loft"; no tagline or marketing line (user decision).
    const drawn = [...heading.querySelectorAll('[aria-hidden="true"]')].map((el) => el.textContent);
    expect(drawn).toEqual([t("app.owner"), t("app.shortName")]);
    expect(heading.parentElement?.querySelectorAll("p")).toHaveLength(0);
  });

  it("signs in with a full-page navigation to the Google authorization endpoint", () => {
    renderAt("/login");

    const link = screen.getByRole("link", { name: t("login.continueWithGoogle") });
    expect(link.getAttribute("href")).toBe(googleSignInPath);
    // The official G logo, decorative (the text names the action).
    const logo = link.querySelector("img");
    expect(logo?.getAttribute("alt")).toBe("");
  });

  it("shows no error on a plain visit", () => {
    renderAt("/login");

    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("explains access_denied (cancelled, or not an invited test account)", () => {
    renderAt("/login?error=access_denied");

    const alert = screen.getByRole("alert");
    expect(within(alert).getByText(t("login.error.accessDenied.title"))).toBeTruthy();
    expect(within(alert).getByText(t("login.error.accessDenied.body"))).toBeTruthy();
  });

  it.each(["/login?error", "/login?error=", "/login?error=server_error", "/login?error=invalid_token_response"])(
    "shows the generic failure for %s",
    (url) => {
      renderAt(url);

      const alert = screen.getByRole("alert");
      expect(within(alert).getByText(t("login.error.failed.title"))).toBeTruthy();
      expect(within(alert).getByText(t("login.error.failed.body"))).toBeTruthy();
    },
  );

  it("explains that an account deletion did not happen because the session had ended", () => {
    renderAt("/login?notice=delete-session-expired");

    const alert = screen.getByRole("alert");
    expect(within(alert).getByText(t("login.notice.deleteSessionExpired.title"))).toBeTruthy();
    expect(within(alert).getByText(t("login.notice.deleteSessionExpired.body"))).toBeTruthy();
  });

  it("ignores unknown notices", () => {
    renderAt("/login?notice=whatever");

    expect(screen.queryByRole("alert")).toBeNull();
  });
});
