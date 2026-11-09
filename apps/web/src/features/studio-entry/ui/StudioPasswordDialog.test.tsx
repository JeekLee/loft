// @vitest-environment jsdom
import { type ClientMessage, StudioSlotState } from "@loft/protocol";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { StudioPasswordDialog } from "./StudioPasswordDialog";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

afterEach(cleanup);

function setup() {
  const sent: ClientMessage[] = [];
  const world = createWorld({ now: () => 0 });
  world.connected((message) => sent.push(message));
  world.receive(
    m.snapshot({
      floorId: "2",
      seq: 1,
      selfUserId: "u1",
      presences: [{ userId: "u1" }],
      slots: [{ slot: 2, state: StudioSlotState.LOCKED, name: "비밀 작업실", studioId: "s-secret" }],
    }),
  );
  render(
    <WorldProvider world={world}>
      <StudioPasswordDialog />
    </WorldProvider>,
  );
  return { world, sent, last: () => sent.at(-1) };
}

/** The door was used and the server answered "locked". */
function askedForPassword() {
  const ctx = setup();
  act(() => ctx.world.useDoor("studio:2"));
  expect(screen.queryByRole("dialog")).toBeNull();
  act(() => ctx.world.receive(m.error("STU-002")));
  return ctx;
}

const input = () => screen.getByLabelText(t("world.studio.password.label")) as HTMLInputElement;
const submit = () => screen.getByRole("button", { name: t("world.studio.password.submit") });

describe("StudioPasswordDialog", () => {
  it("opens on STU-002 for the studio at that door and sends the password with EnterStudio", () => {
    const { last } = askedForPassword();
    expect(screen.getByRole("dialog", { name: t("world.studio.password.title", { name: "비밀 작업실" }) })).toBeTruthy();
    expect(input().type).toBe("password");
    expect(submit().hasAttribute("disabled")).toBe(true);

    fireEvent.change(input(), { target: { value: "1234" } });
    fireEvent.click(submit());
    expect(last()?.body).toMatchObject({ case: "enterStudio", value: { studioId: "s-secret", password: "1234" } });
    expect(screen.getByRole("button", { name: t("world.studio.password.pending") }).getAttribute("aria-disabled")).toBe("true");
  });

  it.each([
    ["STU-003", "world.studio.error.wrongPassword"],
    ["STU-004", "world.studio.error.tooManyAttempts"],
  ] as const)("shows %s in the dialog and lets you try again", (code, key) => {
    const { world, sent } = askedForPassword();
    fireEvent.change(input(), { target: { value: "0000" } });
    fireEvent.submit(input().form!);
    act(() => world.receive(m.error(code)));
    expect(screen.getByRole("alert").textContent).toBe(t(key));
    expect(world.store.getState().notice?.code).toBe(code);
    // The sent password was cleared: type again.
    expect(input().value).toBe("");
    fireEvent.change(input(), { target: { value: "1111" } });
    fireEvent.submit(input().form!);
    expect(sent.filter((s) => s.body.case === "enterStudio")).toHaveLength(3);
  });

  it("cancel closes it and forgets the attempt", () => {
    const { world } = askedForPassword();
    fireEvent.click(screen.getByRole("button", { name: t("world.studio.password.cancel") }));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(world.store.getState().entry).toBeNull();
  });

  it("closes once the studio lets you in", () => {
    const { world } = askedForPassword();
    act(() =>
      world.receive(
        m.studioEntered({
          studio: { studioId: "s-secret", name: "비밀 작업실", locked: true, slot: 2 },
          seq: 1,
          selfUserId: "u1",
          presences: [{ userId: "u1" }],
        }),
      ),
    );
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("controls are at least 40 px tall (touch)", () => {
    askedForPassword();
    for (const element of [input(), submit(), screen.getByRole("button", { name: t("world.studio.password.cancel") })]) {
      expect(element.className).toContain("min-h-10");
    }
  });

  it("clears the typed password once sent, and Cancel waits for the pending reply (review S6 M1, M4)", () => {
    const { world } = askedForPassword();
    fireEvent.change(input(), { target: { value: "0000" } });
    fireEvent.submit(input().form!);
    expect(input().value).toBe("");
    expect(document.activeElement).toBe(input());
    const cancel = screen.getByRole("button", { name: t("world.studio.password.cancel") });
    expect(cancel.getAttribute("aria-disabled")).toBe("true");
    fireEvent.click(cancel);
    expect(screen.getByRole("dialog")).toBeTruthy();
    act(() => world.receive(m.error("STU-003")));
    expect(cancel.getAttribute("aria-disabled")).toBe("false");
    fireEvent.click(cancel);
    expect(screen.queryByRole("dialog")).toBeNull();
  });
});

it("keeps only its cancel action and Escape closes the password dialog", () => {
  askedForPassword();
  expect(screen.getAllByRole("button", { name: /^(취소|닫기)$/ })).toHaveLength(1);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(screen.queryByRole("dialog")).toBeNull();
});

it.each(["루프탑 작업실", "민트의 작업실"])("visit mode uses owner/studio once for %s and resends only the friend id", name => {
  const { world, last } = setup();
  const visit = { userId: "friend", owner: "민트", name, floorNumber: 3 };
  act(() => { world.visitFriendStudio(visit); world.receive(m.error("STU-002")); });
  const title = name.startsWith("민트의") ? name : `민트의 ${name}`;
  expect(screen.getByRole("dialog", { name: title })).toBeTruthy();
  expect(screen.getByText("3F · 잠겨 있어요")).toBeTruthy();
  expect(screen.getByText("친구라도 비밀번호를 알아야 들어갈 수 있어요. 맞으면 바로 작업실 안으로 들어가요.")).toBeTruthy();
  fireEvent.change(input(), { target: { value: "wrong" } }); fireEvent.submit(input().form!);
  expect(last()?.body).toMatchObject({ case: "visitFriendStudio", value: { friendUserId: "friend", password: "wrong" } });
  act(() => world.receive(m.error("STU-003")));
  expect(screen.getByRole("alert").textContent).toBe(t("world.studio.error.wrongPassword"));
  fireEvent.change(input(), { target: { value: "right" } }); fireEvent.submit(input().form!);
  act(() => world.receive(m.studioEntered({ studio: { studioId: "s-visit", name }, selfUserId: "u1", seq: 1, presences: [{ userId: "u1" }] })));
  expect(screen.queryByRole("dialog")).toBeNull(); world.dispose();
});
