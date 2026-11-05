// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { activeWindowStore, openInventory } from "@/features/game-shell";
import {
  createIdentityMock,
  createUploadMock,
  mockViewers,
} from "@/shared/api/mocks";
import { features } from "@/shared/config/features";
import { t } from "@/shared/lib/i18n";
import { tokens } from "@/shared/ui/tokens";
import { InventoryWindow, InventorySettingsAnchor } from "./InventoryWindow";
vi.mock("@/shared/config/features", () => ({
  features: { uiV2: true, playback: true },
}));
const legacyLocation = ["/settings#my-uploads"];
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
  activeWindowStore.setState({ active: null });
  Object.defineProperty(features, "uiV2", { value: true });
  vi.restoreAllMocks();
});
afterAll(() => server.close());
function setup(anchor = false) {
  server.use(
    ...createIdentityMock({ viewer: mockViewers.onboarded() }).handlers,
    ...createUploadMock({ uploads: [{ title: "first" }] }).handlers,
  );
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  render(
    <MemoryRouter initialEntries={legacyLocation}>
      <QueryClientProvider client={client}>
        {anchor ? <InventorySettingsAnchor /> : <InventoryWindow />}
      </QueryClientProvider>
    </MemoryRouter>,
  );
}
it("flag off renders no inventory even if store was open", () => {
  openInventory();
  Object.defineProperty(features, "uiV2", { value: false });
  setup();
  expect(screen.queryByRole("dialog")).toBeNull();
});
it("legacy settings upload anchor opens songs", async () => {
  setup(true);
  expect(
    await screen.findByRole("dialog", { name: t("inventory.title") }),
  ).toBeTruthy();
  expect(
    screen
      .getByRole("tab", { name: t("inventory.songs") })
      .getAttribute("aria-selected"),
  ).toBe("true");
});
it("nested editor Escape keeps inventory open and restores detail focus", async () => {
  openInventory();
  setup();
  await screen.findByRole("option");
  const edit = screen.getByRole("button", { name: t("inventory.edit") });
  edit.focus();
  fireEvent.click(edit);
  await screen.findByLabelText(t("upload.form.songTitle"));
  fireEvent.keyDown(document, { key: "Escape" });
  expect(screen.getAllByRole("dialog")).toHaveLength(1);
  expect(activeWindowStore.getState().active?.kind).toBe("inventory");
  expect(document.activeElement).toBe(edit);
});
it("avatar tab reuses the existing manifest editor and saves", async () => {
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue(null);
  openInventory("avatar");
  setup();
  const save = await screen.findByRole("button", {
    name: t("settings.avatar.submit"),
  });
  fireEvent.click(save);
  await waitFor(() =>
    expect(screen.getByRole("status").textContent).toBe(
      t("settings.avatar.saved"),
    ),
  );
});

it("scopes token-sized avatar option targets to the inventory avatar surface", async () => {
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue(null);
  openInventory("avatar");
  setup();
  const options = await screen.findAllByRole("radio");
  const surface = options[0]!.closest<HTMLElement>(".inventory-avatar");
  expect(surface).not.toBeNull();
  expect(surface?.style.getPropertyValue("--inventory-avatar-target")).toBe(tokens.target.windowControl);
  expect(options.every((option) => option.closest(".inventory-avatar") === surface)).toBe(true);
});
