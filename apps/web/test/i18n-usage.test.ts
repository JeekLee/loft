import { readFileSync, readdirSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { expect, it } from "vitest";

import ko from "../src/shared/lib/i18n/ko.json";

const web = fileURLToPath(new URL("..", import.meta.url));
const files = ["src", "e2e", "test", "public/assets"].flatMap(dir =>
  readdirSync(`${web}/${dir}`, { recursive: true, withFileTypes: true })
    .filter(entry => entry.isFile() && /\.(?:tsx?|json)$/u.test(entry.name))
    .map(entry => `${entry.parentPath}/${entry.name}`));
const consumers = files.filter(file => !file.endsWith("/ko.json") && !file.endsWith("/i18n-usage.test.ts"))
  .map(file => readFileSync(file, "utf8")).join("\n");
// These families are assembled from runtime enums, settings tabs, or manifest IDs.
// Keep this list explicit so a new unused family is still caught.
const dynamic = [
  "avatar.", "nickname.issue.", "settingsWindow.phone.", "connection.status.",
  "studio.design.name.", "studio.design.confirm.", "voice.mic.state.", "report.reasons.",
  "management.groups.", "management.tabs.", "management.error.", "management.plate.", "management.photo.", "studioPlaylist.",
  "notification.state.", "notification.kind.",
];
const settingsTabs = new Set(["settingsWindow.perform", "settingsWindow.friends"]);
function keys(value: object, prefix = ""): string[] {
  return Object.entries(value).flatMap(([name, child]) => {
    const key = prefix ? `${prefix}.${name}` : name;
    return typeof child === "object" ? keys(child as object, key) : [key];
  });
}
it("has a consumer for every translation, including dynamic families and manifest labels", () => {
  expect(keys(ko).filter(key => !consumers.includes(key) && !settingsTabs.has(key) && !dynamic.some(prefix => key.startsWith(prefix))))
    .toEqual([]);
});
it("does not reintroduce launched feature gates in application source", () => {
  const source = files.filter(file => file.includes("/src/") && !file.includes(".test."))
    .map(file => readFileSync(file, "utf8")).join("\n");
  const retired = ["friends", "bagLibrary", "studioPlaylist", "studioDesigns", "studioNotices"];
  expect(source).not.toMatch(new RegExp(`features\\.(?:${retired.join("|")})\\b`, "u"));
  const env = ["FRIENDS", "BAG_LIBRARY", "STUDIO_PLAYLIST", "STUDIO_DESIGNS", "STUDIO_NOTICES"];
  expect(source).not.toMatch(new RegExp(`VITE_FEATURE_(?:${env.join("|")})\\b`, "u"));
});
