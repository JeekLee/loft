import { useEffect } from "react";

/**
 * Dev fixture pages only (`src/app/*.fixture.tsx`): marks `<html data-loft-fixture-ready="1">` once the fixture's
 * first React commit is done, so hermetic e2e (`e2e/support` `gotoFixture`) waits for an observable state instead
 * of guessing how long the cold module graph and mock worker take.
 */
export function FixtureReady() {
  useEffect(() => {
    document.documentElement.dataset.loftFixtureReady = "1";
  }, []);
  return null;
}
