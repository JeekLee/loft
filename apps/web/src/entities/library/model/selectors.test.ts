import { expect, it } from "vitest";
import { buildFolderTree, folderPath, folderDepth, moveTargets, selectLibraryItems } from "./selectors";
const folders = [
  { id: "a", name: "작업용", parentId: null, createdAt: "" },
  { id: "b", name: "로파이", parentId: "a", createdAt: "" },
  { id: "c", name: "비", parentId: "b", createdAt: "" },
];
it("builds nested trees and paths with top-level depth one and excludes a moved subtree", () => {
  expect(buildFolderTree(folders)[0]?.children[0]?.children[0]?.id).toBe("c");
  expect(folderPath(folders, "c").map(f => f.id)).toEqual(["a", "b", "c"]);
  expect(folderDepth(folders, "c")).toBe(3);
  expect(moveTargets(folders, "b").map(f => f.id)).toEqual(["a"]);
});
it("sorts folders by membership time rather than bag addition, and searches artist/title", () => {
  const base = { source: "SOUNDCLOUD" as const, uploadId: null, trackId: "1", url: "https://soundcloud.com/a/b", artist: "Forss", durationMs: 1000, artworkUrl: null, hasCover: false, lyricsKind: "NONE" as const, playable: true, folderIds: ["a"] };
  const items = [{ ...base, id: "1", title: "First", addedAt: "2026-01-01", folderAddedAt: { a: "2026-03-01" } }, { ...base, id: "2", title: "Second", addedAt: "2026-02-01", folderAddedAt: { a: "2026-02-01" } }];
  expect(selectLibraryItems(items, null).map(i => i.id)).toEqual(["2", "1"]);
  expect(selectLibraryItems(items, "a", "forss").map(i => i.id)).toEqual(["1", "2"]);
  expect(selectLibraryItems(items, "a", "second")).toHaveLength(1);
});
