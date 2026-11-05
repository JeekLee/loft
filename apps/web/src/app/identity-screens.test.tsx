// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";

import {
  createIdentityMock,
  createStudioMock,
  type IdentityMockOptions,
  mockErrorResponse,
  mockViewers,
} from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { Providers } from "./providers";
import { routes } from "./router";


const server = setupServer();
const requests: string[] = [];

beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" });
  server.events.on("request:start", ({ request }) => {
    requests.push(`${request.method} ${new URL(request.url).pathname}`);
  });
});
beforeEach(() => {
  // jsdom has no 2d canvas; the avatar preview just draws nothing.
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue(null);
});
afterEach(() => {
  cleanup();
  server.resetHandlers();
  requests.length = 0;
  vi.restoreAllMocks();
});
afterAll(() => server.close());

function renderApp(path: string, options: IdentityMockOptions) {
  const mock = createIdentityMock(options);
  // Home and settings also read the viewer's studio (M4).
  server.use(...mock.handlers, ...createStudioMock().handlers);
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <Providers queryClient={queryClient} createRealtimeClient={null}>
      <RouterProvider router={router} />
    </Providers>,
  );
  return { mock, router, queryClient };
}

const home = () => screen.findByRole("region", { name: t("world.map.region") });
const avatarStep = () => screen.findByRole("heading", { level: 1, name: t("onboarding.avatar.title") });
const loginTitle = () => screen.findByRole("heading", { level: 1, name: t("app.name") });

async function nicknameInput(label: string = t("nickname.label")) {
  return (await screen.findByRole("textbox", { name: label })) as HTMLInputElement;
}
const renameInput = () => nicknameInput(t("settings.nickname.newName"));

function type(input: HTMLInputElement, value: string) {
  fireEvent.change(input, { target: { value } });
}

const limits = { min: 2, max: 12 };

/** Texts of the rendered display names (`DisplayName` styles name and tag separately). */
const displayNames = () => [...document.querySelectorAll("[data-display-name]")].map((el) => el.textContent);

describe("onboarding", () => {
  const pending = { viewer: mockViewers.pendingOnboarding(), nextTag: "0427" };

  it("shows the remaining characters as you type", async () => {
    renderApp("/onboarding", pending);
    const input = await nicknameInput();

    expect(screen.getByText(t("nickname.remaining", { count: 12 }))).toBeTruthy();
    type(input, "루나");
    expect(screen.getByText(t("nickname.remaining", { count: 10 }))).toBeTruthy();
    type(input, "가나다라마바사아자차카타파하");
    expect(screen.getByText(t("nickname.over", { count: 2 }))).toBeTruthy();
  });

  it.each([
    ["a", "tooShort"],
    ["가나다라마바사아자차카타파", "tooLong"],
    ["루나!", "invalidCharacters"],
    ["Admin", "reserved"],
  ] as const)("explains %j live (%s) and does not send it", async (value, issue) => {
    renderApp("/onboarding", pending);
    const input = await nicknameInput();

    type(input, value);
    expect(screen.getByText(t(`nickname.issue.${issue}`, limits))).toBeTruthy();
    expect(input.getAttribute("aria-invalid")).toBe("true");

    fireEvent.click(screen.getByRole("button", { name: t("onboarding.submit") }));
    // Positive signals of a blocked submit: focus back on the input, the message still shown,
    // the button not saving.
    await waitFor(() => expect(document.activeElement).toBe(input));
    expect(screen.getByText(t(`nickname.issue.${issue}`, limits))).toBeTruthy();
    expect(screen.getByRole("button", { name: t("onboarding.submit") })).toBeTruthy();
    expect(screen.queryByText(t("nickname.saving"))).toBeNull();
    expect(requests).not.toContain("PUT /api/me/nickname");
  });

  it.each([
    ["IDN-001", 400, t("nickname.error.invalid", limits)],
    ["IDN-002", 400, t("nickname.issue.reserved")],
    ["IDN-003", 409, t("nickname.error.tagsExhausted")],
    ["COM-500", 500, t("nickname.error.failed")],
  ] as const)("shows the server's %s as a message", async (code, status, message) => {
    renderApp("/onboarding", pending);
    server.use(mockErrorResponse("put", "/api/me/nickname", status, code));
    const input = await nicknameInput();

    type(input, "루나");
    fireEvent.click(screen.getByRole("button", { name: t("onboarding.submit") }));

    expect(await screen.findByText(message)).toBeTruthy();
    expect(screen.getByRole("alert").textContent).toBe(message);
  });

  it("maps a 409 IDN-003 from the stateful mock (all tags of the name taken)", async () => {
    renderApp("/onboarding", { ...pending, exhaustedNames: ["루나"] });
    type(await nicknameInput(), "루나");
    fireEvent.click(screen.getByRole("button", { name: t("onboarding.submit") }));

    expect(await screen.findByText(t("nickname.error.tagsExhausted"))).toBeTruthy();
  });

  it("shows the server's name#tag after saving, then the avatar step, then goes home", async () => {
    const { mock, router } = renderApp("/onboarding", pending);
    type(await nicknameInput(), "  루  나 ");
    fireEvent.click(screen.getByRole("button", { name: t("onboarding.submit") }));

    expect(await screen.findByText(t("onboarding.saved.lead"))).toBeTruthy();
    expect(displayNames()).toEqual(["루 나#0427"]);
    expect(mock.viewer?.nickname?.display).toBe("루 나#0427");
    expect(mock.viewer?.onboarding).toBe("AVATAR");
    expect(router.state.location.pathname).toBe("/onboarding");

    fireEvent.click(screen.getByRole("button", { name: t("onboarding.saved.next") }));
    expect(await avatarStep()).toBeTruthy();
    expect(router.state.location.pathname).toBe("/onboarding");

    fireEvent.click(await screen.findByRole("radio", { name: t("avatar.accessory.beanie") }));
    fireEvent.click(screen.getByRole("button", { name: t("onboarding.avatar.submit") }));
    expect(await home()).toBeTruthy();
    expect(router.state.location.pathname).toBe("/");
    expect(mock.viewer).toMatchObject({ onboarding: "COMPLETE", avatar: { accessory: "beanie" } });
    expect(requests).toContain("PUT /api/me/avatar");
  });
});

describe("onboarding: avatar step", () => {
  const avatarPending = { viewer: mockViewers.pendingAvatar({ name: "루나", tag: "1234" }) };

  it.each(["/", "/settings", "/onboarding", "/login"])(
    "a viewer with a nickname but no avatar (e.g. an M1 user) lands on the avatar step from %s",
    async (path) => {
      const { router } = renderApp(path, avatarPending);

      expect(await avatarStep()).toBeTruthy();
      expect(router.state.location.pathname).toBe("/onboarding");
      expect(screen.queryByRole("textbox", { name: t("nickname.label") })).toBeNull();
      expect(displayNames()).toContain("루나#1234");
    },
  );

  it("a fully onboarded viewer is sent home from /onboarding", async () => {
    const { router } = renderApp("/onboarding", { viewer: mockViewers.onboarded() });

    expect(await home()).toBeTruthy();
    expect(router.state.location.pathname).toBe("/");
  });

  it("starts from the manifest default and stays on the step with a message when saving fails", async () => {
    const { router } = renderApp("/onboarding", avatarPending);
    await avatarStep();
    expect(((await screen.findByRole("radio", { name: t("avatar.hair.style.short") })) as HTMLInputElement).checked).toBe(true);
    server.use(mockErrorResponse("put", "/api/me/avatar", 400, "IDN-006"));
    fireEvent.click(screen.getByRole("button", { name: t("onboarding.avatar.submit") }));

    expect((await screen.findByRole("alert")).textContent).toBe(t("avatar.error.unknownOption"));
    expect(router.state.location.pathname).toBe("/onboarding");
  });
});

describe("settings", () => {
  const onboarded = { viewer: mockViewers.onboarded({ name: "루나", tag: "1234" }) };

  it("shows the current name#tag and the signed-in email", async () => {
    renderApp("/settings", onboarded);

    expect(await screen.findByRole("dialog", { name: t("settingsWindow.title") })).toBeTruthy();
    expect(displayNames()).toContain("루나#1234");
    expect((await renameInput()).value).toBe("루나");
    fireEvent.click(screen.getByRole("tab", { name: t("settingsWindow.account") }));
    expect(screen.getByText(t("settings.account.signedInAs", { email: "luna@example.com" }))).toBeTruthy();
  });

  it("renames and keeps the tag the server kept", async () => {
    const { mock } = renderApp("/settings", onboarded);
    type(await renameInput(), "별빛");
    fireEvent.click(screen.getByRole("button", { name: t("settings.nickname.submit") }));

    expect(await screen.findByText(t("settings.nickname.renamed", { display: "별빛#1234" }))).toBeTruthy();
    expect(displayNames()).toContain("별빛#1234");
    expect(mock.viewer?.nickname?.display).toBe("별빛#1234");
  });

  it("changes the avatar any time: starts from the current look, saves, says so", async () => {
    const { mock } = renderApp("/#my-uploads", {
      viewer: { ...mockViewers.onboarded(), avatar: { ...mockViewers.onboarded().avatar!, outfit: "hoodie" } },
    });
    fireEvent.click(await screen.findByRole("tab", { name: t("inventory.avatar") }));
    const section = screen.getByRole("dialog", { name: t("inventory.title") });
    expect(((await within(section).findByRole("radio", { name: t("avatar.outfit.hoodie") })) as HTMLInputElement).checked).toBe(
      true,
    );

    fireEvent.click(within(section).getByRole("radio", { name: t("avatar.outfit.puffer") }));
    fireEvent.click(within(section).getByRole("button", { name: t("settings.avatar.submit") }));

    expect(await within(section).findByText(t("settings.avatar.saved"))).toBeTruthy();
    expect(mock.viewer?.avatar?.outfit).toBe("puffer");
    expect(mock.viewer?.onboarding).toBe("COMPLETE");
  });

  it("clears 'saved' as soon as the look changes again (review M3)", async () => {
    renderApp("/#my-uploads", onboarded);
    fireEvent.click(await screen.findByRole("tab", { name: t("inventory.avatar") }));
    const section = screen.getByRole("dialog", { name: t("inventory.title") });
    fireEvent.click(await within(section).findByRole("radio", { name: t("avatar.outfit.puffer") }));
    fireEvent.click(within(section).getByRole("button", { name: t("settings.avatar.submit") }));
    expect(await within(section).findByText(t("settings.avatar.saved"))).toBeTruthy();

    fireEvent.click(await within(section).findByRole("radio", { name: t("avatar.outfit.jacket") }));

    expect(within(section).queryByText(t("settings.avatar.saved"))).toBeNull();
  });

  it("follows a refetched look from elsewhere (e.g. another tab) instead of keeping the old choice (review M4)", async () => {
    const { queryClient } = renderApp("/#my-uploads", onboarded);
    fireEvent.click(await screen.findByRole("tab", { name: t("inventory.avatar") }));
    const section = screen.getByRole("dialog", { name: t("inventory.title") });
    expect(((await within(section).findByRole("radio", { name: t("avatar.outfit.tee") })) as HTMLInputElement).checked).toBe(true);

    act(() =>
      queryClient.setQueryData(["viewer"], {
        ...mockViewers.onboarded(),
        avatar: { ...mockViewers.onboarded().avatar!, outfit: "sweater" },
      }),
    );

    await waitFor(async () =>
      expect(((await within(section).findByRole("radio", { name: t("avatar.outfit.sweater") })) as HTMLInputElement).checked).toBe(
        true,
      ),
    );
  });

  it("shows avatar save errors in the settings section", async () => {
    renderApp("/#my-uploads", onboarded);
    fireEvent.click(await screen.findByRole("tab", { name: t("inventory.avatar") }));
    const section = screen.getByRole("dialog", { name: t("inventory.title") });
    server.use(mockErrorResponse("put", "/api/me/avatar", 500, "COM-500"));
    fireEvent.click(await within(section).findByRole("button", { name: t("settings.avatar.submit") }));

    expect((await within(section).findByRole("alert")).textContent).toBe(t("avatar.error.failed"));
  });

  it("shows rename errors in the same form", async () => {
    renderApp("/settings", onboarded);
    type(await renameInput(), "관 리 자");

    expect(screen.getByText(t("nickname.issue.reserved"))).toBeTruthy();
  });

  it("logs out and lands on /login", async () => {
    const { mock, router, queryClient } = renderApp("/settings?tab=account", onboarded);
    fireEvent.click(await screen.findByRole("button", { name: t("logout.button") }));

    expect(await loginTitle()).toBeTruthy();
    expect(router.state.location.pathname).toBe("/login");
    expect(requests).toContain("POST /api/logout");
    expect(mock.viewer).toBeNull();
    expect(queryClient.getQueryData(["viewer"])).toBeNull();
  });

  it("asks before deleting the account, with irreversible wording; cancel keeps it", async () => {
    const { mock } = renderApp("/settings?tab=account", onboarded);
    const trigger = await screen.findByRole("button", { name: t("deleteAccount.button") });
    fireEvent.click(trigger);

    const dialog = screen.getByRole("alertdialog", { name: t("deleteAccount.dialog.title") });
    expect(dialog.getAttribute("aria-modal")).toBe("true");
    expect(within(dialog).getByText(t("deleteAccount.dialog.body", { display: "루나#1234" }))).toBeTruthy();
    // The safe choice has focus.
    expect(document.activeElement).toBe(within(dialog).getByRole("button", { name: t("deleteAccount.dialog.cancel") }));

    fireEvent.click(within(dialog).getByRole("button", { name: t("deleteAccount.dialog.cancel") }));
    expect(screen.queryByRole("alertdialog")).toBeNull();
    expect(document.activeElement).toBe(trigger);
    expect(requests).not.toContain("DELETE /api/me");
    expect(mock.viewer).not.toBeNull();
  });

  it("closes the dialog with Escape", async () => {
    renderApp("/settings?tab=account", onboarded);
    fireEvent.click(await screen.findByRole("button", { name: t("deleteAccount.button") }));

    fireEvent.keyDown(screen.getByRole("alertdialog"), { key: "Escape" });
    expect(screen.queryByRole("alertdialog")).toBeNull();
  });

  it("deletes the account after confirming and lands on /login", async () => {
    const { mock, router } = renderApp("/settings?tab=account", onboarded);
    fireEvent.click(await screen.findByRole("button", { name: t("deleteAccount.button") }));
    const dialog = screen.getByRole("alertdialog");
    fireEvent.click(within(dialog).getByRole("button", { name: t("deleteAccount.dialog.confirm") }));

    expect(await loginTitle()).toBeTruthy();
    expect(router.state.location.pathname).toBe("/login");
    expect(requests).toContain("DELETE /api/me");
    expect(mock.viewer).toBeNull();
  });

  it("does not pass off an expired session as a deletion: /login says nothing was deleted", async () => {
    const { mock, router } = renderApp("/settings?tab=account", onboarded);
    server.use(mockErrorResponse("delete", "/api/me", 401, "COM-401"));
    fireEvent.click(await screen.findByRole("button", { name: t("deleteAccount.button") }));
    fireEvent.click(
      within(screen.getByRole("alertdialog")).getByRole("button", { name: t("deleteAccount.dialog.confirm") }),
    );

    expect(await loginTitle()).toBeTruthy();
    expect(router.state.location.pathname).toBe("/login");
    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain(t("login.notice.deleteSessionExpired.title"));
    expect(alert.textContent).toContain(t("login.notice.deleteSessionExpired.body"));
    // The account still exists on the server.
    expect(mock.viewer).not.toBeNull();
  });

  it("keeps the dialog open with an error when deleting fails", async () => {
    renderApp("/settings?tab=account", onboarded);
    server.use(mockErrorResponse("delete", "/api/me", 500, "COM-500"));
    fireEvent.click(await screen.findByRole("button", { name: t("deleteAccount.button") }));
    fireEvent.click(
      within(screen.getByRole("alertdialog")).getByRole("button", { name: t("deleteAccount.dialog.confirm") }),
    );

    await waitFor(() => {
      expect(within(screen.getByRole("alertdialog")).getByRole("alert").textContent).toBe(
        t("deleteAccount.dialog.failed"),
      );
    });
  });

  it("links back home", async () => {
    const { router } = renderApp("/settings?tab=account", onboarded);
    fireEvent.click(await screen.findByRole("button", { name: t("common.close") }));

    expect(await home()).toBeTruthy();
    expect(router.state.location.pathname).toBe("/");
  });
});
