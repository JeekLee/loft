import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { soundCloudUrl } from "./soundcloud-url";

describe("SoundCloud URL shape", () => {
  it.each(["https://soundcloud.com/a/b", "https://m.soundcloud.com/a/b?si=x#x", "https://www.soundcloud.com/a/b", "https://on.soundcloud.com/Abc123"])("accepts %s", (url) => expect(soundCloudUrl(url)).not.toBeNull());
  it.each(["http://soundcloud.com/a/b", "https://evil.com/a/b", "https://soundcloud.com/a", "https://soundcloud.com/a/likes", "https://soundcloud.com/a/reposts", "https://soundcloud.com/a/sets/b", "https://soundcloud.com/a/b/s-secret", "https://soundcloud.com/a/b?secret_token=s-x", "https://soundcloud.com.evil.com/a/b", "https://user@soundcloud.com/a/b"])("rejects %s", (url) => expect(soundCloudUrl(url)).toBeNull());
  it("normalizes mobile and discards tracking", () => expect(soundCloudUrl(" https://m.soundcloud.com/a/b?si=abc#x ")).toBe("https://soundcloud.com/a/b"));
});

const shares = [
  "https://example.com?contact=@soundcloud.com/a/b 산책 https://soundcloud.com/a/b",
  "Listen to 산책 by 최강성윤 on #SoundCloud\nhttps://soundcloud.com/a/b",
  "Listen to 산책\r\nhttps://soundcloud.com/a/b 뒤의 설명",
  "https://example.com/first Listen to 산책 https://soundcloud.com/a/b.,;:!?)]}>\"'，。；：！？）］｝＞＂＇",
  "https://soundcloud.com/a/b https://soundcloud.com/c/d",
];
it.each(shares)("extracts the first SoundCloud URL from %s", (text) => {
  expect(soundCloudUrl(text)).toBe("https://soundcloud.com/a/b");
});
it.each(["산책 by 최강성윤", "Listen https://soundcloud.com/a/sets/b", "Listen https://soundcloud.com/a/likes", "Listen https://soundcloud.com/a/b?secret_token=s-x", "Listen soundcloud.com/a/b"])("keeps rejecting %s", (text) => expect(soundCloudUrl(text)).toBeNull());

it("extracts the example short link without resolving it in the browser", () => {
  expect(soundCloudUrl("Listen to GongGongGoo009 - 산책 by 최강성윤 on #SoundCloud\nhttps://on.soundcloud.com/HJ5Z94RannNVZZIsOk"))
    .toBe("https://on.soundcloud.com/HJ5Z94RannNVZZIsOk");
});
it.each([
  "https://soundcloud.com/a/sets/b https://soundcloud.com/a/b",
  "https://soundcloud.com.evil.com/a/b",
  "https://evil.com/?url=https://soundcloud.com/a/b",
  "산책 http://soundcloud.com/a/b https://soundcloud.com/c/d",
])("does not skip the first invalid SoundCloud link or salvage another host's token: %s", (text) => expect(soundCloudUrl(text)).toBeNull());

it("does not truncate a secret-link query at an interior apostrophe", () => {
  expect(soundCloudUrl("산책 https://soundcloud.com/a/b?note='x'&secret_token=s-x")).toBeNull();
});

const conformance = readFileSync(new URL("../../../../../../test/conformance/soundcloud-share.tsv", import.meta.url), "utf8")
  .trim().split("\n").filter((line) => !line.startsWith("#"))
  .map((line) => { const [name, encoded, expected] = line.split("\t"); return { name: name!, input: Buffer.from(encoded!, "base64").toString("utf8"), expected: expected === "-" ? null : expected! }; });
it.each(conformance)("shared extraction conformance: $name", ({ input, expected }) => expect(soundCloudUrl(input)).toBe(expected));
