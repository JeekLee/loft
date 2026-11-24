import { readFileSync, readdirSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { expect, it } from "vitest";

import ko from "../src/shared/lib/i18n/ko.json";
import { doorPlate } from "../src/shared/ui/tokens/door-plate";

const web = fileURLToPath(new URL("..", import.meta.url));
const files = ["src", "e2e", "test", "public/assets"].flatMap(dir =>
  readdirSync(`${web}/${dir}`, { recursive: true, withFileTypes: true })
    .filter(entry => entry.isFile() && /\.(?:tsx?|json)$/u.test(entry.name))
    .map(entry => `${entry.parentPath}/${entry.name}`));
const consumers = files.filter(file => !file.endsWith("/ko.json") && !file.endsWith("/i18n-usage.test.ts"))
  .map(file => readFileSync(file, "utf8")).join("\n");
// This is a lexical inventory, not a translation-call or reachability analysis:
// quoted tokens in comments, tests, and manifests count too. Computed suffixes
// are not validated for the families below; an actual template-prefix token
// must exist before a family can exempt a leaf. Avatar labels instead require
// complete literal tokens from the manifest's nameKey fields.
const dynamic = [
  "nickname.issue.", "settingsWindow.phone.", "settingsWindow.", "connection.status.",
  "studio.design.name.", "studio.design.confirm.", "voice.mic.state.", "report.reasons.",
  "management.groups.", "management.tabs.", "management.error.", "management.photo.", "management.photo.error.", "studioPlaylist.",
  "notification.state.", "notification.kind.", "admin.tabs.", "library.", "message.error.", "message.settings.",
];
const plateKeys = new Set(Object.keys(doorPlate).map(color => `management.plate.${color.toUpperCase()}`));
function inventory(source: string) {
  const literals = new Set([...source.matchAll(/(["'`])([A-Za-z][\w.-]*)\1/gu)].map(match => match[2]));
  const prefixes = new Set([...source.matchAll(/`([A-Za-z][\w.-]*)\$\{/gu)].map(match => match[1]));
  return (key: string) => literals.has(key) ||
    (key.startsWith("management.plate.") && plateKeys.has(key) && prefixes.has("management.plate.")) ||
    dynamic.some(prefix => key.startsWith(prefix) && prefixes.has(prefix));
}
function keys(value: object, prefix = ""): string[] {
  return Object.entries(value).flatMap(([name, child]) => {
    const key = prefix ? `${prefix}.${name}` : name;
    return typeof child === "object" ? keys(child as object, key) : [key];
  });
}
it("limits leaves without complete literal tokens or known template prefixes to the reviewed baseline", () => {
  const referenced = inventory(consumers);
  // M1 only changes the guard: do not silently grandfather an entire namespace.
  // This key is a dot-property reference in g1-headings.
  expect(keys(ko).filter(key => !referenced(key))).toEqual([
    "board.applicationTitle",
  ]);
});
it("requires complete quoted keys or template-prefix tokens", () => {
  const referenced = inventory('t("example.longer"); t(`management.photo.${direction}`); "management.plate.VIOLET"');
  expect(referenced("example.longer")).toBe(true);
  expect(referenced("example.long")).toBe(false);
  expect(referenced("example")).toBe(false);
  expect(referenced("management.photo.left")).toBe(true);
  expect(inventory('"management.photo.left"')("management.photo.right")).toBe(false);
  expect(inventory('t(`management.photo.error.${error}`)')("management.photo.error.type")).toBe(true);
  expect(inventory('t(`management.photo.error.${error}`)')("management.photo.left")).toBe(false);
  expect(inventory('"prefix management.photo.${direction}"')("management.photo.right")).toBe(false);
  expect(inventory('`management.plate.${color}`')("management.plate.VIOLET")).toBe(true);
  expect(inventory('`management.plate.${color}`')("management.plate.UNUSED")).toBe(false);
  expect(inventory('"avatar.skin.known"')("avatar.skin.unused")).toBe(false);
});
it("does not reintroduce launched feature gates in application source", () => {
  const source = files.filter(file => file.includes("/src/") && !file.includes(".test."))
    .map(file => readFileSync(file, "utf8")).join("\n");
  const retired = ["friends", "bagLibrary", "studioPlaylist", "studioDesigns", "studioNotices", "studios", "playback", "studioManagement", "voice", "perform", "messages", "studioEvents", "studioNeon"];
  expect(source).not.toMatch(new RegExp(`features\\.(?:${retired.join("|")})\\b`, "u"));
  const env = ["FRIENDS", "BAG_LIBRARY", "STUDIO_PLAYLIST", "STUDIO_DESIGNS", "STUDIO_NOTICES", "STUDIOS", "PLAYBACK", "STUDIO_MGMT", "VOICE", "PERFORM", "MESSAGES", "STUDIO_EVENTS", "STUDIO_NEON"];
  expect(source).not.toMatch(new RegExp(`VITE_FEATURE_(?:${env.join("|")})\\b`, "u"));
});
