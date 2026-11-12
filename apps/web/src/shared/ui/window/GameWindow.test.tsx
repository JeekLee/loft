// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { useRef, useState } from "react";
import { afterEach, expect, it, vi } from "vitest";
import { t } from "@/shared/lib/i18n";
import { GameWindow } from "./GameWindow";

afterEach(() => { cleanup(); vi.unstubAllGlobals(); });
const text = {
  open: "open",
  title: "제목",
  one: "one",
  two: "two",
  last: "last",
};
function Harness() {
  const [open, setOpen] = useState(false);
  const [tab, setTab] = useState("one");
  const opener = useRef<HTMLButtonElement>(null);
  return (
    <>
      <button ref={opener} onClick={() => setOpen(true)}>
        {text.open}
      </button>
      {open && (
        <GameWindow
          title={text.title}
          onClose={() => setOpen(false)}
          returnFocusRef={opener}
          tabs={[
            { id: text.one, label: text.one },
            { id: text.two, label: text.two },
          ]}
          activeTab={tab}
          onTabChange={setTab}
        >
          <button>{text.last}</button>
        </GameWindow>
      )}
    </>
  );
}
function open() {
  render(<Harness />);
  const opener = screen.getByText(text.open);
  opener.focus();
  fireEvent.click(opener);
  return opener;
}
it("labels dialog and panel, focuses title and isolates background", () => {
  open();
  const dialog = screen.getByRole("dialog", { name: text.title });
  expect(dialog.getAttribute("aria-modal")).toBe("true");
  expect(document.activeElement).toBe(
    screen.getByRole("heading", { name: text.title }),
  );
  expect(screen.getByText(text.open).closest("[inert]")).not.toBeNull();
  expect(dialog.closest("[inert]")).toBeNull();
  expect(screen.getByRole("tabpanel", { name: text.one })).toBeTruthy();
});
it("cycles Tab from title and both boundaries and restores opener on Escape", () => {
  const opener = open();
  const title = screen.getByRole("heading");
  const close = screen.getByRole("button", { name: t("common.close") });
  const last = screen.getByText(text.last);
  fireEvent.keyDown(title, { key: "Tab" });
  expect(document.activeElement).toBe(close);
  last.focus();
  fireEvent.keyDown(last, { key: "Tab" });
  expect(document.activeElement).toBe(close);
  fireEvent.keyDown(close, { key: "Tab", shiftKey: true });
  expect(document.activeElement).toBe(last);
  fireEvent.keyDown(last, { key: "Escape" });
  expect(screen.queryByRole("dialog")).toBeNull();
  expect(document.activeElement).toBe(opener);
  expect(opener.closest("[inert]")).toBeNull();
});
it("uses roving vertical tabs with wrapping arrows and Home/End", () => {
  open();
  const one = screen.getByRole("tab", { name: text.one });
  const two = screen.getByRole("tab", { name: text.two });
  expect(screen.getByRole("tablist").getAttribute("aria-orientation")).toBe(
    "vertical",
  );
  expect(two.tabIndex).toBe(-1);
  one.focus();
  fireEvent.keyDown(one, { key: "ArrowDown" });
  expect(document.activeElement).toBe(two);
  expect(two.getAttribute("aria-selected")).toBe("true");
  expect(one.tabIndex).toBe(-1);
  expect(screen.getByRole("tabpanel", { name: text.two })).toBeTruthy();
  fireEvent.keyDown(two, { key: "ArrowDown" });
  expect(document.activeElement).toBe(one);
  fireEvent.keyDown(one, { key: "End" });
  expect(document.activeElement).toBe(two);
  fireEvent.keyDown(two, { key: "Home" });
  expect(document.activeElement).toBe(one);
  fireEvent.keyDown(one, { key: "ArrowUp" });
  expect(document.activeElement).toBe(two);
});
it("close control returns focus and preserves preexisting inert", () => {
  const background = document.createElement("aside");
  background.setAttribute("inert", "");
  document.body.append(background);
  const opener = open();
  fireEvent.click(screen.getByRole("button", { name: t("common.close") }));
  expect(document.activeElement).toBe(opener);
  expect(background.hasAttribute("inert")).toBe(true);
  background.remove();
});
it("phone windows use horizontal tabs with matching arrow order", () => {
  vi.stubGlobal("matchMedia", (q: string) => ({ matches: q.includes("max-width"), addEventListener: vi.fn(), removeEventListener: vi.fn() }));
  open();
  expect(document.querySelector("[data-phone-window]")).not.toBeNull();
  expect(screen.getByRole("tablist").getAttribute("aria-orientation")).toBe("horizontal");
  const one = screen.getByRole("tab", { name: text.one });
  one.focus();
  fireEvent.keyDown(one, { key: "ArrowRight" });
  expect(document.activeElement).toBe(screen.getByRole("tab", { name: text.two }));
  vi.unstubAllGlobals();
});

it("groups items and returns to the last item used in each category", () => {
  const groups = [
    { id: "studio", label: "Studio", tabs: [{ id: "one", label: "one" }, { id: "two", label: "two" }] },
    { id: "music", label: "Music", tabs: [{ id: "last", label: "last" }] },
    { id: "empty", label: "Empty", tabs: [] },
  ];
  function Grouped() {
    const [active, setActive] = useState("one");
    return <GameWindow title={text.title} onClose={() => {}} activeTab={active} onTabChange={setActive}
      tabGroups={groups}>{active}</GameWindow>;
  }
  vi.stubGlobal("matchMedia", (q: string) => ({ matches: q.includes("max-width"), addEventListener: vi.fn(), removeEventListener: vi.fn() }));
  render(<Grouped />);
  expect(screen.queryByRole("button", { name: "Empty" })).toBeNull();
  fireEvent.click(screen.getByRole("tab", { name: "two" }));
  fireEvent.click(screen.getByRole("button", { name: "Music" }));
  expect(screen.queryByRole("tablist")).toBeNull();
  expect(screen.getByRole("tabpanel", { name: "Music" })).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Studio" }));
  expect(screen.getByRole("tab", { name: "two" }).getAttribute("aria-selected")).toBe("true");
  vi.unstubAllGlobals();
});

const groupedTabs = [
  { id: "studio", label: "Studio", tabs: [{ id: "one", label: "one" }, { id: "two", label: "two" }] },
  { id: "music", label: "Music", tabs: [{ id: "last", label: "last" }] },
  { id: "empty", label: "Empty", tabs: [] },
];
function GroupedKeyboard() {
  const [active, setActive] = useState(text.one);
  return <GameWindow title={text.title} onClose={() => {}} tabGroups={groupedTabs}
    activeTab={active} onTabChange={setActive}>{active}</GameWindow>;
}
it("desktop grouped tabs keep every item in one roving vertical tablist", () => {
  render(<GroupedKeyboard />);
  expect(screen.getAllByRole("tab")).toHaveLength(3);
  expect(screen.getAllByRole("tablist")).toHaveLength(1);
  expect(screen.queryByText("Empty")).toBeNull();
  const one = screen.getByRole("tab", { name: text.one });
  const last = screen.getByRole("tab", { name: text.last });
  one.focus();
  fireEvent.keyDown(one, { key: "End" });
  expect(document.activeElement).toBe(last);
  expect(last.getAttribute("aria-controls")).toBe(screen.getByRole("tabpanel").id);
  expect(screen.getByRole("tabpanel", { name: text.last })).toBeTruthy();
  fireEvent.keyDown(last, { key: "ArrowDown" });
  expect(document.activeElement).toBe(one);
  fireEvent.keyDown(one, { key: "ArrowUp" });
  expect(document.activeElement).toBe(last);
  fireEvent.keyDown(last, { key: "Home" });
  expect(document.activeElement).toBe(one);
});
it("phone grouped item arrows stay within the selected category and label the panel", () => {
  vi.stubGlobal("matchMedia", (q: string) => ({ matches: q.includes("max-width"), addEventListener: vi.fn(), removeEventListener: vi.fn() }));
  render(<GroupedKeyboard />);
  expect(screen.getByRole("group", { name: text.title }).className).toBe("game-window-categories");
  const one = screen.getByRole("tab", { name: text.one });
  const two = screen.getByRole("tab", { name: text.two });
  one.focus();
  fireEvent.keyDown(one, { key: "ArrowLeft" });
  expect(document.activeElement).toBe(two);
  expect(one.tabIndex).toBe(-1);
  expect(screen.getByRole("tabpanel", { name: text.two })).toBeTruthy();
  fireEvent.keyDown(two, { key: "ArrowRight" });
  expect(document.activeElement).toBe(one);
  fireEvent.click(screen.getByRole("button", { name: "Music" }));
  expect(screen.getByRole("button", { name: "Music" }).getAttribute("aria-pressed")).toBe("true");
  expect(screen.queryByRole("tablist")).toBeNull();
  expect(screen.getByRole("tabpanel", { name: "Music" })).toBeTruthy();
});

it("desktop single-item category is the selectable heading with its decorative icon", () => {
  render(<GameWindow title={text.title} onClose={() => {}} activeTab={text.one}
    tabGroups={[{ id: text.one, label: text.one, icon: <svg aria-hidden="true" />, tabs: [{ id: text.one, label: text.one }] }]}>{text.last}</GameWindow>);
  const tab = screen.getByRole("tab", { name: text.one });
  expect(tab.classList.contains("game-window-category-label")).toBe(true);
  expect(tab.getAttribute("aria-selected")).toBe("true");
  expect(tab.tabIndex).toBe(0);
  expect(screen.getByRole("tabpanel", { name: text.one }).getAttribute("aria-labelledby")).toBe(tab.id);
  expect(tab.querySelector("svg")?.getAttribute("aria-hidden")).toBe("true");
  expect(screen.getAllByText(text.one)).toHaveLength(1);
});

it("desktop guide containers separate category headings from indented items", () => {
  render(<GroupedKeyboard />);
  const one = screen.getByRole("tab", { name: text.one });
  expect(one.parentElement?.className).toBe("game-window-category-items");
  expect(one.parentElement?.previousElementSibling?.className).toBe("game-window-category-label");
});
it("desktop single-item heading activates and participates in arrow navigation", () => {
  function HeadingTabs() {
    const [active, setActive] = useState(text.one);
    return <GameWindow title={text.title} onClose={() => {}} activeTab={active} onTabChange={setActive}
      tabGroups={[...groupedTabs, {id: text.last, label: text.title, tabs: [{id: text.last + text.one, label: text.title}]}]}>{active}</GameWindow>;
  }
  render(<HeadingTabs />);
  const heading = screen.getByRole("tab", {name: text.title, selected: false});
  const category = document.querySelector<HTMLButtonElement>(".game-window-category-tab")!;
  expect(heading).toBeTruthy();
  fireEvent.click(category);
  expect(category.getAttribute("aria-selected")).toBe("true");
  expect(screen.getByRole("tabpanel").getAttribute("aria-labelledby")).toBe(category.id);
  fireEvent.keyDown(category, {key: "ArrowDown"});
  expect(document.activeElement).toBe(screen.getByRole("tab", {name: text.one}));
});
