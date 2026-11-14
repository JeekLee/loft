/** Shared hermetic e2e readiness helpers (M21 H). Readiness is observable state only; see each helper's JSDoc. */
export { waitForCameraSettled } from "./camera";
export { freezeClock, pauseFixedClock } from "./clock";
export { answerPing, fakeWorld, type FakeSocket, type FakeWorld, type FakeWorldOptions, type ServerBody } from "./fake-world";
export { gotoFixture } from "./fixture";
export { mapView, ownAvatar, type Bounds, type LoftHooks, type MapView } from "./hooks";
export { FIRST_BOOT_MS, gotoWorld, reloadWorld, waitForAudioReady, waitForHud, waitForMap, waitForOwnAvatar, waitForPrompt, walkBudget, walkTo } from "./world";
