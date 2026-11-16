// @vitest-environment jsdom
import { act, cleanup, render } from "@testing-library/react";
import { useState } from "react";
import { afterEach, expect, it, vi } from "vitest";
import { OverlayPanel } from "./OverlayPanel";

const layout = vi.hoisted(() => ({ value: "desktop" as "desktop" | "portrait", listeners: new Set<() => void>() }));
vi.mock("@/shared/lib/media", async importOriginal => {
  const { useSyncExternalStore } = await import("react");
  return {
    ...await importOriginal<object>(),
    usePhoneLayout: () => useSyncExternalStore(listener => { layout.listeners.add(listener); return () => layout.listeners.delete(listener); }, () => layout.value),
  };
});
const setLayout = (value: "desktop" | "portrait") => act(() => { layout.value = value; layout.listeners.forEach(listener => listener()); });

afterEach(() => { cleanup(); layout.value = "desktop"; });

const text = { open: "✉", title: "쪽지함", close: "닫기", nested: "새 쪽지", report: "신고", reportTitle: "신고하기", send: "보내기" };
const ids = { title: "t", nested: "n", report: "r" };

function Harness() {
  const [open, setOpen] = useState(false);
  const [inner, setInner] = useState(false);
  return <>
    <button type="button" onClick={() => setOpen(true)}>{text.open}</button>
    {open ? <OverlayPanel labelledBy={ids.title} width="20rem" onClose={() => setOpen(false)}>
      <h2 id={ids.title}>{text.title}</h2>
      <button type="button" onClick={() => setOpen(false)}>{text.close}</button>
      <button type="button" onClick={() => setInner(true)}>{text.nested}</button>
      {inner ? <OverlayPanel labelledBy={ids.nested} width="10rem" onClose={() => setInner(false)}><h2 id={ids.nested}>{text.nested}</h2><button type="button">{text.send}</button></OverlayPanel> : null}
    </OverlayPanel> : null}
  </>;
}

it("FWW m7: crossing the phone breakpoint while open still returns focus to the opener on close", () => {
  const view = render(<Harness />);
  const opener = view.getByRole("button", { name: "✉" });
  opener.focus();
  act(() => opener.click());
  expect(document.activeElement?.textContent).toBe("닫기");
  setLayout("portrait");
  setLayout("desktop");
  act(() => (document.querySelector("[role=dialog] button") as HTMLButtonElement).click());
  expect(document.querySelector("[role=dialog]")).toBeNull();
  expect(document.activeElement).toBe(opener);
});

it("FWW m7: with a nested panel on top, crossing the breakpoint and closing both returns focus to the opener", () => {
  const view = render(<Harness />);
  const opener = view.getByRole("button", { name: "✉" });
  opener.focus();
  act(() => opener.click());
  act(() => view.getByRole("button", { name: "새 쪽지" }).click());
  expect(document.activeElement?.textContent).toBe("보내기");
  setLayout("portrait");
  act(() => document.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true })));
  act(() => document.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true })));
  expect(document.querySelector("[role=dialog]")).toBeNull();
  expect(document.activeElement).toBe(opener);
});

/** Like the 쪽지함 and the report dialog host: the second panel is opened from inside the first but mounted beside it. */
function SiblingHarness() {
  const [open, setOpen] = useState(false);
  const [report, setReport] = useState(false);
  return <>
    <button type="button" onClick={() => setOpen(true)}>{text.open}</button>
    {open ? <OverlayPanel labelledBy={ids.title} width="20rem" onClose={() => setOpen(false)}>
      <h2 id={ids.title}>{text.title}</h2>
      <button type="button" onClick={() => setReport(true)}>{text.report}</button>
    </OverlayPanel> : null}
    {report ? <OverlayPanel labelledBy={ids.report} width="10rem" onClose={() => setReport(false)}><h2 id={ids.report}>{text.reportTitle}</h2><button type="button">{text.send}</button></OverlayPanel> : null}
  </>;
}

it("FWW m7: crossing the breakpoint under a panel opened beside it never loses the return targets", () => {
  const view = render(<SiblingHarness />);
  const opener = view.getByRole("button", { name: "✉" });
  opener.focus();
  act(() => opener.click());
  const reportButton = view.getByRole("button", { name: "신고" });
  act(() => reportButton.click());
  expect(document.activeElement?.textContent).toBe("보내기");
  setLayout("portrait");
  const escape = () => act(() => document.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true })));
  escape();
  expect(document.activeElement).toBe(reportButton);
  escape();
  expect(document.querySelector("[role=dialog]")).toBeNull();
  expect(document.activeElement).toBe(opener);
});

it("FWW m7: crossing the breakpoint keeps focus where it was inside the panel (no jump to the first control)", () => {
  const view = render(<Harness />);
  const opener = view.getByRole("button", { name: "✉" });
  opener.focus();
  act(() => opener.click());
  const second = view.getByRole("button", { name: "새 쪽지" });
  second.focus();
  setLayout("portrait");
  expect(document.querySelector("[data-phone-sheet]")).not.toBeNull();
  expect(document.activeElement).toBe(second);
  setLayout("desktop");
  expect(document.activeElement).toBe(second);
  act(() => document.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true })));
  expect(document.activeElement).toBe(opener);
});

it("FWW m7: phone Back follows the breakpoint without re-registering the panel", async () => {
  const view = render(<Harness />);
  act(() => view.getByRole("button", { name: "✉" }).click());
  await act(async () => { await Promise.resolve(); });
  expect(history.state?.loftOverlay).toBeUndefined();
  setLayout("portrait");
  await act(async () => { await Promise.resolve(); });
  expect(history.state?.loftOverlay).toBeTruthy();
  await act(async () => {
    const popped = new Promise(resolve => window.addEventListener("popstate", resolve, { once: true }));
    history.back();
    await popped;
  });
  expect(document.querySelector("[role=dialog]")).toBeNull();
});
