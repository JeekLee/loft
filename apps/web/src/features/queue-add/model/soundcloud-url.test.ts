import { describe, expect, it } from "vitest";
import { soundCloudUrl } from "./soundcloud-url";

describe("SoundCloud URL shape", () => {
  it.each(["https://soundcloud.com/a/b", "https://m.soundcloud.com/a/b?si=x#x", "https://www.soundcloud.com/a/b", "https://on.soundcloud.com/Abc123"])("accepts %s", (url) => expect(soundCloudUrl(url)).not.toBeNull());
  it.each(["http://soundcloud.com/a/b", "https://evil.com/a/b", "https://soundcloud.com/a", "https://soundcloud.com/a/likes", "https://soundcloud.com/a/reposts", "https://soundcloud.com/a/sets/b", "https://soundcloud.com/a/b/s-secret", "https://soundcloud.com/a/b?secret_token=s-x", "https://soundcloud.com.evil.com/a/b", "https://user@soundcloud.com/a/b"])("rejects %s", (url) => expect(soundCloudUrl(url)).toBeNull());
  it("normalizes mobile and discards tracking", () => expect(soundCloudUrl(" https://m.soundcloud.com/a/b?si=abc#x ")).toBe("https://soundcloud.com/a/b"));
});
