// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { afterEach, expect, it } from "vitest";
import { t } from "@/shared/lib/i18n";
import { Modal } from "@/shared/ui/modal";
import { GameWindow } from "@/shared/ui/window";

afterEach(cleanup);
const text = {
  outer: "outer",
  inner: "inner",
  open: "open",
  child: "child",
  last: "last",
  hidden: "hidden",
};
function Composition({ reverse = false }: { reverse?: boolean }) {
  const [outer, setOuter] = useState(false);
  const [inner, setInner] = useState(false);
  const Parent = reverse ? Modal : GameWindow;
  const Child = reverse ? GameWindow : Modal;
  return (
    <>
      <button onClick={() => setOuter(true)}>{text.open}</button>
      {outer && (
        <Parent title={text.outer} onClose={() => setOuter(false)}>
          <button onClick={() => setInner(true)}>{text.child}</button>
          {inner && (
            <Child title={text.inner} onClose={() => setInner(false)}>
              <button>{text.last}</button>
            </Child>
          )}
        </Parent>
      )}
    </>
  );
}
for (const reverse of [false, true]) {
  it(`only top dialog owns keyboard and focus, reverse=${reverse}`, () => {
    render(<Composition reverse={reverse} />);
    const opener = screen.getByText(text.open);
    opener.focus();
    fireEvent.click(opener);
    const parent = screen.getByRole("dialog");
    const trigger = screen.getByText(text.child);
    trigger.focus();
    fireEvent.click(trigger);
    const child = screen.getByRole("dialog", { name: text.inner });
    const parentPortal = parent.closest("body > div") as HTMLElement;
    const childPortal = child.closest("body > div") as HTMLElement;
    expect(parentPortal.hasAttribute("inert")).toBe(true);
    expect(childPortal.hasAttribute("inert")).toBe(false);
    expect(Number(childPortal.style.zIndex)).toBeGreaterThan(
      Number(parentPortal.style.zIndex),
    );
    const first = reverse
      ? child.querySelector("button")!
      : screen.getByText(text.last);
    const last = reverse
      ? screen.getByText(text.last)
      : child.querySelectorAll("button")[1]!;
    first.focus();
    fireEvent.keyDown(first, { key: "Tab", shiftKey: true });
    expect(document.activeElement).toBe(last);
    fireEvent.keyDown(document.activeElement!, { key: "Escape" });
    expect(screen.queryByRole("dialog", { name: text.inner })).toBeNull();
    expect(screen.getByRole("dialog", { name: text.outer })).toBe(parent);
    expect(parentPortal.hasAttribute("inert")).toBe(false);
    expect(document.activeElement).toBe(trigger);
    expect(opener.closest("[inert]")).not.toBeNull();
    fireEvent.keyDown(trigger, { key: "Escape" });
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(document.activeElement).toBe(opener);
    expect(opener.closest("[inert]")).toBeNull();
  });
  it(`parent unmount with child open restores inert, reverse=${reverse}`, () => {
    const baseline = document.createElement("aside");
    baseline.setAttribute("inert", "");
    document.body.append(baseline);
    const view = render(<Composition reverse={reverse} />);
    fireEvent.click(screen.getByText(text.open));
    fireEvent.click(screen.getByText(text.child));
    view.unmount();
    expect(
      [...document.body.children].filter((el) => el.hasAttribute("inert")),
    ).toEqual([baseline]);
    baseline.remove();
  });
}
it("trailing hidden controls never become a GameWindow trap boundary in either direction", () => {
  render(
    <GameWindow title={text.outer} onClose={() => {}}>
      <button>{text.last}</button>
      <input type="hidden" />
      <button style={{ display: "none" }}>{text.hidden}</button>
      <span style={{ visibility: "hidden" }}>
        <button>{text.hidden}</button>
      </span>
      <button disabled tabIndex={0}>
        {text.hidden}
      </button>
      <button tabIndex={-1}>{text.hidden}</button>
    </GameWindow>,
  );
  const first = screen.getByRole("button", { name: t("common.close") });
  const last = screen.getByText(text.last);
  last.focus();
  fireEvent.keyDown(last, { key: "Tab" });
  expect(document.activeElement).toBe(first);
  fireEvent.keyDown(first, { key: "Tab", shiftKey: true });
  expect(document.activeElement).toBe(last);
});
for (const reverse of [false, true]) {
  it(`removing only parent preserves child ownership and restores original background, reverse=${reverse}`, () => {
    const Parent = reverse ? Modal : GameWindow;
    const Child = reverse ? GameWindow : Modal;
    const opener = document.createElement("button");
    document.body.append(opener);
    opener.focus();
    let closeChild = () => {};
    const content = (parent: boolean, child: boolean) => (
      <>
        {parent && (
          <Parent title={text.outer} onClose={() => {}}>
            <button>{text.child}</button>
          </Parent>
        )}
        {child && (
          <Child title={text.inner} onClose={() => closeChild()}>
            <button>{text.last}</button>
          </Child>
        )}
      </>
    );
    const view = render(content(true, false));
    closeChild = () => view.rerender(content(false, false));
    screen.getByText(text.child).focus();
    view.rerender(content(true, true));
    view.rerender(content(false, true));
    const child = screen.getByRole("dialog", { name: text.inner });
    expect(child.closest("[inert]")).toBeNull();
    expect(opener.hasAttribute("inert")).toBe(true);
    fireEvent.keyDown(child, { key: "Escape" });
    expect(document.activeElement).toBe(opener);
    expect(opener.hasAttribute("inert")).toBe(false);
    opener.remove();
  });
}
it("legacy Modal also excludes trailing hidden controls from both trap boundaries", () => {
  render(
    <Modal title={text.outer} onClose={() => {}}>
      <button>{text.last}</button>
    </Modal>,
  );
  const dialog = screen.getByRole("dialog");
  const first = screen.getByText(text.last);
  const last = screen.getByRole("button", { name: t("common.close") });
  const input = document.createElement("input");
  input.type = "hidden";
  dialog.append(input);
  const hidden = document.createElement("div");
  hidden.style.display = "none";
  hidden.append(document.createElement("button"));
  dialog.append(hidden);
  last.focus();
  fireEvent.keyDown(last, { key: "Tab" });
  expect(document.activeElement).toBe(first);
  fireEvent.keyDown(first, { key: "Tab", shiftKey: true });
  expect(document.activeElement).toBe(last);
});
