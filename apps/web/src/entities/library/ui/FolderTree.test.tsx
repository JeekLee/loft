// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { FolderTree, FolderDrillDown } from "./FolderTree";
import { t } from "@/shared/lib/i18n";
afterEach(cleanup);
const folders = [{ id: "a", parentId: null, name: "작업용", createdAt: "" }, { id: "b", parentId: "a", name: "로파이", createdAt: "" }];
it("offers one tree tab stop and keyboard navigation, collapse and expansion", () => {
  render(<FolderTree folders={folders} selectedId={null} onSelect={() => {}} />);
  const root = screen.getByRole("treeitem", { name: /전체 곡/u }); root.focus();
  expect(screen.getAllByRole("treeitem").filter(node => node.tabIndex === 0)).toEqual([root]);
  fireEvent.keyDown(root, { key: "ArrowDown" }); const parent = screen.getByRole("treeitem", { name: /작업용/u }); expect(document.activeElement).toBe(parent);
  fireEvent.keyDown(parent, { key: "ArrowLeft" }); expect(screen.queryByRole("treeitem", { name: /로파이/u })).toBeNull();
  fireEvent.keyDown(parent, { key: "ArrowRight" }); expect(screen.getByRole("treeitem", { name: /로파이/u })).toBeTruthy();
  fireEvent.keyDown(parent, { key: "End" }); expect(document.activeElement).toBe(screen.getByRole("treeitem", { name: /로파이/u }));
});
it("phone drill-down shows the path, parent action and immediate subfolders", () => {
  const id = folders[0]!.id;
  render(<FolderDrillDown folders={folders} selectedId={id} onSelect={() => {}} />);
  expect(screen.getByRole("navigation", { name: t("library.path") }).textContent).toContain("전체 곡 / 작업용");
  expect(screen.getByRole("button", { name: /로파이/u })).toBeTruthy();
  expect((screen.getByRole("button", { name: t("library.up") }) as HTMLButtonElement).disabled).toBe(false);
});
