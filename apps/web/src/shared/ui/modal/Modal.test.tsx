// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { t } from "@/shared/lib/i18n";

import { Modal } from "./Modal";

afterEach(cleanup);

const text = { open: "open", title: "제목", first: "first", last: "last" };

function Harness({ onClose = () => {} }: { onClose?: () => void }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <main data-testid="page">
        <button type="button" onClick={() => setOpen(true)}>
          {text.open}
        </button>
      </main>
      {open ? (
        <Modal
          title={text.title}
          onClose={() => {
            onClose();
            setOpen(false);
          }}
        >
          <button type="button">{text.first}</button>
          <button type="button">{text.last}</button>
        </Modal>
      ) : null}
    </>
  );
}

const open = () => {
  const trigger = screen.getByRole("button", { name: "open" });
  trigger.focus();
  fireEvent.click(trigger);
  return trigger;
};

describe("Modal", () => {
  it("is a labelled modal dialog and makes the page behind it inert", () => {
    render(<Harness />);
    open();

    const dialog = screen.getByRole("dialog", { name: "제목" });
    expect(dialog.getAttribute("aria-modal")).toBe("true");
    // The app root behind the dialog can't be focused, clicked or read (review M1 U7 M8).
    const page = screen.getByTestId("page").closest("body > div") as HTMLElement;
    expect(page.hasAttribute("inert")).toBe(true);
    expect(dialog.closest("[inert]")).toBeNull();
  });

  it("moves focus in, keeps Tab inside, and restores focus on close", () => {
    const onClose = vi.fn();
    render(<Harness onClose={onClose} />);
    const trigger = open();

    const first = screen.getByRole("button", { name: "first" });
    const last = screen.getByRole("button", { name: "last" });
    const close = screen.getByRole("button", { name: t("common.close") });
    expect(document.activeElement).toBe(first);

    // Tab order: first, last, close (close is the last focusable element).
    close.focus();
    fireEvent.keyDown(close, { key: "Tab" });
    expect(document.activeElement).toBe(first);
    fireEvent.keyDown(first, { key: "Tab", shiftKey: true });
    expect(document.activeElement).toBe(close);
    void last;

    fireEvent.keyDown(document.activeElement!, { key: "Escape" });
    expect(onClose).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(document.activeElement).toBe(trigger);
    expect((screen.getByTestId("page").closest("body > div") as HTMLElement).hasAttribute("inert")).toBe(false);
  });

  it("closes on a backdrop click but not on a click inside", () => {
    const onClose = vi.fn();
    render(<Harness onClose={onClose} />);
    open();

    fireEvent.mouseDown(screen.getByRole("button", { name: "first" }));
    expect(onClose).not.toHaveBeenCalled();
    fireEvent.mouseDown(screen.getByTestId("modal-backdrop"));
    expect(onClose).toHaveBeenCalledTimes(1);
  });
});

it("stacks a nested settings modal above GameWindow and restores its focus", async () => {
  const { GameWindow } = await import("@/shared/ui/window");
  const { tokens } = await import("@/shared/ui/tokens");
  const closeWindow = vi.fn();
  render(<GameWindow title={text.title} onClose={closeWindow}><Harness /></GameWindow>);
  const trigger = open();
  const backdrop = screen.getByTestId("modal-backdrop");
  expect(Number(backdrop.style.zIndex)).toBeGreaterThan(tokens.layer.window);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(screen.queryByTestId("modal-backdrop")).toBeNull();
  expect(closeWindow).not.toHaveBeenCalled();
  expect(document.activeElement).toBe(trigger);
  expect(screen.getByRole("dialog")).toBeTruthy();
});
