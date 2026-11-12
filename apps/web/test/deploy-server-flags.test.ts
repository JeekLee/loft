import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

const script = fileURLToPath(new URL("../../../infra/scripts/test/server-flags.test.sh", import.meta.url));

/**
 * deploy.sh reads the running server's feature flags over ssh (M4 final fix, re-review N1). The shell test runs the
 * sourced helper against a fake ssh that re-splits the command like a remote shell and a fake docker that only accepts
 * the exact template, so a template sent as separate ssh words fails here instead of in a production deploy.
 */
describe("deploy server flags (infra/scripts/lib/server-flags.sh)", () => {
  it("passes the shell test", () => {
    const out = execFileSync("bash", [script], { encoding: "utf8" });
    expect(out).toContain("server-flags: all checks passed");
    const friends = fileURLToPath(new URL("../../../infra/scripts/test/friends-flags.test.sh", import.meta.url));
    expect(execFileSync("bash", [friends], { encoding: "utf8" })).toContain("friends-flags: all checks passed");
    const notifications = fileURLToPath(new URL("../../../infra/scripts/test/notifications-flags.test.sh", import.meta.url));
    expect(execFileSync("bash", [notifications], { encoding: "utf8" })).toContain("notifications-flags: all checks passed");
    const notices = fileURLToPath(new URL("../../../infra/scripts/test/studio-notices-flags.test.sh", import.meta.url));
    expect(execFileSync("bash", [notices], { encoding: "utf8" })).toContain("studio-notices-flags: all checks passed");
    const designs = fileURLToPath(new URL("../../../infra/scripts/test/studio-designs-flags.test.sh", import.meta.url));
    expect(execFileSync("bash", [designs], { encoding: "utf8" })).toContain("studio-designs-flags: all checks passed");
    const playlist = fileURLToPath(new URL("../../../infra/scripts/test/studio-playlist-flags.test.sh", import.meta.url));
    expect(execFileSync("bash", [playlist], { encoding: "utf8" })).toContain("studio-playlist-flags: all checks passed");
    const bag = fileURLToPath(new URL("../../../infra/scripts/test/bag-library-flags.test.sh", import.meta.url));
    expect(execFileSync("bash", [bag], { encoding: "utf8" })).toContain("bag-library-flags: all checks passed");
  }, 30_000);
});
