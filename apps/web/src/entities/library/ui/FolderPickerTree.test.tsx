// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { useState } from "react";
import { FolderPickerTree } from "./FolderPickerTree";
import { t } from "@/shared/lib/i18n";
afterEach(cleanup);
it("keeps 전체 곡 checked and disabled and checks a newly created child", async () => {
  const create = vi.fn(async (body: { name: string; parentId: string | null }) => ({ ...body, id: "new", createdAt: "" }));
  function Harness() {
    const [ids, setIds] = useState<string[]>(["parent"]);
    const [folders, setFolders] = useState([{ id: "parent", parentId: null as string | null, name: "작업용", createdAt: "" }]);
    return <FolderPickerTree folders={folders} selectedIds={ids} onChange={setIds} initialParentId={folders[0]!.id} onCreateFolder={async body => { const folder = await create(body); setFolders([...folders, folder]); return folder; }} />;
  }
  render(<QueryClientProvider client={new QueryClient()}><Harness /></QueryClientProvider>);
  const root = screen.getByRole("checkbox", { name: t("library.all") }) as HTMLInputElement;
  expect(root.checked).toBe(true); expect(root.disabled).toBe(true);
  fireEvent.click(screen.getByRole("button", { name: t("library.newFolder") }));
  fireEvent.change(screen.getByLabelText(t("library.folderName")), { target: { value: "로파이" } });
  fireEvent.click(screen.getByRole("button", { name: t("library.create") }));
  await waitFor(() => expect((screen.getByRole("checkbox", { name: "로파이" }) as HTMLInputElement).checked).toBe(true));
  expect(create).toHaveBeenCalledWith({ name: "로파이", parentId: "parent" });
});
